package com.wanderpop.app.ui.buddy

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

val Ink = Color(0xff1e1e20)
val Gray = Color(0xff5f6168)
val Milk = Color(0xfffbfaf8)
val Fog = Color(0xffefefe9)
val Lime = Color(0xffcfe89c)
val Mint = Color(0xffe8f3d6)
val Leaf = Color(0xff224f40)
val DockHeight = 72.dp
val Peach = Color(0xffffeadc)
val Sky = Color(0xffe5f1ff)
val Red = Color(0xffcc5144)
val Round = RoundedCornerShape(20.dp)
val tones = listOf(Peach, Sky, Mint, Color(0xfffff0be))

private val remoteBitmapCache = LruCache<String, ImageBitmap>(48)

private fun sha256Hex(input: String): String =
    MessageDigest.getInstance("SHA-256").digest(input.toByteArray()).joinToString("") {
        "%02x".format(it)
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
            value =
                withContext(Dispatchers.IO) {
                    runCatching {
                            if (file.startsWith("http://") || file.startsWith("https://")) {
                                val cacheDir =
                                    File(context.cacheDir, "img_cache").apply { mkdirs() }
                                val cached = File(cacheDir, sha256Hex(file) + ".img")
                                if (!cached.exists() || cached.length() == 0L) {
                                    val req = Request.Builder().url(file).get().build()
                                    SupabaseStore.httpClient.newCall(req).execute().use { resp ->
                                        if (resp.isSuccessful) {
                                            resp.body?.bytes()?.let { cached.writeBytes(it) }
                                        }
                                    }
                                }
                                if (cached.exists() && cached.length() > 0L) {
                                    decodeSampledFile(cached.path)?.also {
                                        remoteBitmapCache.put(file, it)
                                    }
                                } else null
                            } else {
                                decodeSampledFile(file)?.also { remoteBitmapCache.put(file, it) }
                            }
                        }
                        .getOrNull()
                }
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
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(if (id < 0) Mint else tones[id % 4]),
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
                .border(0.8.dp, Color(0xffe8e9e4), CircleShape),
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
                        color = if (selected) Color.Transparent else Color(0xffe4e6e0),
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
