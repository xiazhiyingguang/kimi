package com.wanderpop.app.ui.buddy

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun PhotoPages(
    cover: Int,
    files: List<String>,
    modifier: Modifier,
    remove: ((Int) -> Unit)? = null,
) {
    val count = files.size.coerceAtLeast(1)
    val pager = rememberPagerState { count }
    var full by remember { mutableStateOf(false) }
    val index = pager.currentPage.coerceAtMost(count - 1)
    Column {
        Box(modifier.background(Fog)) {
            if (!full)
                HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
                    key(files.getOrNull(i), cover) {
                        Photo(
                            cover,
                            Modifier.fillMaxSize().clickable { full = true },
                            files.getOrNull(i),
                        )
                    }
                }
            if (count > 1)
                Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                    Tag("${index+1} / $count", Ink.copy(.55f), Color.White)
                }
            if (remove != null && files.isNotEmpty())
                Box(Modifier.padding(10.dp)) {
                    Tool(Icons.Rounded.DeleteOutline, "移除当前照片", Color.White.copy(.9f)) {
                        remove(index)
                    }
                }
        }
        if (count > 1 && remove == null)
            Row(
                Modifier.fillMaxWidth().padding(top = 11.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            ) {
                repeat(count) {
                    Spacer(
                        Modifier.size(6.dp)
                            .background(if (it == index) Leaf else Color.LightGray, CircleShape)
                    )
                }
            }
    }
    if (full)
        Dialog({ full = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
                    Photo(
                        cover,
                        Modifier.fillMaxSize().clickable { full = false },
                        files.getOrNull(i),
                        ContentScale.Fit,
                    )
                }
                Box(Modifier.padding(14.dp)) { Tool(Icons.Rounded.Close, "关闭预览") { full = false } }
                Box(Modifier.align(Alignment.BottomCenter).padding(22.dp)) {
                    Tag("${index+1} / $count", Ink, Color.White)
                }
            }
        }
}
