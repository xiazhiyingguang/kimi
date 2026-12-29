package com.wanderpop.app.ui.buddy

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.location.LocationManagerCompat
import com.wanderpop.app.R
import com.wanderpop.app.core.location.LocationHelper
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private fun decodePickerBitmap(context: Context, uri: Uri): Bitmap? {
    val bytes =
        runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: runCatching {
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        java.io.FileInputStream(pfd.fileDescriptor).use { it.readBytes() }
                    }
                }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }

    if (bytes != null) {
        val opts =
            BitmapFactory.Options().apply {
                inJustDecodeBounds = true
                inSampleSize = 1
            }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth > 0 && opts.outHeight > 0) {
            opts.inJustDecodeBounds = false
            while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > 1600) {
                opts.inSampleSize *= 2
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.let { return it }
        }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        return runCatching {
                val src = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    val maxDim = maxOf(info.size.width, info.size.height)
                    if (maxDim > 1600) {
                        val scale = 1600f / maxDim
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1),
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }
            .onFailure { Log.e("Picker", "ImageDecoder failed for uri=$uri", it) }
            .getOrNull()
    }
    return null
}

@Composable
fun Picker(s: Studio, limit: Int = 20, receive: (List<String>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(receive)
    val maxPick = limit.coerceIn(1, 20)
    fun processUris(uris: List<Uri>) {
        scope.launch {
            val files =
                withContext(Dispatchers.IO) {
                    uris.take(maxPick).mapNotNull { uri ->
                        runCatching {
                                val bmp = decodePickerBitmap(context, uri)
                                if (bmp == null) {
                                    Log.e("Picker", "Unable to decode uri=$uri")
                                    return@runCatching null
                                }
                                val file = File.createTempFile("photo_", ".jpg", context.filesDir)
                                file.outputStream().use {
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, it)
                                }
                                bmp.recycle()
                                file.path
                            }
                            .onFailure { Log.e("Picker", "Failed saving picked image uri=$uri", it) }
                            .getOrNull()
                    }
                }
            if (files.isNotEmpty()) latest(files)
            else if (uris.isNotEmpty()) s.hint("无法读取所选图片，请换一张 JPG/PNG 重试")
        }
    }
    val multiLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.PickMultipleVisualMedia(maxItems = maxPick.coerceAtLeast(2))
        ) { uris -> processUris(uris) }
    val singleLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) processUris(listOf(uri))
        }
    return {
        val req = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        if (maxPick <= 1) singleLauncher.launch(req) else multiLauncher.launch(req)
    }
}

@Composable
fun Images(files: List<String>, remove: ((String) -> Unit)? = null) {
    if (files.isNotEmpty())
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            files.forEach { file ->
                Box {
                    Photo(R.drawable.buddy, Modifier.size(112.dp).clip(Round), file)
                    if (remove != null)
                        Box(Modifier.align(Alignment.TopEnd)) {
                            Tool(Icons.Rounded.Close, "移除照片") { remove(file) }
                        }
                }
            }
        }
}

@Composable
fun ImageFeed(s: Studio) {
    val pick =
        Picker(s) {
            val d = s.data
            s.save(d.copy(images = it + d.images))
            s.addMemory("相册 · 喜欢记录生活细节", "album")
        }
    Action("从相册选择", Modifier.fillMaxWidth(), action = pick)
    Label("仅提取偏好特征，原图留本机不公开", 12, Gray)
    Images(s.data.images) { file -> s.save(s.data.copy(images = s.data.images - file)) }
}

@android.annotation.SuppressLint("MissingPermission")
private suspend fun currentNoteLocation(
    context: android.content.Context
): android.location.Location? {
    if (!LocationHelper.hasLocationPermission(context)) return null
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    val provider =
        listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull {
            runCatching { manager.isProviderEnabled(it) }.getOrDefault(false)
        } ?: return null
    return withTimeoutOrNull(5500) {
        suspendCancellableCoroutine { continuation ->
            val signal = android.os.CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(
                    manager,
                    provider,
                    signal,
                    ContextCompat.getMainExecutor(context),
                ) { location ->
                    if (continuation.isActive) continuation.resume(location)
                }
            } catch (_: SecurityException) {
                continuation.resume(null)
            } catch (_: IllegalArgumentException) {
                continuation.resume(null)
            }
        }
    }
}

@Composable
fun Editor(s: Studio, page: String) {
    val seedDraft = remember { s.draftEntry }
    var files by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var title by rememberSaveable { mutableStateOf(seedDraft?.place?.takeIf { it.isNotBlank() }?.let { "打卡 $it" } ?: "") }
    var body by rememberSaveable { mutableStateOf("") }
    var public by rememberSaveable { mutableStateOf(seedDraft != null) }
    var locationChosen by rememberSaveable { mutableStateOf(seedDraft != null) }
    var pickedPoi by
        rememberSaveable(
            stateSaver =
                androidx.compose.runtime.saveable.Saver<LbsPoi?, String>(
                    save = {
                        it?.let { poi ->
                            kotlinx.serialization.json.Json.encodeToString(LbsPoi.serializer(), poi)
                        }
                    },
                    restore = {
                        kotlinx.serialization.json.Json.decodeFromString(LbsPoi.serializer(), it)
                    },
                )
        ) {
            mutableStateOf(
                seedDraft?.let { e ->
                    LbsPoi(
                        id = e.id.removePrefix("poi_"),
                        title = e.place.ifBlank { e.title },
                        address = e.address.ifBlank { e.body },
                        city = e.city,
                        district = e.district,
                        category = e.tag,
                        lat = e.lat,
                        lng = e.lng,
                    )
                }
            )
        }
    LaunchedEffect(Unit) {
        if (s.draftEntry != null) s.draftEntry = null
    }
    var tag by rememberSaveable { mutableIntStateOf(0) }
    var showPoiPicker by remember { mutableStateOf(false) }
    val matchedLocal =
        pickedPoi?.let { poi ->
            places.firstOrNull { it.place == poi.title || poi.title.contains(it.place) }
        }
    val cover = matchedLocal?.image ?: R.drawable.art_xian
    var suggestedPoi by remember { mutableStateOf<LbsPoi?>(null) }
    var custom by rememberSaveable { mutableStateOf(listOf<String>()) }
    var addingTag by rememberSaveable { mutableStateOf(false) }
    var newTag by rememberSaveable { mutableStateOf("") }
    val tags = custom + listOf("小众冷门", "室内避雨", "避坑日记", "户外", "夜游")
    val pick = Picker(s, 9 - files.size) { files = (files + it).take(9) }
    val context = LocalContext.current
    var locate by remember { mutableIntStateOf(0) }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (LocationHelper.hasLocationPermission(context)) locate++
        }
    var pending by rememberSaveable { mutableStateOf("") }
    val camera =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
            if (ok) files = files + pending else if (pending != "") File(pending).delete()
            pending = ""
        }
    fun shoot() {
        if (files.size >= 9) return
        val folder = File(context.filesDir, "captures").apply { mkdirs() }
        val f = File.createTempFile("shot_", ".jpg", folder)
        pending = f.path
        runCatching {
                camera.launch(
                    FileProvider.getUriForFile(context, context.packageName + ".photos", f)
                )
            }
            .onFailure { s.hint("无法打开相机，可从相册选择") }
    }
    var autoCamera by rememberSaveable { mutableStateOf(page == "记录此刻") }
    LaunchedEffect(Unit) {
        if (autoCamera) {
            autoCamera = false
            shoot()
        }
    }
    LaunchedEffect(autoCamera, pending, locate) {
        if (autoCamera || pending.isNotEmpty() || locationChosen) return@LaunchedEffect
        if (!LocationHelper.hasLocationPermission(context)) {
            if (locate == 0) permission.launch(LocationHelper.LOCATION_PERMISSIONS)
            return@LaunchedEffect
        }
        val pos = currentNoteLocation(context)
        if (locationChosen) return@LaunchedEffect
        val lat = pos?.latitude ?: s.userLat ?: return@LaunchedEffect
        val lng = pos?.longitude ?: s.userLng ?: return@LaunchedEffect
        val geo = SupabaseStore.reverseGeocode(lat, lng).getOrNull() ?: return@LaunchedEffect
        val label = geo.landmark.ifBlank { geo.district.ifBlank { geo.city } }
        if (!locationChosen && label.isNotBlank())
            suggestedPoi =
                LbsPoi(
                    title = label,
                    city = geo.city,
                    district = geo.district,
                    address = geo.address,
                    lat = lat,
                    lng = lng,
                )
    }
    if (addingTag)
        AlertDialog(
            onDismissRequest = { addingTag = false },
            title = { Text("自定义标签") },
            text = { Field("输入标签", newTag) { newTag = it.removePrefix("#").take(18) } },
            confirmButton = {
                TextButton(
                    enabled = newTag.isNotBlank(),
                    onClick = {
                        val name = newTag.trim()
                        val existingIdx = tags.indexOfFirst { tagLabel(it) == name }
                        if (existingIdx < 0) {
                            custom = listOf(name) + custom
                            tag = 0
                        } else tag = existingIdx
                        newTag = ""
                        addingTag = false
                    },
                ) {
                    Text("使用标签")
                }
            },
            dismissButton = { TextButton({ addingTag = false }) { Text("取消") } },
        )
    Column {
        Bar(page, s::back) {
            Action(if (public) "发布" else "保存", bg = Ink) {
                when {
                    title.isBlank() && body.isBlank() && files.isEmpty() ->
                        s.hint("请先写点见闻或添加一张照片")
                    public && title.isBlank() && body.isBlank() ->
                        s.hint("公开笔记请先填写标题或正文")
                    public && pickedPoi == null -> {
                        showPoiPicker = true
                        s.hint("公开前请搜索并选择真实地点")
                    }
                    else -> {
                        val poi = pickedPoi
                        val d = s.data
                        val note =
                            Entry(
                                id = "local" + System.currentTimeMillis(),
                                author = d.user,
                                public = public,
                                title =
                                    title.trim().ifBlank {
                                        body.trim().take(25).ifBlank { "旅行记录" }
                                    },
                                body = body.trim(),
                                place = poi?.title.orEmpty(),
                                city = poi?.city?.cityName()?.ifBlank { "西安" } ?: "西安",
                                lat = poi?.lat ?: 34.2175,
                                lng = poi?.lng ?: 108.9665,
                                tag = tagValue(tags[tag]),
                                photos = files,
                                image = cover,
                                likes = 0,
                                address = poi?.address.orEmpty(),
                                district = poi?.district.orEmpty(),
                            )
                        s.publishNote(note, syncMemory = true)
                        s.back()
                        s.tab = 3
                        s.asset = 1
                    }
                }
            }
        }
        Body {
            Column(Modifier.fillMaxWidth().clip(Round).background(Color.White)) {
                Box(
                    Modifier.fillMaxWidth()
                        .aspectRatio(if (files.isEmpty()) 2.1f else 1.14f)
                        .clip(Round)
                        .background(Wash)
                ) {
                    if (files.isEmpty()) {
                        Column(
                            Modifier.fillMaxSize()
                                .clickable(onClick = pick)
                                .padding(bottom = 34.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.size(34.dp), Pine)
                            Spacer(Modifier.height(6.dp))
                            Label("添加本次旅行实拍照片（最多 9 张）", 13, Pine, true)
                        }
                    } else {
                        PhotoPages(cover, files, Modifier.fillMaxSize()) { i ->
                            files = files.filterIndexed { idx, _ -> idx != i }
                        }
                        Box(
                            Modifier.fillMaxSize()
                                .background(
                                    Brush.verticalGradient(listOf(Color.Transparent, Ink.copy(.36f)))
                                )
                        )
                    }
                    Row(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Label(
                            now("MM 月 dd 日"),
                            14,
                            if (files.isEmpty()) Gray else Color.White,
                            true,
                            Modifier.weight(1f),
                        )
                        if (files.size < 9) {
                            Row(
                                Modifier.clip(CircleShape)
                                    .background(Color.White)
                                    .clickable(onClick = pick)
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.AddPhotoAlternate,
                                    null,
                                    Modifier.size(18.dp),
                                    Ink,
                                )
                                Label(
                                    if (files.isEmpty()) "添加照片" else "相册  ${files.size}/9",
                                    13,
                                    bold = true,
                                )
                            }
                            Tool(Icons.Rounded.PhotoCamera, "拍照") { shoot() }
                        }
                    }
                }
                Column(
                    Modifier.fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    JournalInput(title, "给这一刻起个名字", true) { title = it }
                    HorizontalDivider(color = Fog)
                    JournalInput(body, "写下路上的见闻和心情…", false) { body = it }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            Modifier.weight(1f, false)
                                .clip(CircleShape)
                                .background(Sky)
                                .clickable { showPoiPicker = true }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Place, null, Modifier.size(17.dp), Color(0xff36648a))
                            Label(
                                pickedPoi?.let { "${it.city} · ${it.title}" } ?: "搜索并添加全国地点",
                                13,
                                Color(0xff294866),
                                true,
                                Modifier.padding(horizontal = 5.dp),
                                lines = 1,
                            )
                            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(16.dp), Ink)
                        }
                        if (pickedPoi != null) {
                            TextButton({
                                locationChosen = true
                                pickedPoi = null
                            }) {
                                Text("清除", color = Gray)
                            }
                        }
                    }
                    if (pickedPoi == null && suggestedPoi != null) {
                        val sp = suggestedPoi!!
                        Row(
                            Modifier.clip(CircleShape)
                                .background(Mint)
                                .clickable {
                                    pickedPoi = sp
                                    locationChosen = true
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.MyLocation, null, Modifier.size(13.dp), Pine)
                            Label("使用当前定位：${sp.city.cityName()} · ${sp.title}", 12, Pine, true, lines = 1)
                        }
                    }
                    if (showPoiPicker) {
                        PoiSearchDialog(
                            cityHint =
                                pickedPoi?.city?.takeIf { it.isNotBlank() }
                                    ?: s.detectedCity.ifBlank { "西安" },
                            userLat = s.userLat,
                            userLng = s.userLng,
                            title = "搜索并选择真实地点",
                            onDismiss = { showPoiPicker = false },
                            onSelect = {
                                locationChosen = true
                                pickedPoi = it
                            },
                        )
                    }
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Label(
                    "＋ 自定义",
                    13,
                    Leaf,
                    true,
                    Modifier.clip(CircleShape)
                        .background(Mint)
                        .clickable { addingTag = true }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
                tags.forEachIndexed { i, t ->
                    Label(
                        "# " + tagLabel(t),
                        13,
                        if (i == tag) Leaf else Gray,
                        i == tag,
                        Modifier.clip(CircleShape)
                            .background(if (i == tag) Mint else Color.White)
                            .clickable { tag = i }
                            .padding(horizontal = 13.dp, vertical = 10.dp),
                    )
                }
            }
            Column(
                Modifier.fillMaxWidth().background(Color.White, Round).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(Modifier.fillMaxWidth().background(Fog, CircleShape).padding(4.dp)) {
                    listOf("仅自己可见", "公开到探索").forEachIndexed { i, t ->
                        val selected = public == (i == 1)
                        Row(
                            Modifier.weight(1f)
                                .clip(CircleShape)
                                .background(if (selected) Color.White else Color.Transparent)
                                .clickable { public = i == 1 }
                                .padding(vertical = 11.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (i == 0) Icons.Rounded.Lock else Icons.Rounded.Public,
                                null,
                                Modifier.size(16.dp),
                                if (selected) Ink else Gray,
                            )
                            Label(
                                t,
                                13,
                                if (selected) Ink else Gray,
                                selected,
                                Modifier.padding(start = 5.dp),
                                1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JournalInput(
    value: String,
    hint: String,
    heading: Boolean,
    onChange: (String) -> Unit,
) {
    val style =
        TextStyle(
            color = Ink,
            fontSize = if (heading) 22.sp else 16.sp,
            lineHeight = if (heading) 30.sp else 26.sp,
            fontWeight = if (heading) FontWeight.Bold else FontWeight.Normal,
        )
    BasicTextField(
        value,
        onChange,
        Modifier.fillMaxWidth().heightIn(min = if (heading) 32.dp else 100.dp),
        singleLine = heading,
        textStyle = style,
        decorationBox = { field ->
            Box {
                if (value.isEmpty())
                    Text(
                        hint,
                        style = style,
                        color = if (heading) Color(0xff777774) else Color(0xff999995),
                    )
                field()
            }
        },
    )
}
