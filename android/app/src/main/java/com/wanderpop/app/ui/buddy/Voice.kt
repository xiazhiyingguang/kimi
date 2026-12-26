package com.wanderpop.app.ui.buddy

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.*
import android.os.*
import android.speech.*
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.wanderpop.app.R
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

@Composable
fun rememberVoice(s: Studio): Voice {
    val context = LocalContext.current
    val voice = remember { Voice(context, s) }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            when {
                !it -> voice.problem = "未获得麦克风权限"
                voice.permissionFromHold -> s.hint("已允许录音，请再次长按开始")
                else -> voice.begin(voice.chat)
            }
        }
    voice.request = { permission.launch(Manifest.permission.RECORD_AUDIO) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { voice.finish(false) }
    DisposableEffect(Unit) { onDispose { voice.finish(false) } }
    return voice
}

class Voice(private val context: Context, private val s: Studio) {
    var active by mutableStateOf(false)
    var target by mutableIntStateOf(0)
    var holding by mutableStateOf(false)
    var problem by mutableStateOf("")
    var permissionFromHold = false
    private var failed = false

    fun releaseHold(released: Boolean) {
        val choice = target
        val needsPermission =
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED
        finish(released && choice == 0)
        holding = false
        if (!released || choice != 0) problem = ""
        if (!released) return
        when (choice) {
            1 -> s.open("记笔记")
            2 -> s.open("记录此刻")
            0 ->
                if (needsPermission) {
                    permissionFromHold = true
                    request()
                }
        }
    }

    fun submitText(text: String) {
        if (chat) s.sendCloudMessage(text) else s.addMemo(text)
        problem = ""
    }

    var levels by mutableStateOf(List(37) { 0f })

    fun startHold() {
        problem = ""
        holding = true
        target = 0
        chat = false
        preview = ""
        seconds = 0
        levels = List(37) { 0f }
        if (
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
            begin()
    }

    var chat = false
    var request: () -> Unit = {}
    var preview by mutableStateOf("")
    var seconds by mutableIntStateOf(0)
    private var recorder: AudioRecord? = null
    private var recognizer: SpeechRecognizer? = null
    private var pipe: Array<ParcelFileDescriptor>? = null
    private var worker: Thread? = null
    private lateinit var file: File
    private val main = Handler(Looper.getMainLooper())

    fun begin(message: Boolean = false) {
        if (active) return
        chat = message
        problem = ""
        failed = false
        permissionFromHold = false
        if (
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            request()
            return
        }
        target = 0
        seconds = 0
        preview = ""
        levels = List(37) { 0f }
        var pending: AudioRecord? = null
        val input =
            runCatching {
                    AudioRecord(
                            MediaRecorder.AudioSource.MIC,
                            16000,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            maxOf(
                                8192,
                                AudioRecord.getMinBufferSize(
                                    16000,
                                    AudioFormat.CHANNEL_IN_MONO,
                                    AudioFormat.ENCODING_PCM_16BIT,
                                ),
                            ),
                        )
                        .apply {
                            pending = this
                            check(state == AudioRecord.STATE_INITIALIZED)
                            startRecording()
                            check(recordingState == AudioRecord.RECORDSTATE_RECORDING)
                        }
                }
                .getOrElse {
                    pending?.release()
                    problem = "麦克风被占用"
                    return
                }
        recorder = input
        file = File.createTempFile("voice_", ".wav", context.filesDir)
        active = true
        if (
            Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        ) {
            runCatching { transcribe() }
        }
        val capture = file
        val output = pipe?.get(1)?.let { ParcelFileDescriptor.AutoCloseOutputStream(it) }
        worker =
            kotlin.concurrent.thread {
                RandomAccessFile(capture, "rw").use { dst ->
                    dst.seek(44)
                    val buffer = ByteArray(3200)
                    var bytes = 0
                    while (input.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        val n = runCatching { input.read(buffer, 0, buffer.size) }.getOrDefault(-1)
                        val muted =
                            Build.VERSION.SDK_INT >= 29 &&
                                runCatching {
                                        input.activeRecordingConfiguration?.isClientSilenced == true
                                    }
                                    .getOrDefault(false)
                        if (n < 0 || muted) {
                            if (input.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                                main.post {
                                    if (recorder === input) {
                                        failed = true
                                        problem = "麦克风被占用"
                                        finish(false)
                                    }
                                }
                            }
                            break
                        }
                        if (n == 0) continue
                        dst.write(buffer, 0, n)
                        if (output != null) runCatching { output.write(buffer, 0, n) }
                        bytes += n
                        val elapsed = bytes / 32000
                        var energy = 0.0
                        for (i in 0 until n - 1 step 2) {
                            val sample =
                                (buffer[i].toInt() and 255) or (buffer[i + 1].toInt() shl 8)
                            energy += sample.toDouble() * sample
                        }
                        val level =
                            (kotlin.math.sqrt(energy * 2 / n) / 5500).coerceAtMost(1.0).toFloat()
                        main.post {
                            if (capture == file && active) {
                                seconds = elapsed
                                levels = levels.drop(1) + level
                            }
                        }
                    }
                    dst.seek(0)
                    val header =
                        ByteBuffer.allocate(44)
                            .order(ByteOrder.LITTLE_ENDIAN)
                            .put("RIFF".toByteArray())
                            .putInt(36 + bytes)
                            .put("WAVEfmt ".toByteArray())
                            .putInt(16)
                            .putShort(1)
                            .putShort(1)
                            .putInt(16000)
                            .putInt(32000)
                            .putShort(2)
                            .putShort(16)
                            .put("data".toByteArray())
                            .putInt(bytes)
                    dst.write(header.array())
                }
                runCatching { output?.close() }
            }
    }

    @android.annotation.TargetApi(33)
    private fun transcribe() {
        val fds = ParcelFileDescriptor.createPipe()
        pipe = fds
        android.system.Os.fcntlInt(
            fds[1].fileDescriptor,
            android.system.OsConstants.F_SETFL,
            android.system.OsConstants.O_NONBLOCK,
        )
        val engine = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        recognizer = engine
        engine.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {}

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {}

                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onPartialResults(partialResults: Bundle?) = onResults(partialResults)

                override fun onResults(results: Bundle?) {
                    if (recognizer === engine)
                        preview =
                            results
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull() ?: preview
                }
            }
        )
        engine.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, fds[0])
        )
    }

    fun finish(save: Boolean) {
        val input = recorder ?: return
        active = false
        recorder = null
        runCatching { input.stop() }
        worker?.join(500)
        input.release()
        recognizer?.destroy()
        recognizer = null
        pipe?.forEach { runCatching { it.close() } }
        pipe = null
        if (!save || failed || file.length() < 3244) {
            file.delete()
            return
        }
        val text = preview.ifBlank { "语音记录 · ${seconds.coerceAtLeast(1)} 秒" }
        if (chat) s.sendCloudMessage(text, audioUrl = file.path) else s.addMemo(text, file.path)
    }
}

@Composable
fun VoiceFallback(v: Voice) {
    var editing by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf(v.preview) }
    AlertDialog(
        onDismissRequest = { v.problem = "" },
        containerColor = Milk,
        title = {
            Label(if (editing) (if (v.chat) "文字消息" else "写下碎碎念") else v.problem, 20, bold = true)
        },
        text = {
            if (editing) Field("输入文字", text, true) { text = it }
            else Label("可以改用文字继续记录。", color = Gray)
        },
        confirmButton = {
            TextButton(
                enabled = !editing || text.isNotBlank(),
                onClick = { if (editing) v.submitText(text.trim()) else editing = true },
            ) {
                Text(if (!editing) "转文字输入" else if (v.chat) "发送" else "保存")
            }
        },
        dismissButton = { TextButton({ v.problem = "" }) { Text("取消") } },
    )
}

private val Apricot = Color(0xffffd5a2)
private val Ocean = Color(0xffbadcf9)
private val Sage = Color(0xffbce4c7)

@Composable
private fun CaptureTarget(
    title: String,
    icon: ImageVector,
    tone: Color,
    selected: Boolean,
    modifier: Modifier,
    action: (() -> Unit)? = null,
) {
    val scale by animateFloatAsState(if (selected) 1.10f else 1f, label = "手势焦点")
    val color by animateColorAsState(if (selected) Ink else tone, label = "选中状态")
    val fg = if (selected) Color.White else Ink
    Column(
        modifier
            .scale(scale)
            .clip(Round)
            .background(color)
            .then(if (action == null) Modifier else Modifier.clickable(onClick = action))
            .padding(vertical = if (action == null) 23.dp else 17.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(icon, null, Modifier.size(26.dp), fg)
        Label(title, 13, fg, true, lines = 1)
    }
}

@Composable
fun CaptureMenu(s: Studio, voice: Voice) {
    Box(
        Modifier.fillMaxSize().background(Ink.copy(.24f)).clickable { s.sheet = "" },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 82.dp)
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .background(Milk, Round)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            CaptureTarget("记笔记", Icons.Rounded.EditNote, Apricot, false, Modifier.weight(1f)) {
                s.open("记笔记")
            }
            CaptureTarget("语音碎碎念", Icons.Rounded.Mic, Sage, false, Modifier.weight(1f)) {
                s.sheet = ""
                voice.begin()
            }
            CaptureTarget("拍照", Icons.Rounded.PhotoCamera, Ocean, false, Modifier.weight(1f)) {
                s.open("记录此刻")
            }
        }
    }
}

@Composable
fun VoiceOverlay(v: Voice) {
    val tone by
        animateColorAsState(
            listOf(Sage, Apricot, Ocean, Color(0xffffb9ac))[v.target],
            label = "录音状态",
        )
    val icon =
        listOf(
            Icons.Rounded.Mic,
            Icons.Rounded.EditNote,
            Icons.Rounded.PhotoCamera,
            Icons.Rounded.Close,
        )[v.target]
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Ink.copy(.28f), Ink.copy(.62f))))
            .clickable(
                interactionSource =
                    remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
            ) {},
        contentAlignment = Alignment.BottomCenter,
    ) {
        val compact = maxHeight < 540.dp
        Column(
            Modifier.widthIn(max = 500.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp))
                .background(
                    Brush.verticalGradient(listOf(Milk, Color.White, tone.copy(alpha = .96f)))
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 18.dp),
        ) {
            if (!compact)
                Box(Modifier.fillMaxWidth().height(114.dp).clip(Round)) {
                    Photo(R.drawable.art_dali, Modifier.fillMaxSize())
                    Image(
                        androidx.compose.ui.res.painterResource(R.drawable.buddy),
                        null,
                        Modifier.align(Alignment.BottomEnd).height(94.dp).padding(end = 10.dp),
                    )
                    Row(
                        Modifier.padding(12.dp)
                            .background(Color.White.copy(.92f), CircleShape)
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            if (v.chat) Icons.Rounded.ChatBubbleOutline else Icons.Rounded.Lock,
                            null,
                            Modifier.size(14.dp),
                            Ink,
                        )
                        Label(if (v.chat) "语音消息" else "私密碎碎念", 12, bold = true)
                    }
                }
            Label(
                if (!v.holding) "正在录音"
                else
                    listOf(
                        v.problem.ifEmpty { if (v.active) "松开保存碎碎念" else "松开申请录音权限" },
                        "松开写笔记",
                        "松开拍照",
                        "松开取消录音",
                    )[v.target],
                22,
                bold = true,
            )
            if (v.active) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Spacer(Modifier.size(8.dp).background(Red, CircleShape))
                    Label("%02d:%02d".format(v.seconds / 60, v.seconds % 60), 15, bold = true)
                    Canvas(Modifier.width(170.dp).height(32.dp)) {
                        val step = size.width / v.levels.size
                        v.levels.forEachIndexed { i, level ->
                            val half = 1.6.dp.toPx() + level * size.height * .43f
                            val x = (i + .5f) * step
                            drawLine(
                                Ink.copy(.35f + .65f * i / v.levels.size),
                                androidx.compose.ui.geometry.Offset(x, center.y - half),
                                androidx.compose.ui.geometry.Offset(x, center.y + half),
                                step * .55f,
                                androidx.compose.ui.graphics.StrokeCap.Round,
                            )
                        }
                    }
                }
                if (v.preview.isNotEmpty())
                    Text(
                        v.preview.takeLast(80),
                        color = Ink,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                    )
            }
            if (v.holding) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CaptureTarget(
                        "左上滑记笔记",
                        Icons.Rounded.EditNote,
                        Apricot,
                        v.target == 1,
                        Modifier.weight(1f),
                    )
                    Icon(
                        icon,
                        null,
                        Modifier.offset(y = 24.dp)
                            .size(56.dp)
                            .background(if (v.target == 3) Red else Ink, CircleShape)
                            .padding(17.dp),
                        Color.White,
                    )
                    CaptureTarget(
                        "右上滑拍照",
                        Icons.Rounded.PhotoCamera,
                        Ocean,
                        v.target == 2,
                        Modifier.weight(1f),
                    )
                }
                Label(if (v.target == 3) "移回中间继续录音" else "下滑取消", 13, Ink, true)
            } else
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Action("取消", Modifier.weight(1f), Color.White) { v.finish(false) }
                    Action(if (v.chat) "发送语音" else "保存碎碎念", Modifier.weight(2f), Ink) {
                        v.finish(true)
                    }
                }
        }
    }
}

@Composable
fun Playback(path: String, text: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var player by remember(path) { mutableStateOf<MediaPlayer?>(null) }
    var loading by remember(path) { mutableStateOf(false) }
    var reader by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(path) {
        onDispose {
            player?.release()
            reader?.shutdown()
        }
    }
    Action(
        when {
            loading -> "加载语音…"
            player == null -> "▶  播放语音"
            else -> "■  停止"
        },
        bg = Sky,
    ) {
        when {
            loading -> Unit
            path.isBlank() -> {
                reader?.shutdown()
                reader =
                    TextToSpeech(context) {
                        if (it == TextToSpeech.SUCCESS)
                            reader?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "memo")
                    }
            }
            player != null -> {
                player?.release()
                player = null
            }
            path.startsWith("http://") || path.startsWith("https://") -> {
                loading = true
                scope.launch {
                    val localFile =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val dir = File(context.cacheDir, "audio_cache").apply { mkdirs() }
                                val f = File(dir, "${path.hashCode().toUInt()}.wav")
                                if (!f.exists() || f.length() == 0L) {
                                    val req = Request.Builder().url(path).get().build()
                                    SupabaseStore.httpClient.newCall(req).execute().use { resp ->
                                        if (resp.isSuccessful) {
                                            resp.body?.bytes()?.let { f.writeBytes(it) }
                                        }
                                    }
                                }
                                f.takeIf { it.exists() && it.length() > 0L }
                            }.getOrNull()
                        }
                    loading = false
                    if (localFile != null) {
                        player =
                            MediaPlayer.create(context, android.net.Uri.fromFile(localFile))?.apply {
                                setOnCompletionListener {
                                    it.release()
                                    player = null
                                }
                                start()
                            }
                    }
                }
            }
            else ->
                player =
                    MediaPlayer.create(context, android.net.Uri.fromFile(File(path)))?.apply {
                        setOnCompletionListener {
                            it.release()
                            player = null
                        }
                        start()
                    }
        }
    }
}
