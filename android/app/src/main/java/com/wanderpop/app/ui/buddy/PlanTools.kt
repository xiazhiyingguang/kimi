package com.wanderpop.app.ui.buddy

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Base64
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// ============================================================
// D1: 行程口令编解码（GZIP + URL-Safe Base64，跨账号/离线可用）
// ============================================================

@Serializable
private data class ShareStopPayload(
    val n: String,
    val c: String = "",
    val la: Double,
    val ln: Double,
    val d: Int = 1,
    val s: String = "",
    val e: String = "",
    val m: String = "",
    val k: String = "",
    val un: String = "",
    val cy: Int = 0,
    val bk: Boolean = false,
    val ind: Boolean = false,
    val ml: Boolean = false,
)

@Serializable
private data class SharePlanPayload(
    val v: Int = 1,
    val t: String,
    val days: Int,
    val dep: Long,
    val mode: String = "walking",
    val mc: Boolean = false,
    val stops: List<ShareStopPayload>,
)

object PlanShareCodec {
    private val codecJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val codeRegex = Regex("""#WP-([A-Za-z0-9_\-]+)#""")

    fun encodeShareMessage(plan: Plan): String {
        val stops = plan.allStopsIncludingPool()
        val payload =
            SharePlanPayload(
                t = plan.title.take(40),
                days = plan.days.coerceIn(1, 10),
                dep = plan.departureMillis(),
                mode = plan.settings?.mode ?: "walking",
                mc = plan.settings?.allowMultiCity == true,
                stops =
                    stops.map { st ->
                        ShareStopPayload(
                            n = st.name,
                            c = st.city,
                            la = st.lat,
                            ln = st.lng,
                            d = st.dayIndex,
                            s = st.startTime,
                            e = st.endTime,
                            m = st.legMode,
                            k = st.stopKind,
                            un = st.userNote.take(80),
                            cy = st.costCny,
                            bk = st.booked,
                            ind = st.isIndoor,
                            ml = st.isMeal,
                        )
                    },
            )
        val rawBytes = codecJson.encodeToString(payload).toByteArray(Charsets.UTF_8)
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(rawBytes) }
        val encoded = Base64.encodeToString(bos.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val totalDays = plan.days.coerceAtLeast(1)
        val nights = (totalDays - 1).coerceAtLeast(0)
        return "【WanderPop 行程分享】${plan.title}（${totalDays}天${nights}晚 · ${plan.resolvedStops().size}站）\n" +
            "复制整段，打开「我的 → 使用口令」即可一键导入：\n#WP-$encoded#"
    }

    fun containsCode(text: String): Boolean = codeRegex.containsMatchIn(text)

    fun decodeToPlan(rawText: String): Result<Plan> = runCatching {
        val token = codeRegex.find(rawText)?.groupValues?.getOrNull(1)
            ?: error("未识别到有效的 #WP-...# 行程口令")
        val compressed = Base64.decode(token, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val jsonStr = GZIPInputStream(ByteArrayInputStream(compressed)).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val payload = codecJson.decodeFromString<SharePlanPayload>(jsonStr)
        val days = payload.days.coerceIn(1, 10)
        val settings =
            TripSettings(
                departure = payload.dep.takeIf { it > 0L } ?: (System.currentTimeMillis() + 86_400_000L),
                pace = 1,
                mode = payload.mode.ifBlank { "walking" },
                lateStart = false,
                avoidQueues = true,
                allowMultiCity = payload.mc,
            )
        val details =
            payload.stops.map { st ->
                PlanStop(
                    name = st.n,
                    city = st.c.ifBlank { "西安" },
                    lat = st.la,
                    lng = st.ln,
                    dayIndex = st.d,
                    startTime = st.s,
                    endTime = st.e,
                    legMode = st.m,
                    stopKind = st.k,
                    userNote = st.un,
                    costCny = st.cy,
                    booked = st.bk,
                    isIndoor = st.ind,
                    isMeal = st.ml,
                )
            }
        Plan(
            title = payload.t.ifBlank { "导入的出行计划" },
            dates = settings.range(days),
            status = "待出发",
            stops = emptyList(),
            id = "plan_${UUID.randomUUID().toString().take(8)}",
            days = days,
            stopDetails = details,
            stopPlaces = details.filter { it.dayIndex >= 0 }.map { it.name },
            settings = settings,
        )
    }
}

fun copyTextToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

fun readTextFromClipboard(context: Context): String {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
    return cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
}

@Composable
fun SharePlanCodeDialog(
    plan: Plan,
    onDismiss: () -> Unit,
    onCopied: () -> Unit,
) {
    val context = LocalContext.current
    val shareText = remember(plan) { PlanShareCodec.encodeShareMessage(plan) }
    LaunchedEffect(shareText) {
        copyTextToClipboard(context, "WanderPop行程口令", shareText)
        onCopied()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("行程口令已复制") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Label("发给微信/QQ队友，对方打开「我的 → 使用口令」粘贴即可 1:1 复刻这份行程（含日程、交通方式与便签）。", 13, Gray)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Wash,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Label(shareText, 12, Ink, modifier = Modifier.padding(12.dp), lines = 6)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    copyTextToClipboard(context, "WanderPop行程口令", shareText)
                    onCopied()
                    onDismiss()
                }
            ) { Text("再次复制并关闭", color = Pine, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
fun ImportPlanCodeDialog(
    onDismiss: () -> Unit,
    onImportPlan: (Plan) -> Unit,
) {
    val context = LocalContext.current
    val clipSeed = remember { readTextFromClipboard(context).takeIf { PlanShareCodec.containsCode(it) }.orEmpty() }
    var rawInput by remember { mutableStateOf(clipSeed) }
    val decodedResult =
        remember(rawInput) {
            if (rawInput.isBlank()) null else PlanShareCodec.decodeToPlan(rawInput)
        }
    val decodedPlan = decodedResult?.getOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("使用行程口令导入") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (clipSeed.isNotBlank()) {
                    Tag("已自动读取剪贴板中的行程口令", Mint, Pine)
                }
                Field("粘贴包含 #WP-...# 的行程口令", rawInput, multi = true) { rawInput = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { rawInput = readTextFromClipboard(context) }
                    ) { Text("粘贴剪贴板", color = Pine) }
                    if (rawInput.isNotBlank()) {
                        TextButton(onClick = { rawInput = "" }) { Text("清空", color = Gray) }
                    }
                }
                if (decodedPlan != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Mint.copy(.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Label("识别成功 · ${decodedPlan.title}", 14, Pine, true)
                            Label(
                                "${decodedPlan.dates} · ${decodedPlan.days}天 · ${decodedPlan.resolvedStops().size} 个地点",
                                12,
                                Ink,
                            )
                        }
                    }
                } else if (rawInput.isNotBlank()) {
                    Label(decodedResult?.exceptionOrNull()?.message ?: "口令格式不正确", 12, Red)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = decodedPlan != null,
                onClick = {
                    decodedPlan?.let {
                        onImportPlan(it)
                        onDismiss()
                    }
                },
            ) { Text("导入到我的计划", color = if (decodedPlan != null) Pine else Gray, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

// ============================================================
// D2: 行前「行李清单」与「预算账本」底部弹窗
// ============================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PackingChecklistSheet(
    plan: Plan,
    onDismiss: () -> Unit,
    onUpdateChecklist: (List<ChecklistItem>) -> Unit,
) {
    val items = remember(plan) { plan.resolvedChecklist() }
    var newItemText by remember { mutableStateOf("") }
    val doneCount = items.count { it.checked }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .fillMaxHeight(0.82f)
                .imePadding()
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label("行前行李清单", 20, Ink, true)
                    Label("已备齐 $doneCount / ${items.size} 项 · 同步保存至本行程", 12, Gray)
                }
                TextButton(
                    onClick = {
                        val seeded = defaultPackingListFor(plan)
                        val existingLabels = items.map { it.label }.toSet()
                        val merged = items + seeded.filterNot { it.label in existingLabels }
                        onUpdateChecklist(merged)
                    }
                ) { Text("补全建议项", color = Pine) }
            }

            // Progress bar
            val ratio = if (items.isEmpty()) 0f else doneCount.toFloat() / items.size.toFloat()
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Wash)) {
                Box(Modifier.fillMaxWidth(ratio).fillMaxHeight().clip(CircleShape).background(Pine))
            }

            // Add custom item row
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = newItemText,
                    onValueChange = { newItemText = it.take(32) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("添加物品，如 墨镜 / 相机电池 / 晕车药", fontSize = 13.sp, color = Gray) },
                    shape = RoundedCornerShape(14.dp),
                    singleLine = true,
                )
                Action("添加", bg = Pine) {
                    val clean = newItemText.trim()
                    if (clean.isNotEmpty()) {
                        onUpdateChecklist(
                            items + ChecklistItem("chk_${UUID.randomUUID().toString().take(6)}", clean, "自定义", false)
                        )
                        newItemText = ""
                    }
                }
            }

            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items.forEach { item ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (item.checked) Wash.copy(.55f) else Color.White)
                            .border(1.dp, Hairline, RoundedCornerShape(14.dp))
                            .clickable {
                                onUpdateChecklist(
                                    items.map { if (it.id == item.id) it.copy(checked = !it.checked) else it }
                                )
                            }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier.size(22.dp)
                                .clip(CircleShape)
                                .background(if (item.checked) Pine else Color.Transparent)
                                .border(
                                    width = if (item.checked) 0.dp else 1.5.dp,
                                    color = if (item.checked) Color.Transparent else Color(0xffc5c7c1),
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (item.checked) Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), Color.White)
                        }
                        Text(
                            item.label,
                            color = if (item.checked) Gray else Ink,
                            fontSize = 14.sp,
                            fontWeight = if (item.checked) FontWeight.Normal else FontWeight.Medium,
                            textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None,
                            modifier = Modifier.weight(1f),
                        )
                        Tag(item.category, if (item.checked) Fog else Mint, if (item.checked) Gray else Pine)
                        IconButton(
                            onClick = { onUpdateChecklist(items.filterNot { it.id == item.id }) },
                            modifier = Modifier.size(26.dp),
                        ) {
                            Icon(Icons.Rounded.Close, "删除", Modifier.size(15.dp), Gray)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripBudgetSheet(
    plan: Plan,
    onDismiss: () -> Unit,
    onEditStopCost: (Int, Int) -> Unit,
) {
    val totalDays = plan.days.coerceAtLeast(1)
    val allStops = plan.resolvedStops()
    val totalCost = allStops.sumOf { it.costCny }
    val targetTotal = (plan.settings?.dailyBudgetCny ?: 0) * totalDays
    val bookedCount = allStops.count { it.booked }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .fillMaxHeight(0.78f)
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Label("行程预算与花费账本", 20, Ink, true)
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Mint.copy(.55f))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Label("已记录总花费", 12, Pine, true)
                    Label("¥$totalCost", 28, Pine, true)
                    val sub =
                        if (targetTotal > 0) "总预算目标 ¥$targetTotal · 已约 $bookedCount/${allStops.size} 站"
                        else "点击任意站点即可记一笔门票或餐饮花费 · 已约 $bookedCount 站"
                    Label(sub, 12, Ink)
                }
            }

            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                repeat(totalDays) { dIdx ->
                    val dayStops = plan.stopsForDay(dIdx)
                    val daySum = dayStops.sumOf { it.costCny }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Wash.copy(.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Label(plan.dayDateLabel(dIdx), 15, Ink, true, Modifier.weight(1f))
                                Label("小计 ¥$daySum", 13, if (daySum > 0) Pine else Gray, true)
                            }
                            if (dayStops.isEmpty()) {
                                Label("当天暂无地点", 12, Gray)
                            } else {
                                dayStops.forEachIndexed { stopIndex, st ->
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color.White)
                                            .clickable {
                                                onDismiss()
                                                onEditStopCost(dIdx, stopIndex)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Label(st.name, 13, Ink, true, Modifier.weight(1f), 1)
                                        if (st.booked) {
                                            Tag("已约", Mint, Pine)
                                            Spacer(Modifier.width(6.dp))
                                        }
                                        Label(
                                            if (st.costCny > 0) "¥${st.costCny}" else "+ 记一笔",
                                            13,
                                            if (st.costCny > 0) Pine else Gray,
                                            st.costCny > 0,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

// ============================================================
// D3: 一屏双点「日历区间选择器」（起止日期直选，1–10天）
// ============================================================

private fun normalizeMidnight(ms: Long): Long =
    Calendar.getInstance()
        .apply {
            timeInMillis = ms
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        .timeInMillis

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateRangeCalendarSheet(
    initialStartMs: Long,
    initialDays: Int,
    onDismiss: () -> Unit,
    onOpenAdvancedSchedule: (() -> Unit)? = null,
    onConfirm: (startMs: Long, days: Int) -> Unit,
) {
    val todayMid = remember { normalizeMidnight(System.currentTimeMillis()) }
    var startMs by remember { mutableLongStateOf(normalizeMidnight(initialStartMs).coerceAtLeast(todayMid)) }
    var endMs by remember {
        mutableLongStateOf(
            normalizeMidnight(initialStartMs + (initialDays - 1).coerceAtLeast(0) * 86_400_000L)
                .coerceAtLeast(todayMid)
        )
    }
    var pickingEnd by remember { mutableStateOf(false) }

    val initCal = remember { Calendar.getInstance().apply { timeInMillis = startMs } }
    var viewYear by remember { mutableIntStateOf(initCal.get(Calendar.YEAR)) }
    var viewMonth by remember { mutableIntStateOf(initCal.get(Calendar.MONTH)) } // 0-based

    val selectedDays =
        (((endMs - startMs) / 86_400_000L).toInt() + 1).coerceIn(1, 10)
    val startStr = tripDate(startMs, "M.dd E")
    val endStr = tripDate(endMs, "M.dd E")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label("选择出行日期", 20, Ink, true)
                    Label(
                        if (pickingEnd) "请点击返程日期（最多 10 天）"
                        else "$startStr → $endStr · 共 ${selectedDays}天${(selectedDays - 1).coerceAtLeast(0)}晚",
                        13,
                        Pine,
                        true,
                    )
                }
                if (onOpenAdvancedSchedule != null) {
                    TextButton(
                        onClick = {
                            onConfirm(startMs, selectedDays)
                            onDismiss()
                            onOpenAdvancedSchedule()
                        }
                    ) { Text("航班/酒店锚点 ›", color = Gray, fontSize = 12.sp) }
                }
            }

            // Month navigation header
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Wash)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = {
                        if (viewMonth == 0) {
                            viewYear--
                            viewMonth = 11
                        } else viewMonth--
                    }
                ) { Icon(Icons.Rounded.ChevronLeft, "上个月", tint = Ink) }
                Label("${viewYear}年 ${viewMonth + 1}月", 15, Ink, true)
                IconButton(
                    onClick = {
                        if (viewMonth == 11) {
                            viewYear++
                            viewMonth = 0
                        } else viewMonth++
                    }
                ) { Icon(Icons.Rounded.ChevronRight, "下个月", tint = Ink) }
            }

            // Weekday header
            Row(Modifier.fillMaxWidth()) {
                listOf("日", "一", "二", "三", "四", "五", "六").forEach { w ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Label(w, 12, Gray, true)
                    }
                }
            }

            // Calendar days grid
            val monthCells =
                remember(viewYear, viewMonth) {
                    val cal = Calendar.getInstance().apply {
                        set(viewYear, viewMonth, 1, 12, 0, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    val firstDow = cal.get(Calendar.DAY_OF_WEEK) - 1 // 0=Sun..6=Sat
                    val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                    val cells = mutableListOf<Pair<Int, Long>?>()
                    repeat(firstDow) { cells.add(null) }
                    for (d in 1..daysInMonth) {
                        val c = Calendar.getInstance().apply {
                            set(viewYear, viewMonth, d, 12, 0, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        cells.add(d to c.timeInMillis)
                    }
                    while (cells.size % 7 != 0) cells.add(null)
                    cells
                }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                monthCells.chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        week.forEach { cell ->
                            Box(
                                Modifier.weight(1f).height(44.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (cell != null) {
                                    val (dayNum, cellMs) = cell
                                    val isPast = cellMs < todayMid
                                    val isStart = cellMs == startMs
                                    val isEnd = cellMs == endMs
                                    val inRange = cellMs in startMs..endMs
                                    val isEndpoint = isStart || isEnd

                                    Box(
                                        Modifier.fillMaxWidth()
                                            .height(38.dp)
                                            .clip(
                                                when {
                                                    isStart && isEnd -> CircleShape
                                                    isStart -> RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
                                                    isEnd -> RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp)
                                                    else -> RoundedCornerShape(0.dp)
                                                }
                                            )
                                            .background(if (inRange && !isEndpoint) Mint else Color.Transparent),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            Modifier.size(38.dp)
                                                .clip(CircleShape)
                                                .background(if (isEndpoint) Pine else Color.Transparent)
                                                .clickable(enabled = !isPast) {
                                                    if (!pickingEnd) {
                                                        startMs = cellMs
                                                        endMs = cellMs
                                                        pickingEnd = true
                                                    } else {
                                                        if (cellMs < startMs) {
                                                            startMs = cellMs
                                                            endMs = cellMs
                                                        } else {
                                                            val maxEnd = startMs + 9 * 86_400_000L
                                                            endMs = cellMs.coerceAtMost(maxEnd)
                                                            pickingEnd = false
                                                        }
                                                    }
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Label(
                                                    "$dayNum",
                                                    14,
                                                    when {
                                                        isEndpoint -> Color.White
                                                        isPast -> Gray.copy(.35f)
                                                        else -> Ink
                                                    },
                                                    isEndpoint || inRange,
                                                )
                                                if (isStart || isEnd) {
                                                    Label(
                                                        if (isStart && isEnd) "当天" else if (isStart) "去" else "回",
                                                        9,
                                                        Lime,
                                                        true,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Quick duration pills (2天 / 3天 / 4天 / 5天) synced with startMs
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(1, 2, 3, 4, 5).forEach { d ->
                    val active = selectedDays == d && !pickingEnd
                    Box(
                        Modifier.weight(1f)
                            .clip(CircleShape)
                            .background(if (active) Mint else Wash)
                            .clickable {
                                endMs = startMs + (d - 1) * 86_400_000L
                                pickingEnd = false
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Label("${d}天", 12, if (active) Pine else Ink, active)
                    }
                }
            }

            Action("确认日期（${selectedDays}天${(selectedDays - 1).coerceAtLeast(0)}晚）", Modifier.fillMaxWidth(), Pine) {
                onConfirm(startMs, selectedDays)
                onDismiss()
            }
        }
    }
}
