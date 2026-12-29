package com.wanderpop.app.ui.buddy

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/** A position within the displayed day, including identity to guard against a stale selection. */
internal data class ItineraryStopRef(val day: Int, val position: Int, val identity: PlanStop) {
    private fun matches(stop: PlanStop) =
        stop.name == identity.name && stop.city == identity.city &&
            stop.lat == identity.lat && stop.lng == identity.lng

    fun indexIn(plan: Plan): Int? {
        val stops = plan.stopsForDay(day)
        if (stops.getOrNull(position)?.let(::matches) == true) return position
        return stops.indices.filter { matches(stops[it]) }.singleOrNull()
    }

    fun resolve(plan: Plan): PlanStop? = indexIn(plan)?.let { plan.stopsForDay(day).getOrNull(it) }
    fun samePosition(other: ItineraryStopRef) =
        day == other.day && position == other.position && matches(other.identity)
}

internal fun Plan.itineraryStopRefs(): List<ItineraryStopRef> =
    (0 until days.coerceAtLeast(1)).flatMap { day ->
        stopsForDay(day).mapIndexed { index, stop -> ItineraryStopRef(day, index, stop) }
    }

/** Edit the exact occurrence without rewriting other day's stops or legacy day indices. */
internal fun Plan.updateItineraryStop(ref: ItineraryStopRef, transform: (PlanStop) -> PlanStop): Plan? {
    val dayIndex = ref.indexIn(this) ?: return null
    val all = allStopsIncludingPool()
    val scheduledIndices = all.indices.filter { all[it].dayIndex >= 0 }
    val targetIndex = if (scheduledIndices.any { all[it].dayIndex > 0 }) {
        scheduledIndices.filter { all[it].dayIndex == ref.day + 1 }.getOrNull(dayIndex)
    } else {
        val dayCount = days.coerceAtLeast(1)
        val perDay = ((scheduledIndices.size + dayCount - 1) / dayCount).coerceAtLeast(1)
        scheduledIndices.getOrNull(ref.day * perDay + dayIndex)
    } ?: return null
    val details = all.mapIndexed { index, stop -> if (index == targetIndex) transform(stop) else stop }
    return withItineraryRecords(details)
}

internal enum class StopField(val title: String) {
    Note("便签"), Booking("预约记录"), Cost("花费")
}

private data class StopAppearance(val label: String, val icon: ImageVector, val color: Color, val background: Color)

private fun isTrulyIndoorStop(stop: PlanStop): Boolean {
    if (!stop.isIndoor) return false
    val n = stop.name
    val explicitlyIndoor = listOf("博物", "美术", "纪念馆", "展馆", "书店", "咖啡", "十二时辰", "剧场", "科技馆", "室内", "海洋馆", "商", "店").any { n.contains(it) }
    if (explicitlyIndoor) return true
    val outdoorLandmark = listOf("塔", "公园", "城墙", "街", "广场", "湖", "山", "景区", "遗址", "古镇", "古城", "桥", "海").any { n.contains(it) }
    return !outdoorLandmark
}

private fun appearance(stop: PlanStop) = when {
    stop.stopKind == "hotel" -> StopAppearance("住宿", Icons.Rounded.Hotel, Color(0xff526b8c), Sky)
    stop.stopKind == "transit" -> StopAppearance("交通", Icons.Rounded.DirectionsTransit, Color(0xff59629a), Color(0xffeceefa))
    stop.isMeal -> StopAppearance("美食", Icons.Rounded.Restaurant, Color(0xff986237), Peach)
    isTrulyIndoorStop(stop) -> StopAppearance("室内", Icons.Rounded.Museum, Pine, Mint)
    else -> StopAppearance("景点", Icons.Rounded.Place, Pine, Mint)
}

private fun PlanStop.timeLabel(): String = when {
    startTime.isNotBlank() && endTime.isNotBlank() -> "$startTime – $endTime"
    startTime.isNotBlank() -> startTime
    else -> "时间待定"
}

private fun stopEntry(s: Studio, stop: PlanStop): Entry? =
    s.findEntry(stop.name)?.takeIf { it.place == stop.name && it.city.cityName() == stop.city.cityName() }

private fun hasSpecificCover(stop: PlanStop) = stop.coverKey.startsWith("spot_")

@Composable
private fun StopThumbnail(stop: PlanStop, entry: Entry?, modifier: Modifier = Modifier) {
    val kind = appearance(stop)
    val shape = RoundedCornerShape(16.dp)
    Box(modifier.clip(shape).background(kind.background), contentAlignment = Alignment.Center) {
        if (entry != null || hasSpecificCover(stop)) {
            Photo(entry?.image ?: drawableForKey(stop.coverKey), Modifier.fillMaxSize(), entry?.photos?.firstOrNull())
        } else {
            // A category illustration for places without their own image.
            Icon(kind.icon, null, Modifier.size(30.dp), kind.color)
        }
    }
}

/** Reading mode is intentionally compact: actual time and remarks, with editing inside the detail. */
@Composable
internal fun ItineraryStopRow(
    s: Studio,
    stop: PlanStop,
    number: Int,
    editing: Boolean = false,
    checked: Boolean = false,
    onClick: () -> Unit,
    editActions: @Composable () -> Unit = {},
) {
    val kind = appearance(stop)
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (checked) Mint.copy(.65f) else Color.White)
            .then(
                if (editing) Modifier.toggleable(checked, role = Role.Checkbox) { onClick() }
                else Modifier.clickable(role = Role.Button, onClick = onClick)
            )
            .padding(vertical = 8.dp, horizontal = if (editing) 8.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (editing) {
            Box(
                Modifier.padding(top = 20.dp).size(24.dp)
                    .background(if (checked) Pine else Color.White, CircleShape)
                    .border(1.dp, if (checked) Pine else Color(0xffaecae0), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), Color.White)
            }
        }
        if (!editing) StopThumbnail(stop, stopEntry(s, stop), Modifier.size(68.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Label(kind.label, 12, kind.color, true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("$number. ${stop.name}", 17, Ink, true, Modifier.weight(1f), lines = 2)
                if (!editing) Icon(Icons.Rounded.ChevronRight, "查看地点详情", Modifier.size(19.dp), Gray.copy(.65f))
            }
            val hasTime = stop.startTime.isNotBlank()
            val remark = stop.userNote.ifBlank { stop.tip }.trim()
            if (hasTime || remark.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().background(Wash, RoundedCornerShape(11.dp))
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (hasTime) Label(stop.timeLabel(), 14, Pine, true)
                    if (remark.isNotEmpty()) Label(remark, 14, Ink, lines = if (stop.userNote.isBlank()) 2 else 3)
                }
            }
            if (editing) editActions()
        }
    }
}

/** Bordered, compact stop card for Edit Mode with direct drag-handle reordering (no up/down arrows). */
@Composable
internal fun EditableItineraryStopCard(
    stop: PlanStop,
    number: Int,
    checked: Boolean,
    isDragging: Boolean,
    dragOffsetY: Float,
    modifier: Modifier = Modifier,
    dragHandleModifier: Modifier = Modifier,
    onToggleCheck: () -> Unit,
) {
    val kind = appearance(stop)
    val shape = RoundedCornerShape(16.dp)
    val borderColor =
        when {
            isDragging -> Pine
            checked -> Pine.copy(alpha = 0.65f)
            else -> Color(0xffd7e6f5)
        }
    val containerColor =
        when {
            isDragging -> Color.White
            checked -> Mint.copy(alpha = 0.55f)
            else -> Color.White
        }
    Row(
        modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 10f else 0f)
            .graphicsLayer {
                translationY = if (isDragging) dragOffsetY else 0f
                scaleX = if (isDragging) 1.02f else 1f
                scaleY = if (isDragging) 1.02f else 1f
            }
            .shadow(if (isDragging) 12.dp else 1.dp, shape, ambientColor = Pine.copy(.14f), spotColor = Pine.copy(.18f))
            .clip(shape)
            .background(containerColor)
            .border(if (isDragging) 1.6.dp else 1.dp, borderColor, shape)
            .toggleable(checked, role = Role.Checkbox) { onToggleCheck() }
            .padding(start = 12.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(24.dp)
                .background(if (checked) Pine else Color.White, CircleShape)
                .border(1.3.dp, if (checked) Pine else Color(0xffaecae0), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(15.dp), Color.White)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    Modifier.clip(RoundedCornerShape(6.dp))
                        .background(kind.background)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(kind.icon, null, Modifier.size(12.dp), kind.color)
                    Label(kind.label, 11, kind.color, true, lines = 1)
                }
                if (stop.startTime.isNotBlank()) {
                    Label(stop.timeLabel(), 12, Pine, true, lines = 1)
                }
            }
            Label("$number. ${stop.name}", 16, Ink, true, lines = 1)
            val preview = stop.userNote.ifBlank { stop.tip }.ifBlank { stop.address }.trim()
            if (preview.isNotEmpty()) {
                Label(preview, 12, Gray, lines = 1)
            }
        }
        Box(
            dragHandleModifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (isDragging) Mint else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.DragHandle,
                "拖拽调整顺序",
                Modifier.size(23.dp),
                if (isDragging) Pine else Gray.copy(alpha = 0.72f),
            )
        }
    }
}

@Composable
internal fun ItineraryLegRow(origin: PlanStop, dest: PlanStop, mode: String, cached: LbsRouteLeg?, onClick: () -> Unit) {
    val advice = remember(origin, dest, mode, cached) { evaluateLegTransport(origin, dest, mode, cached) }
    val tint = if (advice.warningMessage != null) Red else Gray
    Row(
        Modifier.fillMaxWidth().padding(start = 80.dp)
            .heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(transportIconFor(advice.effectiveMode), null, Modifier.size(16.dp), tint)
        Label(advice.summaryText, 12, tint, modifier = Modifier.weight(1f), lines = 2)
        if (advice.warningMessage != null) Icon(Icons.Rounded.Info, "交通建议", Modifier.size(16.dp), tint)
        Icon(Icons.Rounded.ChevronRight, "交通详情", Modifier.size(16.dp), tint)
    }
}

@Composable
internal fun StopDetailHeader(
    stop: PlanStop,
    dayLabel: String,
    onDismiss: () -> Unit,
    more: @Composable () -> Unit,
) {
    val kind = appearance(stop)
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Label(dayLabel, 12, Pine, true)
                Label(stop.name, 24, Ink, true, lines = 2)
            }
            more()
            IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "关闭地点详情", tint = Ink) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tag(kind.label, kind.background, kind.color)
            Label(stop.timeLabel(), 14, Pine, true)
        }
    }
    HorizontalDivider(color = Hairline)
}

@Composable
internal fun StopDetailBody(
    s: Studio,
    stop: PlanStop,
    issues: List<PlannerIssue>,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onEdit: ((StopField) -> Unit)? = null,
) {
    val entry = stopEntry(s, stop)
    val resolvedPhoto by
        produceState<String?>(initialValue = null, key1 = stop.name, key2 = stop.city) {
            if (entry?.photos.orEmpty().none { it.isNotBlank() }) {
                value = PlaceRecommender.resolvePhotoUrl(stop.name, stop.city)
            }
        }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp)
            .padding(bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (stop.address.isNotBlank()) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(Icons.Rounded.Place, null, Modifier.size(18.dp), Pine)
                Label(stop.address, 14, Gray, modifier = Modifier.weight(1f))
            }
        }
        if (stop.tip.isNotBlank()) {
            Label(stop.tip, 15, Ink)
        }
        val images = entry?.photos.orEmpty().filter { it.isNotBlank() }
        if (images.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                images.forEach { path ->
                    Photo(entry?.image ?: drawableForKey(stop.coverKey),
                        Modifier.width(210.dp).height(132.dp).clip(RoundedCornerShape(14.dp)), path)
                }
            }
        } else if (!resolvedPhoto.isNullOrBlank() || entry != null || hasSpecificCover(stop)) {
            Photo(
                entry?.image ?: drawableForKey(stop.coverKey),
                Modifier.fillMaxWidth().height(142.dp).clip(RoundedCornerShape(16.dp)),
                resolvedPhoto,
            )
        }
        if (stop.userNote.isNotBlank()) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Wash)
                    .clickable(enabled = onEdit != null) { onEdit?.invoke(StopField.Note) }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Label("我的便签", 12, Pine, true)
                    if (onEdit != null) Label("编辑 ›", 12, Gray)
                }
                Label(stop.userNote, 15, Ink)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Column(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Wash)
                    .clickable(enabled = onEdit != null) { onEdit?.invoke(StopField.Booking) }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Label("预约记录", 12, Gray)
                Label(if (stop.booked) "已预约 / 已购票" else "点击记录 ›", 14, if (stop.booked) Pine else Ink, true)
            }
            Column(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Wash)
                    .clickable(enabled = onEdit != null) { onEdit?.invoke(StopField.Cost) }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Label("花费", 12, Gray)
                Label(if (stop.costCny > 0) "¥${stop.costCny}" else "记一笔 ›", 15, if (stop.costCny > 0) Pine else Ink, true)
            }
        }
        issues.forEach { issue ->
            Column(Modifier.fillMaxWidth().background(Peach.copy(.65f), RoundedCornerShape(12.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Label(issue.title, 14, if (issue.severity == "HARD") Red else Ink, true)
                if (issue.detail.isNotBlank()) Label(issue.detail, 13, Gray)
                if (issue.suggestion.isNotBlank()) Label(issue.suggestion, 13, Pine)
            }
        }
    }
}

internal fun launchExternalNavigation(
    context: android.content.Context,
    lat: Double,
    lng: Double,
    name: String,
    mode: String = "driving",
): Boolean {
    val cleanName = name.trim().ifBlank { "目的地" }
    val pm = context.packageManager

    fun isInstalled(pkg: String): Boolean =
        runCatching { pm.getPackageInfo(pkg, 0); true }.getOrDefault(false)

    fun startView(uri: Uri, pkg: String? = null): Boolean =
        runCatching {
            val intent =
                Intent(Intent.ACTION_VIEW, uri).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (!pkg.isNullOrBlank()) setPackage(pkg)
                }
            context.startActivity(intent)
            true
        }.getOrDefault(false)

    // 1. 高德地图官方原生 Scheme（GCJ-02 dev=0，Uri.Builder 标准 UTF-8 参数，彻底杜绝中文乱码！）
    if (isInstalled("com.autonavi.minimap")) {
        val amapMode =
            when (mode) {
                "transit" -> "1"
                "walking" -> "2"
                "bicycling" -> "3"
                else -> "0" // driving / taxi
            }
        val amapUri =
            Uri.Builder()
                .scheme("androidamap")
                .authority("route")
                .appendPath("plan")
                .appendQueryParameter("sourceApplication", "WanderPop")
                .appendQueryParameter("dlat", "%.6f".format(java.util.Locale.US, lat))
                .appendQueryParameter("dlon", "%.6f".format(java.util.Locale.US, lng))
                .appendQueryParameter("dname", cleanName)
                .appendQueryParameter("dev", "0")
                .appendQueryParameter("t", amapMode)
                .build()
        if (startView(amapUri, "com.autonavi.minimap")) return true
    }

    // 2. 腾讯地图官方原生 Scheme（GCJ-02 原生坐标）
    if (isInstalled("com.tencent.map")) {
        val qqMode =
            when (mode) {
                "transit" -> "bus"
                "walking" -> "walk"
                "bicycling" -> "bike"
                else -> "drive"
            }
        val qqUri =
            Uri.Builder()
                .scheme("qqmap")
                .authority("map")
                .appendPath("routeplan")
                .appendQueryParameter("type", qqMode)
                .appendQueryParameter("to", cleanName)
                .appendQueryParameter("tocoord", "${"%.6f".format(java.util.Locale.US, lat)},${"%.6f".format(java.util.Locale.US, lng)}")
                .appendQueryParameter("referer", "WanderPop")
                .build()
        if (startView(qqUri, "com.tencent.map")) return true
    }

    // 3. 百度地图官方原生 Scheme（显式声明 coord_type=gcj02 自动纠偏）
    if (isInstalled("com.baidu.BaiduMap")) {
        val bdMode =
            when (mode) {
                "transit" -> "transit"
                "walking" -> "walking"
                "bicycling" -> "riding"
                else -> "driving"
            }
        val bdUri =
            Uri.Builder()
                .scheme("baidumap")
                .authority("map")
                .appendPath("direction")
                .appendQueryParameter("destination", "latlng:${"%.6f".format(java.util.Locale.US, lat)},${"%.6f".format(java.util.Locale.US, lng)}|name:$cleanName")
                .appendQueryParameter("coord_type", "gcj02")
                .appendQueryParameter("mode", bdMode)
                .appendQueryParameter("src", "andr.wanderpop.app")
                .build()
        if (startView(bdUri, "com.baidu.BaiduMap")) return true
    }

    // 4. 通用 geo: 兜底（不使用手动双重编码，保留原始中文避免乱码）
    val geoUri = Uri.parse("geo:${"%.6f".format(java.util.Locale.US, lat)},${"%.6f".format(java.util.Locale.US, lng)}?q=${"%.6f".format(java.util.Locale.US, lat)},${"%.6f".format(java.util.Locale.US, lng)}($cleanName)")
    return startView(geoUri)
}

@Composable
internal fun StopDetailActions(stop: PlanStop, onEdit: (StopField) -> Unit, onNavigationUnavailable: () -> Unit) {
    val context = LocalContext.current
    ItineraryActionBar {
        StopAction("导航", Icons.Rounded.NearMe, Modifier.weight(1f)) {
            if (!launchExternalNavigation(context, stop.lat, stop.lng, stop.name, stop.legMode.ifBlank { "driving" })) {
                onNavigationUnavailable()
            }
        }
        StopAction("便签", Icons.AutoMirrored.Rounded.StickyNote2, Modifier.weight(1f), primary = true) {
            onEdit(StopField.Note)
        }
        StopAction(if (stop.booked) "已预约" else "预约", Icons.Rounded.ConfirmationNumber, Modifier.weight(1f)) {
            onEdit(StopField.Booking)
        }
        StopAction("花费", Icons.Rounded.AccountBalanceWallet, Modifier.weight(1f)) {
            onEdit(StopField.Cost)
        }
    }
}

@Composable
internal fun ItineraryActionBar(content: @Composable RowScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color.White)) {
        HorizontalDivider(color = Hairline)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            content = content,
        )
    }
}

@Composable
internal fun StopAction(label: String, icon: ImageVector, modifier: Modifier, primary: Boolean = false, action: () -> Unit) {
    val color = if (primary) Color.White else Pine
    Column(
        modifier.heightIn(min = 55.dp).clip(RoundedCornerShape(15.dp))
            .background(if (primary) Pine else Wash).clickable(role = Role.Button, onClick = action).padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(icon, null, Modifier.size(21.dp), color)
        Label(label, 12, color, true, lines = 2)
    }
}

@Composable
internal fun StopFieldEditor(stop: PlanStop, field: StopField, onDismiss: () -> Unit, onSave: (PlanStop) -> Unit) {
    when (field) {
        StopField.Note -> StopNoteEditorPage(stop, onDismiss, onSave)
        StopField.Booking -> StopBookingEditorPage(stop, onDismiss, onSave)
        StopField.Cost -> StopCostEditorPage(stop, onDismiss, onSave)
    }
}
