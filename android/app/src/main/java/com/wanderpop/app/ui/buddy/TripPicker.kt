package com.wanderpop.app.ui.buddy

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.wanderpop.app.R
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

private val UrlRegex = Regex("""https?://[^\s"'<>，。！？、）)]+""", RegexOption.IGNORE_CASE)
private val HotGroupTabs =
    listOf(
        "必去地标" to "热门景点",
        "顺路美食" to "美食街",
        "室内避雨" to "博物馆 咖啡馆",
        "夜景拍照" to "夜景 观景台",
    )

internal suspend fun readGuide(context: android.content.Context, files: List<String>): String {
    val engine = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    return try {
        val lines = mutableListOf<String>()
        for (path in files) {
            val text =
                runCatching {
                        val image =
                            withContext(Dispatchers.IO) {
                                InputImage.fromFilePath(context, Uri.fromFile(File(path)))
                            }
                        suspendCancellableCoroutine<String> { job ->
                            engine
                                .process(image)
                                .addOnSuccessListener { if (job.isActive) job.resume(it.text) }
                                .addOnFailureListener {
                                    android.util.Log.e("GuideOCR", "OCR failed for $path", it)
                                    if (job.isActive) job.resume("")
                                }
                        }
                    }
                    .onFailure { android.util.Log.e("GuideOCR", "Image load failed for $path", it) }
                    .getOrDefault("")
            if (text.isNotBlank()) lines.add(text)
        }
        lines.joinToString("\n").trim()
    } finally {
        runCatching { engine.close() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripPicker(
    s: Studio,
    source: String,
    draft: TripDraft,
    entries: List<Entry>,
    saved: List<Entry>,
    dismiss: () -> Unit,
    apply: (TripDraft) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var city by rememberSaveable { mutableStateOf(draft.city) }
    var pool by remember { mutableStateOf(draft) }
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<PlanStop>()) }
    var hotGroupIdx by rememberSaveable { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf("") }
    var crawlNote by remember { mutableStateOf("") }
    var aiWarnings by remember { mutableStateOf<List<String>>(emptyList()) }
    var guide by rememberSaveable { mutableStateOf("") }
    var images by rememberSaveable { mutableStateOf(listOf<String>()) }
    var showAddToExisting by remember { mutableStateOf(false) }
    val busy = progress.isNotEmpty()
    val hasUrlInGuide = UrlRegex.containsMatchIn(guide)
    val pick =
        Picker(s, 5) { files ->
            images = files
            results = emptyList()
            error = ""
            crawlNote = ""
            aiWarnings = emptyList()
            progress = "正在本地识别截图文字…"
            scope.launch {
                val parsed = runCatching { readGuide(context, files) }.getOrNull()
                ensureActive()
                if (parsed.isNullOrBlank()) error = "未识别到清晰文字，请重选图片或粘贴链接/文字" else guide = parsed
                progress = ""
            }
        }
    val cities =
        (listOf(draft.city, "西安", "成都", "大理", "厦门", "杭州", "重庆", "北京", "上海", "南京", "苏州", "青岛", "长沙") +
                draft.stops.map { it.city } +
                saved.map { it.city } +
                entries.map { it.city })
            .map { it.cityName() }
            .filter { it.isNotBlank() }
            .distinct()
    val q = query.trim()

    // Grouped Hot POI loader (P2-1 AiHotPoiPickSheet)
    LaunchedEffect(source, city, hotGroupIdx) {
        if (source != "热门") return@LaunchedEffect
        results = emptyList()
        error = ""
        progress = "正在加载「${tagLabel(HotGroupTabs[hotGroupIdx].first)}」…"
        val kw = HotGroupTabs[hotGroupIdx].second
        val response = SupabaseStore.searchPois(kw, city)
        ensureActive()
        val fetched =
            response
                .getOrNull()
                .orEmpty()
                .filter { it.city.cityName() == city }
                .map {
                    val base = it.asTripStop(city)
                    when (hotGroupIdx) {
                        1 -> base.copy(isMeal = true)
                        2 -> base.copy(isIndoor = true)
                        else -> base
                    }
                }
        val localMatch =
            entries
                .filter { it.city.cityName() == city && it.place.isNotBlank() }
                .map { it.asTripStop() }
                .filter { st ->
                    when (hotGroupIdx) {
                        1 -> st.isMeal
                        2 -> st.isIndoor
                        else -> true
                    }
                }
        results = (fetched + localMatch).distinctBy { it.name }
        if (response.isFailure && results.isEmpty()) error = "加载热门分类失败，请检查网络"
        progress = ""
    }

    LaunchedEffect(q, city, source) {
        if (source != "搜索") return@LaunchedEffect
        results = emptyList()
        error = ""
        progress = ""
        if (q.length < 2) return@LaunchedEffect
        delay(300)
        progress = "正在搜索…"
        val response = SupabaseStore.searchPois(q, city)
        ensureActive()
        results = response.getOrNull().orEmpty().map { it.asTripStop(city) }
        if (response.isFailure) error = "在线搜索失败，可从已有地点中选择"
        progress = ""
    }

    val options =
        when (source) {
                "收藏" -> saved.map { it.asTripStop() }
                "攻略", "热门" -> results
                else ->
                    entries
                        .filter {
                            it.city.cityName() == city &&
                                it.place.isNotBlank() &&
                                (it.place + it.address).contains(q)
                        }
                        .sortedByDescending { it.likes }
                        .map { it.asTripStop() } + results
            }
            .filter { it.name.isNotBlank() && it.lat != 0.0 && it.lng != 0.0 }
            .distinctBy { it.city.cityName() to it.name }
    val local = options.filter { it.city.cityName() == city }
    val other = options.filter { it.city.cityName() != city }
    val available =
        (if (source == "收藏" || source == "攻略") options.map { it.city.cityName() } else cities)
            .distinct()

    ModalBottomSheet(
        onDismissRequest = dismiss,
        containerColor = Color.White,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .fillMaxHeight(.9f)
                .imePadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(
                    when (source) {
                        "城市" -> "选择目的地"
                        "收藏" -> "收藏地点"
                        "攻略" -> "导入链接 / 截图攻略"
                        "热门" -> "$city · 热门分类选点"
                        else -> "$city · 添加地点"
                    },
                    20,
                    bold = true,
                    modifier = Modifier.weight(1f),
                )
                Tool(Icons.Rounded.Close, "关闭", Fog, dismiss)
            }
            if (source == "热门") {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    HotGroupTabs.forEachIndexed { idx, (rawLabel, _) ->
                        val label = tagLabel(rawLabel)
                        val active = idx == hotGroupIdx
                        Box(
                            Modifier.clip(CircleShape)
                                .background(if (active) Pine else Wash)
                                .clickable { hotGroupIdx = idx }
                                .padding(horizontal = 13.dp, vertical = 7.dp)
                        ) {
                            Label(label, 13, if (active) Color.White else Ink, active)
                        }
                    }
                }
            }
            if (source == "城市" || source == "搜索") {
                TextField(
                    query,
                    { query = it.take(60) },
                    Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(if (source == "城市") "搜索或输入城市名" else "搜索$city 的地点") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    shape = Round,
                    colors =
                        TextFieldDefaults.colors(
                            focusedContainerColor = Wash,
                            unfocusedContainerColor = Wash,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                )
            }
            if (source == "城市") {
                val typed = q.cityName()
                val choices = cities.filter { it.contains(typed) }
                if (pool.stops.isNotEmpty()) Label("切换城市会保留已选地点；如需跨城连游，可在创建页开启连游开关。", 13, Gray)
                LazyColumn(Modifier.weight(1f)) {
                    if (typed.length in 2..20 && typed !in cities)
                        item {
                            Option("使用「$typed」", Icons.Rounded.Place) {
                                apply(pool.copy(city = typed))
                                dismiss()
                            }
                        }
                    items(choices) { name ->
                        val n = pool.stops.count { it.city.cityName() == name }
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    apply(pool.copy(city = name))
                                    dismiss()
                                }
                                .padding(vertical = 15.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Label(name, 16, bold = name == city, modifier = Modifier.weight(1f))
                            if (n > 0) Label("已选 $n 站", 13, Gray)
                            if (name == city) Icon(Icons.Rounded.Check, null, tint = Leaf)
                        }
                        HorizontalDivider(color = Fog)
                    }
                }
            } else {
                if (source == "攻略") {
                    OutlinedTextField(
                        guide,
                        {
                            guide = it
                            results = emptyList()
                            error = ""
                            crawlNote = ""
                            aiWarnings = emptyList()
                        },
                        Modifier.fillMaxWidth(),
                        enabled = !busy,
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(16.dp),
                        placeholder = { Text("粘贴小红书/抖音/网页链接、攻略文本，或选择截图识别") },
                    )
                    if (hasUrlInGuide) {
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Mint)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.Link, null, Modifier.size(16.dp), Pine)
                            Label("已检测到链接 · 点「提取地点」将自动抓取网页正文并抽取地点", 12, Pine, true)
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Action(
                            if (images.isEmpty()) "选择截图 OCR" else "重选截图",
                            Modifier.weight(1f),
                            Wash,
                        ) {
                            if (!busy) pick()
                        }
                        Action("提取地点", Modifier.weight(1f), Lime) {
                            if (busy) return@Action
                            if (guide.isBlank() || guide.length > 3500) {
                                error = "请输入链接或 1 至 3500 字攻略"
                                return@Action
                            }
                            error = ""
                            crawlNote = ""
                            aiWarnings = emptyList()
                            progress = if (hasUrlInGuide) "正在抓取链接网页并提取地点…" else "正在提取攻略地点…"
                            scope.launch {
                                val response = SupabaseStore.parseTravelGuide(guide, city)
                                ensureActive()
                                progress = ""
                                val parsed = response.getOrNull()
                                if (parsed == null) {
                                    error = "提取失败，内容已保留，请稍后重试"
                                    return@launch
                                }
                                crawlNote = parsed.crawlNote
                                aiWarnings = parsed.aiWarnings
                                val raw =
                                    parsed.stops.ifEmpty { flattenPlannerDays(parsed.daysPlan) }
                                results =
                                    raw.filterNot { stop ->
                                        (0..30).any { i ->
                                            stop.address.isBlank() &&
                                                kotlin.math.abs(stop.lat - (34.219 + i * .005)) <
                                                    .000001 &&
                                                kotlin.math.abs(stop.lng - (108.964 + i * .005)) <
                                                    .000001
                                        }
                                    }
                                if (results.isEmpty()) error = "没有识别到可定位的地点，请补充城市和具体名称或上传截图"
                                else if (results.size < raw.size)
                                    error = "有 ${raw.size - results.size} 个地点缺少可靠坐标，请手动搜索补充"
                                if (
                                    results.none { it.city.cityName() == city } &&
                                        results.isNotEmpty()
                                )
                                    city = results.first().city.cityName()
                            }
                        }
                    }
                    if (crawlNote.isNotBlank()) {
                        Label("🌐 $crawlNote", 12, Leaf, true)
                    }
                    if (aiWarnings.isNotEmpty()) {
                        Column(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Peach)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Label("原攻略避坑提醒", 12, Red, true)
                            aiWarnings.forEach { w -> Label("• $w", 12, Ink) }
                        }
                    }
                    if (images.isNotEmpty())
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            images.forEach {
                                Photo(
                                    R.drawable.art_coast,
                                    Modifier.size(48.dp).clip(RoundedCornerShape(9.dp)),
                                    it,
                                )
                            }
                        }
                    if (results.isEmpty() && !busy)
                        Label("支持贴入小红书/抖音/网页链接，或选相册截图（本机离线 OCR 识字后再提取）。", 12, Gray)
                }
                if ((source == "收藏" || source == "攻略") && available.isNotEmpty()) {
                    Choices(
                        (listOf(draft.city) + available).distinct(),
                        (listOf(draft.city) + available).distinct().indexOf(city),
                    ) {
                        city = (listOf(draft.city) + available).distinct()[it]
                    }
                }
                if (busy) Label(progress, 13, Leaf)
                if (error.isNotEmpty()) Label(error, 13, Red)
                val current = pool.copy(city = city)
                val names = current.active.map { it.name }.toSet()
                if (local.isNotEmpty())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label(
                            if (source == "搜索" && q.isBlank()) "同城推荐"
                            else "$city · ${local.size} 个地点",
                            14,
                            bold = true,
                            modifier = Modifier.weight(1f),
                        )
                        if (source != "搜索") {
                            val all = local.all { it.name in names }
                            TextButton({
                                val next =
                                    if (all)
                                        current.active.filterNot { p ->
                                            local.any { p.name == it.name }
                                        }
                                    else current.active + local
                                pool = current.changeStops(next)
                            }) {
                                Text(if (all) "取消全选" else "全选本城")
                            }
                        }
                    }
                LazyColumn(Modifier.weight(1f)) {
                    if (local.isEmpty() && !busy && (source != "攻略" || results.isNotEmpty()))
                        item {
                            Label(
                                when {
                                    source == "收藏" -> "在$city 还没有收藏"
                                    source == "热门" -> "该分类暂无结果，试试其他分类或搜索"
                                    q.isBlank() -> "输入地点名称搜索"
                                    else -> "未找到同城地点，试试其他名称"
                                },
                                14,
                                Gray,
                                modifier = Modifier.padding(vertical = 15.dp),
                            )
                        }
                    items(local) { stop ->
                        val checked = stop.name in names
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    pool =
                                        current.changeStops(
                                            if (checked)
                                                current.active.filterNot { it.name == stop.name }
                                            else current.active + stop
                                        )
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Photo(
                                drawableForKey(stop.coverKey),
                                Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)),
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Label(stop.name, 15, bold = true, lines = 1, modifier = Modifier.weight(1f, false))
                                    // Clickable category pill in Guide mode so users can fix misclassified meal/indoor tags on the spot!
                                    val catText = if (stop.isMeal) "美食" else if (stop.isIndoor) "室内" else "景点"
                                    Box(
                                        Modifier.clip(CircleShape)
                                            .background(Wash)
                                            .clickable(enabled = source == "攻略") {
                                                val toggled =
                                                    when {
                                                        stop.isMeal -> stop.copy(isMeal = false, isIndoor = true)
                                                        stop.isIndoor -> stop.copy(isMeal = false, isIndoor = false)
                                                        else -> stop.copy(isMeal = true, isIndoor = false)
                                                    }
                                                results = results.map { if (it.name == stop.name) toggled else it }
                                                if (checked) {
                                                    pool =
                                                        current.changeStops(
                                                            current.active.map { if (it.name == stop.name) toggled else it }
                                                        )
                                                }
                                            }
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Label(if (source == "攻略") "$catText ↻" else catText, 11, Pine, true)
                                    }
                                }
                                if (stop.sourceExcerpt.isNotBlank()) {
                                    Label("原文：「${stop.sourceExcerpt}」", 11, Leaf, lines = 1)
                                }
                                Label(stop.address.ifBlank { stop.city }, 12, Gray, lines = 1)
                            }
                            Icon(
                                if (checked) Icons.Rounded.CheckCircle
                                else Icons.Rounded.AddCircleOutline,
                                if (checked) "移除" else "添加",
                                tint = if (checked) Leaf else Gray,
                            )
                        }
                        HorizontalDivider(color = Fog)
                    }
                    if (source == "搜索" && other.isNotEmpty())
                        item {
                            Label("其他城市的结果", 13, Gray, modifier = Modifier.padding(top = 14.dp))
                            other
                                .groupBy { it.city }
                                .forEach { (name, stops) ->
                                    Option("切到$name · ${stops.first().name}", Icons.Rounded.Place) {
                                        city = name
                                    }
                                }
                        }
                }
                if (source == "攻略" && results.isNotEmpty() && s.data.plans.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Action("加到已有行程", Modifier.weight(1f), Wash) {
                            showAddToExisting = true
                        }
                        Action(
                            if (city == draft.city) "加入草稿 (${names.size})" else "改去$city (${names.size})",
                            Modifier.weight(1.2f),
                        ) {
                            apply(current)
                            dismiss()
                        }
                    }
                } else {
                    Action(
                        if (city == draft.city) "完成 · 已选 ${names.size} 站"
                        else "改去$city · 已选 ${names.size} 站",
                        Modifier.fillMaxWidth(),
                    ) {
                        apply(current)
                        dismiss()
                    }
                }
            }
        }
    }

    // P0-3: Add extracted guide POIs directly into an existing plan's Unplanned Pool (圆周旅迹 LinkJourneyFragment)
    if (showAddToExisting) {
        val toImport =
            (pool.active.filter { st -> results.any { it.name == st.name } }).ifEmpty { results }
        AlertDialog(
            onDismissRequest = { showAddToExisting = false },
            title = { Text("将 ${toImport.size} 个地点加入已有行程") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Label("地点将自动放入目标行程的「待计划池」，可在行程全程页一键排入任意一天。", 12, Gray)
                    s.data.plans.forEach { targetPlan ->
                        Option("${targetPlan.title}（${targetPlan.days}天）", Icons.Rounded.Map) {
                            val existingNames = targetPlan.allStopsIncludingPool().map { it.name }.toSet()
                            val fresh =
                                toImport
                                    .filterNot { it.name in existingNames }
                                    .map { it.copy(dayIndex = -1, startTime = "", endTime = "") }
                            if (fresh.isEmpty()) {
                                s.hint("这些地点已经在「${targetPlan.title}」中")
                            } else {
                                val updated =
                                    targetPlan.copy(
                                        stopDetails = targetPlan.allStopsIncludingPool() + fresh,
                                    )
                                s.savePlanToCloud(updated)
                                s.hint("已将 ${fresh.size} 个地点加入「${targetPlan.title}」待计划池")
                            }
                            showAddToExisting = false
                            dismiss()
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton({ showAddToExisting = false }) { Text("取消") } },
        )
    }
}
