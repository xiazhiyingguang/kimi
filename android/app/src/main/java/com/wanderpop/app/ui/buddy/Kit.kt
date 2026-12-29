package com.wanderpop.app.ui.buddy

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wanderpop.app.R
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

val Ink = Color(0xff182230)
val Gray = Color(0xff607083)
val Milk = Color(0xfff1f9ff)
val Fog = Color(0xffddf1fe)
val Lime = Color(0xff8be0ff)
val Mint = Color(0xffe0f4ff)
val Leaf = Color(0xff0e76d8)
val DockHeight = 72.dp
val Peach = Color(0xffffede6)
val Sky = Color(0xffd4eeff)
val Red = Color(0xffff5e7e)
val Round = RoundedCornerShape(20.dp)
val tones = listOf(Sky, Color(0xfffff4c2), Peach, Color(0xffe6eeff))

/**
 * 每只萌宠的专属主题色（与全站晴空蓝 UI 解耦）：
 * -1: 青蛙绿帽兔兔 (buddy.png) — 保留原本的青团绿
 *  0: 橘子帽小橘猫 (visitors.png 左上) — 蜜橘橙
 *  1: 牛仔帽小蓝熊 (visitors.png 右上) — 牛仔晴蓝
 *  2: 紫贝雷帽垂耳兔 (visitors.png 左下) — 香芋紫
 *  3: 向日葵小狗 (visitors.png 右下) — 向日葵暖黄
 */
data class PetStyle(
    val bgSoft: Color,
    val bgGlow: Color,
    val accent: Color,
    val label: String,
)

fun petStyleFor(slot: Int): PetStyle =
    when {
        slot < 0 ->
            PetStyle(
                bgSoft = Color(0xffe8f5d8),
                bgGlow = Color(0xffc6e699),
                accent = Color(0xff2f7a4d),
                label = "青蛙帽兔兔",
            )
        slot % 4 == 0 ->
            PetStyle(
                bgSoft = Color(0xffffefe0),
                bgGlow = Color(0xffffce9c),
                accent = Color(0xffce6718),
                label = "橘子帽小猫",
            )
        slot % 4 == 1 ->
            PetStyle(
                bgSoft = Color(0xffe2f2ff),
                bgGlow = Color(0xff9dd3ff),
                accent = Color(0xff1776d2),
                label = "牛仔帽蓝熊",
            )
        slot % 4 == 2 ->
            PetStyle(
                bgSoft = Color(0xfff1e8ff),
                bgGlow = Color(0xffd5beff),
                accent = Color(0xff7048c6),
                label = "紫贝雷垂耳兔",
            )
        else ->
            PetStyle(
                bgSoft = Color(0xfffff5d1),
                bgGlow = Color(0xffffdf7a),
                accent = Color(0xffb57a0c),
                label = "向日葵小狗",
            )
    }

fun resolvePetSlot(avatarKey: String, avatarSlot: Int, fallbackSeed: String): Int {
    if (avatarKey.startsWith("visitor_")) {
        avatarKey.removePrefix("visitor_").toIntOrNull()?.let { return it.coerceIn(0, 3) }
    }
    if (avatarSlot in 0..3 && (avatarSlot > 0 || fallbackSeed.isBlank())) {
        return avatarSlot
    }
    if (fallbackSeed.isNotBlank()) {
        return (fallbackSeed.hashCode() and Int.MAX_VALUE) % 4
    }
    return avatarSlot.coerceIn(0, 3)
}

private val remoteBitmapCache = LruCache<String, ImageBitmap>(36)

private val fastImageClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
}

private fun sha256Hex(input: String): String =
    MessageDigest.getInstance("SHA-256").digest(input.toByteArray()).joinToString("") {
        "%02x".format(it)
    }

/**
 * 将远程图片 URL 或本地路径统一解析为可读本地缓存文件路径（0ms 命中磁盘缓存），
 * 供 Compose Photo 与腾讯地图 Canvas 标点卡片共用同一份实拍图！
 */
suspend fun ensureCachedImageFile(context: Context, fileOrUrl: String?): String? {
    if (fileOrUrl.isNullOrBlank()) return null
    if (!fileOrUrl.startsWith("http://") && !fileOrUrl.startsWith("https://")) {
        return if (File(fileOrUrl).exists()) fileOrUrl else null
    }
    return withContext(Dispatchers.IO) {
        runCatching {
            val cacheDir = File(context.cacheDir, "img_cache").apply { mkdirs() }
            val cached = File(cacheDir, sha256Hex(fileOrUrl) + ".img")
            if (!cached.exists() || cached.length() == 0L) {
                val req =
                    Request.Builder()
                        .url(fileOrUrl)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14)")
                        .get()
                        .build()
                fastImageClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        resp.body?.bytes()?.takeIf { it.isNotEmpty() }?.let { cached.writeBytes(it) }
                    }
                }
            }
            if (cached.exists() && cached.length() > 0L) cached.absolutePath else null
        }.getOrNull()
    }
}

private fun decodeSampledFile(path: String): ImageBitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, options)
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 1600) {
        options.inSampleSize *= 2
    }
    return BitmapFactory.decodeFile(path, options)?.asImageBitmap()
}

@Composable
fun Photo(
    res: Int,
    modifier: Modifier,
    file: String? = null,
    scale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    val bitmap by
        produceState<ImageBitmap?>(
            initialValue = file?.let { remoteBitmapCache.get(it) },
            key1 = file,
        ) {
            if (file.isNullOrBlank()) {
                value = null
                return@produceState
            }
            remoteBitmapCache.get(file)?.let {
                value = it
                return@produceState
            }
            val localPath = ensureCachedImageFile(context, file)
            value =
                if (localPath != null) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            decodeSampledFile(localPath)?.also { remoteBitmapCache.put(file, it) }
                        }.getOrNull()
                    }
                } else null
        }
    if (bitmap != null) Image(bitmap!!, null, modifier, contentScale = scale)
    else Image(painterResource(res), null, modifier, contentScale = scale)
}

@Composable
fun MyAvatar(size: Int, avatarUrl: String = "") {
    if (avatarUrl.isNotBlank()) {
        Photo(R.drawable.art_me, Modifier.size(size.dp).clip(CircleShape), avatarUrl)
    } else {
        Image(
            painterResource(R.drawable.art_me),
            "我的头像",
            Modifier.size(size.dp).clip(CircleShape),
            contentScale = ContentScale.Crop,
        )
    }
}

@Composable
fun Face(id: Int = -1, size: Int = 52) {
    val style = petStyleFor(id)
    Box(
        Modifier.size(size.dp)
            .clip(CircleShape)
            .background(style.bgSoft)
            .border(1.2.dp, style.bgGlow, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            id < 0 -> Photo(R.drawable.buddy, Modifier.fillMaxSize())
            id >= 4 -> Photo(places[if (id == 4) 11 else 7].image, Modifier.fillMaxSize())
            else -> {
                val sheet = ImageBitmap.imageResource(R.drawable.visitors)
                val w = sheet.width / 2
                val h = sheet.height / 2
                Image(
                    BitmapPainter(sheet, IntOffset(id % 2 * w, id / 2 * h), IntSize(w, h)),
                    null,
                    Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
fun Label(
    value: String,
    size: Int = 14,
    color: Color = Ink,
    bold: Boolean = false,
    modifier: Modifier = Modifier,
    lines: Int = Int.MAX_VALUE,
) {
    Text(
        value,
        modifier,
        color,
        size.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        lineHeight = (size * 1.4).sp,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Tool(icon: ImageVector, desc: String, bg: Color = Color.White, action: () -> Unit) {
    IconButton(action, Modifier.size(48.dp)) {
        Box(
            Modifier.size(40.dp)
                .shadow(3.dp, CircleShape, ambientColor = Color.Black.copy(.08f))
                .background(bg, CircleShape)
                .border(0.8.dp, Hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, desc, tint = Ink, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun Action(title: String, modifier: Modifier = Modifier, bg: Color = Pine, action: () -> Unit) {
    val darkBg = bg == Ink || bg == Pine || bg == Leaf
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = action)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Label(title, 14, if (darkBg) Color.White else Ink, true, lines = 1)
    }
}

@Composable
fun Tag(title: String, bg: Color = Mint, color: Color = Leaf) {
    Label(
        title,
        11,
        color,
        true,
        Modifier.background(bg, CircleShape).padding(horizontal = 9.dp, vertical = 4.dp),
        1,
    )
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    bg: Color = Color.White,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .shadow(
                5.dp,
                Round,
                ambientColor = Color.Black.copy(.09f),
                spotColor = Color.Black.copy(.09f),
            )
            .background(bg, Round)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun Bar(title: String, back: (() -> Unit)? = null, end: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (back != null) Tool(Icons.Rounded.ChevronLeft, "返回", action = back)
        Label(title, if (back == null) 29 else 18, Ink, true, Modifier.weight(1f), 1)
        end()
    }
}

@Composable
fun Choices(
    items: List<String>,
    index: Int,
    trailingPadding: androidx.compose.ui.unit.Dp = 0.dp,
    choose: (Int) -> Unit,
) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(end = trailingPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEachIndexed { i, s ->
            val selected = i == index
            Label(
                s,
                13,
                if (selected) Color.White else Ink,
                selected,
                Modifier.clip(CircleShape)
                    .background(if (selected) Pine else Color.White)
                    .border(
                        width = if (selected) 0.dp else 1.dp,
                        color = if (selected) Color.Transparent else Hairline,
                        shape = CircleShape,
                    )
                    .clickable { choose(i) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                lines = 1,
            )
        }
    }
}

@Composable
fun Body(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp),
        content = content,
    )
}

@Composable
fun Field(title: String, value: String, multi: Boolean = false, update: (String) -> Unit) {
    OutlinedTextField(
        value,
        update,
        Modifier.fillMaxWidth(),
        label = { Text(title) },
        shape = RoundedCornerShape(18.dp),
        singleLine = !multi,
        minLines = if (multi) 3 else 1,
    )
}

@Composable
fun Option(
    title: String,
    icon: ImageVector = Icons.Rounded.Star,
    bg: Color = Mint,
    action: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(Round).clickable(onClick = action).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            icon,
            null,
            Modifier.background(bg, RoundedCornerShape(13.dp)).padding(9.dp).size(20.dp),
            Ink,
        )
        Label(title, 15, Ink, true, Modifier.weight(1f))
        Icon(Icons.Rounded.ChevronRight, null, tint = Gray)
    }
}
