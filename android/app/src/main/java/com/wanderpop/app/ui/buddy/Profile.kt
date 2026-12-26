package com.wanderpop.app.ui.buddy

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.wanderpop.app.R

@Composable
fun Profile(s: Studio) {
    val d = s.data
    val memos = d.memos
    var filter by remember { mutableIntStateOf(0) }
    Column {
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp, end = 16.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            Tool(Icons.Rounded.Settings, "设置") { s.open("设置") }
        }
        Row(
            Modifier.padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MyAvatar(82, d.avatarUrl)
            Column {
                val cityLabel =
                    s.detectedCity.ifBlank {
                        s.cloudUsers.firstOrNull { it.id == s.authUserId }?.homeCity?.ifBlank { "西安" }
                            ?: "西安"
                    }
                Label(d.user, 22, bold = true, lines = 1)
                Label("${cityLabel}附近  ·  " + d.bio, 13, Gray, lines = 2)
            }
        }
        val counts = listOf(d.plans.size, d.notes.size, memos.size, d.saved.size)
        Row(Modifier.padding(16.dp)) {
            listOf("计划", "笔记照片", "碎碎念", "收藏").forEachIndexed { i, title ->
                Column(
                    Modifier.weight(1f).clickable { s.asset = i },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Label(counts[i].toString(), 20, bold = true)
                    Label(title, 12, Gray)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            listOf("我的计划", "笔记与照片", "碎碎念", "收藏").forEachIndexed { i, t ->
                Column(
                    Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            s.asset = i
                        }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Label(t, 14, if (i == s.asset) Ink else Gray, true)
                    Spacer(
                        Modifier.size(28.dp, 4.dp)
                            .background(if (s.asset == i) Lime else Color.Transparent, CircleShape)
                    )
                }
            }
        }
        when (s.asset) {
            0 ->
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    itemsIndexed(d.plans) { i, plan ->
                        val stops = plan.resolvedStops()
                        val coverRes =
                            if (plan.title == "西安 · 追着晚霞逛长安") R.drawable.xian_sunset
                            else drawableForKey(plan.coverKey.ifBlank { stops.firstOrNull()?.coverKey ?: "art_xian" })
                        Box(
                            Modifier.fillMaxWidth().height(175.dp).clip(Round).clickable {
                                s.plan = i
                                s.open("行程详情")
                            }
                        ) {
                            Photo(
                                coverRes,
                                Modifier.fillMaxSize(),
                            )
                            Column(
                                Modifier.fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, Ink.copy(.82f))
                                        )
                                    )
                                    .padding(18.dp)
                            ) {
                                Tag(plan.status, if (plan.status == "已完成") Fog else Lime, Ink)
                                Spacer(Modifier.weight(1f))
                                Label(plan.title, 21, Color.White, true, lines = 1)
                                Label("${plan.dates}   ·   ${stops.size} 个地点", 13, Color.White)
                            }
                        }
                    }
                }
            1 -> {
                Box(Modifier.padding(start = 14.dp)) {
                    Choices(listOf("全部", "已公开到探索", "仅自己可见"), filter) { filter = it }
                }
                Wall(s, d.notes.filter { filter == 0 || it.public == (filter == 1) }, mine = true)
            }
            2 ->
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(memos) { i, m -> MemoCard(s, i, m) }
                }
            else -> Wall(s, s.allKnownEntries().filter { it.id in d.saved || it.place in d.saved })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MemoCard(s: Studio, i: Int, m: Memo) {
    var menu by remember(m) { mutableStateOf(false) }
    Panel(Modifier.combinedClickable(onClick = {}, onLongClick = { menu = true })) {
        Label("●  " + m.time, 13, Leaf, true)
        if (!m.typed) Playback(m.audio, m.text)
        Label(m.text, 16)
        val keyword =
            listOf("日落", "咖啡", "下雨", "海边", "拍照", "散步", "周末").firstOrNull { it in m.text } ?: "日常"
        val mood =
            when {
                "开心" in m.text -> "愉快"
                "累" in m.text -> "疲惫"
                "想" in m.text -> "期待"
                else -> "记录"
            }
        Tag(
            if (m.synced) "$mood · $keyword    已同步给${s.data.pet}" else "仅自己可见",
            if (m.synced) Mint else Fog,
        )
        DropdownMenu(menu, { menu = false }) {
            listOf("从宠物记忆剔除", "删除碎碎念").forEachIndexed { n, t ->
                DropdownMenuItem(
                    { Text(t) },
                    {
                        menu = false
                        if (n == 0) s.unSyncMemo(i) else s.deleteMemo(i)
                    },
                )
            }
        }
    }
}

@Composable
fun SwitchRow(title: String, value: Boolean, update: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(title, 15, modifier = Modifier.weight(1f))
        Switch(value, update)
    }
}

@Composable
fun Rhythm(
    s: Studio,
    keys: List<String> = listOf("慢逛                         打卡", "热闹                         清静"),
) {
    keys.forEach { name ->
        var value by remember { mutableFloatStateOf(s.data.prefs[name] ?: .35f) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Label(name.substringBefore(' '), bold = true)
            Label(
                if (name == "同城范围") "${1+(value*49).toInt()} km" else name.substringAfterLast(' '),
                color = Leaf,
                bold = true,
            )
        }
        Slider(
            value,
            { value = it },
            modifier = Modifier.fillMaxWidth(),
            colors =
                SliderDefaults.colors(
                    thumbColor = Leaf,
                    activeTrackColor = Leaf,
                    inactiveTrackColor = Fog,
                ),
            onValueChangeFinished = { s.updatePref(name, value) },
        )
    }
}

@Composable
private fun RiskBubbles(s: Studio) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        risks.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { risk ->
                    val checked = s.flag(risk)
                    Row(
                        Modifier.weight(1f)
                            .heightIn(min = 54.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (checked) Mint else Fog)
                            .toggleable(checked, role = Role.Checkbox) { s.toggle(risk, it) }
                            .padding(horizontal = 11.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.Add,
                            null,
                            Modifier.size(18.dp),
                            if (checked) Leaf else Gray,
                        )
                        Label(risk, 13, if (checked) Leaf else Ink, checked, Modifier.weight(1f))
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun Welcome(s: Studio) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val d = s.data
    var pet by rememberSaveable { mutableStateOf(d.pet) }
    var place by rememberSaveable { mutableStateOf("") }
    fun done() {
        val nextPet = pet.trim().ifBlank { "青团" }
        s.save(s.data.copy(ready = true))
        s.updateProfile(s.data.user, s.data.bio, nextPet)
        if (place.isNotBlank()) s.addMemory("喜欢的去处 · ${place.trim()}", "onboarding")
    }
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            repeat(4) {
                Spacer(
                    Modifier.padding(end = 5.dp)
                        .size(if (it == step) 25.dp else 7.dp, 7.dp)
                        .background(if (it == step) Ink else Color.LightGray, CircleShape)
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(::done) { Text("跳过") }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Label(listOf("你好，旅行搭子！", "你喜欢怎样旅行？", "哪些事最扫兴？", "分享一点日常")[step], 29, bold = true)
            Label(listOf("给新朋友取个名字吧", "让它跟上你的步调", "选出旅行时要避开的事", "一张生活照，或一个喜欢的去处")[step], 15, Gray)
            Mascot(Modifier.fillMaxWidth().height(if (step == 0) 300.dp else 145.dp)) {
                s.hint("很高兴认识你！")
            }
            when (step) {
                0 ->
                    TextField(
                        pet,
                        { pet = it.take(10) },
                        Modifier.fillMaxWidth(),
                        label = { Text("宠物名字") },
                        singleLine = true,
                        shape = Round,
                        colors =
                            TextFieldDefaults.colors(
                                focusedContainerColor = Fog,
                                unfocusedContainerColor = Fog,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                    )
                1 -> Panel { Rhythm(s) }
                2 -> RiskBubbles(s)
                else -> {
                    Field("喜欢的去处", place) { place = it }
                    ImageFeed(s)
                }
            }
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (step > 0) Action("上一步", bg = Fog) { step-- }
            Action(if (step == 3) "开始探索" else "继续  →", Modifier.weight(1f), Ink) {
                if (step == 3) done() else step++
            }
        }
    }
}
