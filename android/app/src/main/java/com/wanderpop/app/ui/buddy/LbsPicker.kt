package com.wanderpop.app.ui.buddy

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlin.math.*
import kotlinx.coroutines.delay

fun haversineMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Int {
    val r = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLng = Math.toRadians(lng2 - lng1)
    val a =
        sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
    return (2 * r * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))).roundToInt()
}

fun formatDistanceMeters(meters: Int): String =
    when {
        meters < 1000 -> "${meters.coerceAtLeast(10)} m"
        meters < 100_000 -> String.format(java.util.Locale.US, "%.1f km", meters / 1000.0)
        else -> "${meters / 1000} km"
    }

@Composable
fun PoiSearchDialog(
    cityHint: String,
    userLat: Double? = null,
    userLng: Double? = null,
    title: String = "搜索全国真实地点",
    onDismiss: () -> Unit,
    onSelect: (LbsPoi) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<LbsPoi>>(emptyList()) }

    LaunchedEffect(query, cityHint) {
        if (query.trim().length < 2) {
            results = emptyList()
            error = ""
            searching = false
            return@LaunchedEffect
        }
        delay(320)
        searching = true
        error = ""
        SupabaseStore.searchPois(query.trim(), cityHint, userLat, userLng)
            .onSuccess { results = it }
            .onFailure { error = it.message ?: "搜索失败" }
        searching = false
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth()
                .heightIn(max = 560.dp)
                .clip(Round)
                .background(Milk)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(title, 18, bold = true, modifier = Modifier.weight(1f))
                TextButton(onDismiss) { Text("关闭") }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Gray) },
                placeholder = { Text("输入任意地点，如 西湖 / 宽窄巷子 / 钟楼") },
                shape = RoundedCornerShape(18.dp),
                singleLine = true,
            )
            if (searching) {
                Label("正在通过腾讯位置服务检索…", 12, Leaf, true)
            } else if (error.isNotBlank()) {
                Label(error, 12, Red)
            }

            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (results.isNotEmpty()) {
                    item { Label("腾讯位置服务实时结果", 12, Gray, true) }
                    items(results, key = { it.id.ifBlank { "${it.title}_${it.lat}" } }) { poi ->
                        PoiResultRow(poi) {
                            onSelect(poi)
                            onDismiss()
                        }
                    }
                } else if (query.trim().length < 2) {
                    item { Label("热门常去地点（也可直接输入关键词搜索全国）", 12, Gray, true) }
                    items(places, key = { it.place }) { e ->
                        val dist =
                            if (userLat != null && userLng != null) {
                                haversineMeters(userLat, userLng, e.lat, e.lng)
                            } else null
                        PoiResultRow(
                            LbsPoi(
                                id = e.id,
                                title = e.place,
                                address = "${e.city} · ${e.tag}",
                                city = e.city,
                                lat = e.lat,
                                lng = e.lng,
                                distanceMeters = dist,
                            )
                        ) { poi ->
                            onSelect(poi)
                            onDismiss()
                        }
                    }
                } else if (!searching && error.isBlank()) {
                    item { Label("没有找到相关地点，试试换个关键词", 13, Gray) }
                }
            }
        }
    }
}

@Composable
private fun PoiResultRow(poi: LbsPoi, onClick: (LbsPoi) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .clickable { onClick(poi) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Rounded.Place, null, Modifier.size(20.dp), Leaf)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Label(poi.title, 15, Ink, true, lines = 1)
            val sub =
                listOf(poi.city, poi.district, poi.address)
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(" · ")
            if (sub.isNotBlank()) Label(sub, 12, Gray, lines = 1)
        }
        poi.distanceMeters?.let { d ->
            Tag(formatDistanceMeters(d), Mint, Leaf)
        }
    }
}
