package com.wanderpop.app.ui.buddy

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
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
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class WorkshopTurn(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val draftResp: AiNlDraftResp? = null,
)

private val workshopJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

private fun defaultWorkshopTurns(): List<WorkshopTurn> =
    listOf(
        WorkshopTurn(
            id = "welcome",
            isUser = false,
            text = "你好！我是你的 **AI 行程规划工作台**。你可以像聊天一样告诉我目的地、预算、同行人、到达时刻或任何临时想法，我会边思考边给你生成结构化草稿卡片，并**自动保存对话记录**，下次打开可继续修改。",
        )
    )

private val WorkshopQuickRefinements =
    listOf(
        "把每天节奏改轻松一点，多留喝茶发呆时间",
        "预算控制在每天 300 元以内",
        "加一个顺路的本地老字号美食街",
        "下午 2 点才落地，第一天别排太满",
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiPlanWorkshopSheet(
    initialPrompt: String,
    currentCity: String,
    onDismiss: () -> Unit,
    onApplyDraft: (AiNlDraftResp) -> Unit,
) {
    val context = LocalContext.current
    val workshopPrefs = remember { context.getSharedPreferences("buddy_workshop_cache_v1", 0) }
    val scope = rememberCoroutineScope()
    var input by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var liveSteps by remember { mutableStateOf<List<String>>(emptyList()) }
    var errorMsg by remember { mutableStateOf("") }
    var turns by remember {
        mutableStateOf(
            runCatching {
                val raw = workshopPrefs.getString("turns", "").orEmpty()
                if (raw.isBlank()) defaultWorkshopTurns()
                else workshopJson.decodeFromString<List<WorkshopTurn>>(raw).ifEmpty { defaultWorkshopTurns() }
            }.getOrDefault(defaultWorkshopTurns())
        )
    }
    var pendingAnswers by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var latestResp by remember {
        mutableStateOf(turns.lastOrNull { it.draftResp != null }?.draftResp)
    }

    fun persistTurns(next: List<WorkshopTurn>) {
        turns = next
        runCatching {
            workshopPrefs.edit().putString("turns", workshopJson.encodeToString(next.takeLast(30))).apply()
        }
    }

    fun sendTurn(userMsg: String, answers: Map<String, String> = emptyMap()) {
        val clean = userMsg.trim()
        if (busy || clean.isBlank()) return
        val history =
            turns
                .filter { it.id != "welcome" }
                .takeLast(6)
                .map { NlHistoryMsg(role = if (it.isUser) "user" else "assistant", content = it.text) }
        persistTurns(turns + WorkshopTurn(id = "u_${System.currentTimeMillis()}", isUser = true, text = clean))
        busy = true
        errorMsg = ""
        liveSteps = listOf("正在为你构思行程方案…")
        scope.launch {
            SupabaseStore.parseNlTripDraft(
                    prompt = clean,
                    cityHint = latestResp?.city?.ifBlank { currentCity } ?: currentCity,
                    answers = answers,
                    history = history,
                    onStep = { _, stepText ->
                        liveSteps = (liveSteps + stepText).distinct()
                    },
                )
                .onSuccess { resp ->
                    latestResp = resp
                    pendingAnswers =
                        resp.clarifications.associate { q ->
                            q.question to q.options.getOrNull(q.defaultIndex).orEmpty()
                        }
                    persistTurns(
                        turns +
                            WorkshopTurn(
                                id = "a_${System.currentTimeMillis()}",
                                isUser = false,
                                text = resp.summary.ifBlank { "已为你生成 **${resp.city} ${resp.days} 天**行程草案。" },
                                draftResp = resp,
                            )
                    )
                }
                .onFailure { err ->
                    errorMsg = err.message ?: "AI 规划失败，请重试"
                }
            liveSteps = emptyList()
            busy = false
        }
    }

    LaunchedEffect(initialPrompt) {
        if (initialPrompt.trim().length >= 3 && turns.size == 1) {
            sendTurn(initialPrompt)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Wash,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .fillMaxHeight(.92f)
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val listState = rememberLazyListState()
            LaunchedEffect(turns.size, busy, liveSteps.size) {
                val total = turns.size + if (busy && liveSteps.isNotEmpty()) 1 else 0
                if (total > 0) listState.animateScrollToItem(total - 1)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(20.dp), Leaf)
                Column(Modifier.weight(1f)) {
                    Label("AI 行程规划助手", 17, Pine, true, lines = 1)
                    Label("自动保存对话 · 支持连续修改", 11, Gray, lines = 1)
                }
                if (turns.size > 1 && !busy) {
                    TextButton(
                        onClick = {
                            latestResp = null
                            pendingAnswers = emptyMap()
                            persistTurns(defaultWorkshopTurns())
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("清空", color = Gray)
                    }
                }
                Tool(Icons.Rounded.Close, "关闭", Color.White, onDismiss)
            }

            LazyColumn(
                Modifier.weight(1f),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                items(turns, key = { it.id }) { turn ->
                    if (turn.isUser) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Surface(
                                shape = RoundedCornerShape(16.dp, 4.dp, 16.dp, 16.dp),
                                color = Pine,
                                modifier = Modifier.widthIn(max = 280.dp),
                            ) {
                                Label(
                                    turn.text,
                                    14,
                                    Color.White,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                        }
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = Round,
                            color = Color.White,
                            border = BorderStroke(1.dp, Fog),
                        ) {
                            Column(
                                Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                MarkdownText(turn.text, fontSizeSp = 14)
                                turn.draftResp?.let { resp ->
                                    if (resp.reasoningSteps.isNotEmpty()) {
                                        Column(
                                            Modifier.fillMaxWidth()
                                                .clip(RoundedCornerShape(11.dp))
                                                .background(Wash)
                                                .padding(9.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Label("规划思路", 11, Pine, true)
                                            resp.reasoningSteps.forEach { st ->
                                                Label("✓ $st", 11, Gray)
                                            }
                                        }
                                    }
                                    Row(
                                        Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Tag("${resp.city} · ${resp.days}天", Mint, Pine)
                                        Tag(paceNames.getOrElse(resp.pace) { "适中" }, Wash, Ink)
                                        if (resp.dailyBudgetCny > 0) Tag("预算¥${resp.dailyBudgetCny}/天", Wash, Pine)
                                        if (resp.arrivalTime.isNotBlank()) Tag("首日${resp.arrivalTime}到", Wash, Pine)
                                        resp.hotelAnchor?.let { Tag("住${it.name.take(8)}", Mint, Pine) }
                                    }
                                    if (resp.stops.isNotEmpty()) {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Label("已核验位置的推荐地点（共 ${resp.stops.size} 站）", 12, Pine, true)
                                            resp.stops.forEachIndexed { sIdx, st ->
                                                val outdoorLandmark =
                                                    listOf("塔", "公园", "城墙", "街", "广场", "湖", "山", "景区")
                                                        .any { st.name.contains(it) } &&
                                                        !st.name.contains("博物") &&
                                                        !st.name.contains("十二时辰")
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Icon(Icons.Rounded.Place, null, Modifier.size(14.dp), Leaf)
                                                    Label("${sIdx + 1}. ${st.name}", 13, Ink, true, Modifier.weight(1f), 1)
                                                    Tag(
                                                        if (st.isMeal) "美食"
                                                        else if (st.isIndoor && !outdoorLandmark) "室内"
                                                        else "景点",
                                                        Wash,
                                                        Pine,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (resp.clarifications.isNotEmpty() && resp == latestResp) {
                                        Column(
                                            Modifier.fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Mint.copy(.5f))
                                                .padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Label("快速追问确认", 12, Pine, true)
                                            resp.clarifications.forEach { q ->
                                                val chosen =
                                                    pendingAnswers[q.question]
                                                        ?: q.options.getOrNull(q.defaultIndex).orEmpty()
                                                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                                    Label(q.question, 12, Ink, true)
                                                    Row(
                                                        Modifier.horizontalScroll(rememberScrollState()),
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    ) {
                                                        q.options.forEach { opt ->
                                                            val active = opt == chosen
                                                            Box(
                                                                Modifier.clip(CircleShape)
                                                                    .background(if (active) Pine else Color.White)
                                                                    .clickable {
                                                                        pendingAnswers = pendingAnswers + (q.question to opt)
                                                                    }
                                                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                                            ) {
                                                                Label(opt, 11, if (active) Color.White else Ink, active)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            Action("按确认项更新草案", Modifier.fillMaxWidth(), Pine) {
                                                val summaryMsg =
                                                    pendingAnswers.entries.joinToString("；") { "${it.key}${it.value}" }
                                                sendTurn(summaryMsg.ifBlank { "按默认偏好优化" }, pendingAnswers)
                                            }
                                        }
                                    }
                                    Action("同步此方案到行程草稿", Modifier.fillMaxWidth(), Ink) {
                                        onApplyDraft(resp)
                                        onDismiss()
                                    }
                                }
                            }
                        }
                    }
                }
                if (busy && liveSteps.isNotEmpty()) {
                    item(key = "live_steps") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = Round,
                            color = Color.White,
                            border = BorderStroke(1.dp, Leaf.copy(.3f)),
                        ) {
                            Column(
                                Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    CircularProgressIndicator(Modifier.size(16.dp), color = Pine, strokeWidth = 2.dp)
                                    Label("服务端实时流式推演中…", 13, Pine, true)
                                }
                                liveSteps.forEachIndexed { idx, txt ->
                                    val isLast = idx == liveSteps.lastIndex
                                    Label(
                                        (if (isLast) "⟳ " else "✓ ") + txt,
                                        12,
                                        if (isLast) Ink else Leaf,
                                    )
                                }
                            }
                        }
                    }
                }
                if (errorMsg.isNotBlank()) {
                    item(key = "err") { Label(errorMsg, 12, Red) }
                }
            }

            // Multi-turn quick refinement pills
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                WorkshopQuickRefinements.forEach { hintText ->
                    Box(
                        Modifier.clip(CircleShape)
                            .background(Color.White)
                            .clickable(enabled = !busy) { sendTurn(hintText) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Label(hintText, 11, Pine)
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(240) },
                    modifier = Modifier.weight(1f),
                    enabled = !busy,
                    maxLines = 2,
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("继续说你的要求，如：换个靠地铁的酒店 / 预算500") },
                    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                )
                IconButton(
                    enabled = !busy && input.trim().length >= 2,
                    onClick = {
                        val toSend = input.trim()
                        input = ""
                        sendTurn(toSend)
                    },
                    modifier = Modifier.size(46.dp).background(Pine, CircleShape),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, "发送", tint = Color.White)
                }
            }
        }
    }
}
