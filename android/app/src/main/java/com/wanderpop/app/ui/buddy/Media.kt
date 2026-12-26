package com.wanderpop.app.ui.buddy

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.core.content.FileProvider
import com.wanderpop.app.R
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Picker(s: Studio, limit: Int = 20, receive: (List<String>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(receive)
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
            scope.launch {
                val files =
                    withContext(Dispatchers.IO) {
                        uris.take(limit.coerceAtLeast(0)).mapNotNull { uri ->
                            runCatching {
                                    val opts =
                                        BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                    context.contentResolver.openInputStream(uri)?.use {
                                        BitmapFactory.decodeStream(it, null, opts)
                                    }
                                    opts.inJustDecodeBounds = false
                                    while (
                                        maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize >
                                            1600
                                    ) opts.inSampleSize *= 2
                                    val bmp =
                                        context.contentResolver.openInputStream(uri)?.use {
                                            BitmapFactory.decodeStream(it, null, opts)
                                        } ?: return@runCatching null
                                    val file =
                                        File.createTempFile("photo_", ".jpg", context.filesDir)
                                    file.outputStream().use {
                                        bmp.compress(Bitmap.CompressFormat.JPEG, 90, it)
                                    }
                                    bmp.recycle()
                                    file.path
                                }
                                .getOrNull()
                        }
                    }
                if (files.isNotEmpty()) latest(files)
                else if (uris.isNotEmpty()) s.hint("无法添加图片，请检查数量或格式")
            }
        }
    return { launcher.launch("image/*") }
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

@Composable
fun Editor(s: Studio, page: String) {
    var files by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var public by rememberSaveable { mutableStateOf(false) }
    var sync by rememberSaveable { mutableStateOf(true) }
    var pickedPoi by remember { mutableStateOf<LbsPoi?>(null) }
    var tag by rememberSaveable { mutableIntStateOf(0) }
    var showPoiPicker by remember { mutableStateOf(false) }
    val matchedLocal = pickedPoi?.let { poi -> places.firstOrNull { it.place == poi.title || poi.title.contains(it.place) } }
    val cover = matchedLocal?.image ?: R.drawable.art_coast
    val tags = listOf("小众冷门", "室内避雨", "避坑日记", "户外", "夜游")
    val pick = Picker(s, 9 - files.size) { files = (files + it).take(9) }
    val context = LocalContext.current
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
    Column {
        Bar(page, s::back) {
            Action(if (public) "发布" else "保存", bg = Ink) {
                when {
                    files.isEmpty() && title.isBlank() && body.isBlank() -> s.hint("添加一张照片或写点什么")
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
                                    title.ifBlank {
                                        body.take(25).ifBlank { "此刻的${poi?.title ?: "心情"}" }
                                    },
                                body = body,
                                place = poi?.title.orEmpty(),
                                city = poi?.city?.ifBlank { "西安" } ?: "西安",
                                lat = poi?.lat ?: 34.2175,
                                lng = poi?.lng ?: 108.9665,
                                tag = tags[tag],
                                photos = files,
                                image = cover,
                                address = poi?.address.orEmpty(),
                                district = poi?.district.orEmpty(),
                            )
                        s.publishNote(note, sync)
                        s.back()
                        s.tab = 3
                        s.asset = 1
                    }
                }
            }
        }
        Body {
            Column(Modifier.fillMaxWidth().clip(Round).background(Color.White)) {
                Box(Modifier.fillMaxWidth().aspectRatio(2.05f).clip(Round)) {
                    Photo(cover, Modifier.fillMaxSize(), files.firstOrNull())
                    Box(
                        Modifier.fillMaxSize()
                            .background(
                                Brush.verticalGradient(listOf(Color.Transparent, Ink.copy(.36f)))
                            )
                    )
                    if (files.isNotEmpty())
                        Box(Modifier.align(Alignment.TopEnd).padding(10.dp)) {
                            Tool(Icons.Rounded.Close, "移除封面") { files = files.drop(1) }
                        }
                    Row(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Label(now("MM 月 dd 日"), 14, Color.White, true, Modifier.weight(1f))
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
                    Images(files.drop(1)) { files = files - it }
                    JournalInput(title, "给这一刻起个名字", true) { title = it }
                    HorizontalDivider(color = Fog)
                    JournalInput(body, "写下路上的见闻和心情…", false) { body = it }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            Modifier.clip(CircleShape)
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
                            TextButton({ pickedPoi = null }) { Text("清除", color = Gray) }
                        }
                    }
                    if (showPoiPicker) {
                        PoiSearchDialog(
                            cityHint = s.detectedCity.ifBlank { "西安" },
                            userLat = s.userLat,
                            userLng = s.userLng,
                            title = "选择真实地点（腾讯位置服务）",
                            onDismiss = { showPoiPicker = false },
                            onSelect = { pickedPoi = it },
                        )
                    }
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                tags.forEachIndexed { i, t ->
                    Label(
                        "# " + t,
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Face(size = 36)
                    Column(Modifier.weight(1f)) {
                        Label("让${s.data.pet}记住这次旅行", 14, bold = true, lines = 1)
                        Label("只同步偏好标签", 12, Gray)
                    }
                    Switch(sync, { sync = it })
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
