package com.wanderpop.app.ui.buddy

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.wanderpop.app.BuildConfig
import com.wanderpop.app.R

private data class Destination(val route: String, val title: String, val icon: ImageVector)

private val sections =
    listOf(
        "旅行与日常" to
            listOf(
                Destination("品味与雷区偏好", "旅行偏好", Icons.Rounded.Tune),
                Destination("相册切片投喂", "生活相册", Icons.Rounded.PhotoLibrary),
                Destination("兴趣截图投喂", "兴趣截图", Icons.Rounded.CropFree),
                Destination("记忆成长时间轴", "记忆手册", Icons.Rounded.History),
            ),
        "隐私" to
            listOf(
                Destination("公私双沙盒预览", "谁能看到我的内容", Icons.Rounded.Visibility),
                Destination("串门与试聊权限", "串门与试聊", Icons.Rounded.DoorFront),
            ),
        "通用" to
            listOf(
                Destination("默认出行设置", "交通与提醒", Icons.Rounded.DirectionsBus),
                Destination("账号与系统说明", "个人资料与应用", Icons.Rounded.AccountCircle),
            ),
    )

fun settingTitle(route: String) =
    sections.flatMap { it.second }.find { it.route == route }?.title ?: route

private val Line = Color(0xffd4e9f7)
private val Forest = Color(0xff1893f6)

@Composable
private fun Section(title: String) {
    Label(title, 14, Gray, true, Modifier.padding(top = 18.dp, bottom = 5.dp))
}

@Composable
private fun PreferenceRow(
    title: String,
    description: String = "",
    icon: ImageVector? = null,
    action: () -> Unit,
    trailing: @Composable () -> Unit = { Icon(Icons.Rounded.ChevronRight, null, tint = Gray) },
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = action)
            .heightIn(min = 58.dp)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), Forest)
        Column(Modifier.weight(1f)) {
            Label(title, 16, bold = true)
            if (description.isNotBlank())
                Label(description, 13, Gray, modifier = Modifier.padding(top = 3.dp))
        }
        trailing()
    }
    HorizontalDivider(color = Line)
}

@Composable
private fun Toggle(
    s: Studio,
    key: String,
    title: String,
    info: String = "",
    default: Boolean = key == "防套话隐私保护",
) {
    val value = s.flag(key, default)
    PreferenceRow(title, info, action = { s.toggle(key, !value) }) {
        Switch(
            value,
            null,
            colors =
                SwitchDefaults.colors(
                    checkedTrackColor = Forest,
                    uncheckedTrackColor = Line,
                    uncheckedBorderColor = Line,
                    uncheckedThumbColor = Color.White,
                ),
        )
    }
}

@Composable
fun Settings(s: Studio) {
    Column(Modifier.fillMaxSize().background(Color.White)) {
        Bar("设置", s::back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)) {
            sections.forEach { (group, items) ->
                Section(group)
                items.forEach { item ->
                    PreferenceRow(item.title, icon = item.icon, action = { s.open(item.route) }) {
                        val count =
                            when (item.route) {
                                "相册切片投喂" -> s.data.images.size
                                "兴趣截图投喂" -> s.data.screenshots.size
                                "记忆成长时间轴" -> s.data.memories.size + s.data.memos.count { it.synced }
                                else -> null
                            }
                        if (count != null) Label(count.toString(), 14, Gray)
                        Icon(Icons.Rounded.ChevronRight, null, tint = Color.LightGray)
                    }
                }
            }
            Spacer(Modifier.height(34.dp))
        }
    }
}

@Composable
fun Preferences(s: Studio, page: String) {
    Column(Modifier.fillMaxSize().background(Color.White)) {
        Bar(settingTitle(page), s::back)
        when (page) {
            "相册切片投喂",
            "兴趣截图投喂" -> Gallery(s, page == "兴趣截图投喂")
            "记忆成长时间轴" -> Memories(s)
            "公私双沙盒预览" -> VisibilityPreview(s)
            else ->
                Column(
                    Modifier.fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp)
                        .padding(bottom = 32.dp)
                ) {
                    when (page) {
                        "品味与雷区偏好" -> {
                            Section("旅行节奏")
                            Rhythm(s)
                            Rhythm(s, listOf("低预算                     高预算"))
                            Section("旅行时想避开")
                            risks.forEach { risk ->
                                val checked = s.flag(risk)
                                PreferenceRow(risk, action = { s.toggle(risk, !checked) }) {
                                    Icon(
                                        if (checked) Icons.Rounded.CheckCircle
                                        else Icons.Rounded.RadioButtonUnchecked,
                                        null,
                                        tint = if (checked) Forest else Color.LightGray,
                                    )
                                }
                            }
                        }
                        "串门与试聊权限" -> {
                            Section("附近的人")
                            Rhythm(s, listOf("同城范围"))
                            Section("我的分身社交性格")
                            listOf("热情破冰官", "挑剔美食家", "佛系慢游党").forEachIndexed { i, title ->
                                PreferenceRow(title, action = { s.updatePref("社交性格", i.toFloat()) }) {
                                    RadioButton((s.data.prefs["社交性格"] ?: 0f).toInt() == i, { s.updatePref("社交性格", i.toFloat()) })
                                }
                            }
                            Section("把关严格度")
                            listOf("随和", "均衡", "严格").forEachIndexed { i, title ->
                                PreferenceRow(title, action = { s.updatePref("把关严格度", i.toFloat()) }) {
                                    RadioButton((s.data.prefs["把关严格度"] ?: 1f).toInt() == i, { s.updatePref("把关严格度", i.toFloat()) })
                                }
                            }
                            Section("互动方式")
                            Toggle(s, "允许他人试聊我的宠物", "允许试聊", "其他人可以先和${s.data.pet}聊聊，使用旅行偏好与待出发行程做匹配")
                            Toggle(s, "携带公开笔记串门", "分享公开笔记", "串门时，把已公开的笔记作为话题")
                            Toggle(s, "防套话隐私保护", "保护私人信息", "遇到住址、联系方式等问题时拒绝回答")
                            PreferenceRow(
                                "查看我的对外名片",
                                icon = Icons.Rounded.Visibility,
                                action = { s.open("公私双沙盒预览") },
                            )
                        }
                        "默认出行设置" -> TravelOptions(s)
                        "账号与系统说明" -> Account(s)
                    }
                }
        }
    }
}

@Composable
private fun TravelOptions(s: Studio) {
    val mode = s.data.prefs["交通"]?.toInt() ?: 0
    val modes = listOf("步行", "公共交通", "驾车")
    Box(Modifier.fillMaxWidth().padding(top = 12.dp).aspectRatio(2.35f).clip(Round)) {
        Photo(
            listOf(R.drawable.art_cafe, R.drawable.art_coast, R.drawable.art_dali)[mode],
            Modifier.fillMaxSize(),
        )
    }
    Section("默认交通方式")
    modes.forEachIndexed { i, title ->
        PreferenceRow(
            title,
            icon =
                listOf(
                    Icons.AutoMirrored.Rounded.DirectionsWalk,
                    Icons.Rounded.DirectionsBus,
                    Icons.Rounded.DirectionsCar,
                )[i],
            action = { s.updatePref("交通", i.toFloat()) },
        ) {
            RadioButton(
                mode == i,
                null,
                colors =
                    RadioButtonDefaults.colors(
                        selectedColor = Forest,
                        unselectedColor = Color.LightGray,
                    ),
            )
        }
    }
    Section("行程提醒")
    Toggle(s, "实时天气预警", "天气变化", "遇到降雨或极端天气时提醒")
    Toggle(s, "闭店提醒", "营业时间", "预计抵达时已关门或即将打烊")
}

@Composable
private fun Account(s: Studio) {
    val d = s.data
    var field by rememberSaveable { mutableStateOf("") }
    var draft by rememberSaveable { mutableStateOf("") }
    val pickAvatar =
        Picker(s, limit = 1) { files ->
            files.firstOrNull()?.let { s.uploadCustomAvatar(it) }
        }
    var devTapCount by remember { mutableIntStateOf(0) }
    var showDevTools by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.clickable(onClick = pickAvatar)) { MyAvatar(84, d.avatarUrl) }
        Label(d.user, 22, bold = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (s.authUsername.isNotBlank()) {
                Tag("@${s.authUsername}", Mint, Leaf)
            }
            Tag("点击头像更换", Fog, Ink)
        }
    }
    listOf("昵称" to d.user, "个人签名" to d.bio, "宠物名字" to d.pet).forEach { (key, value) ->
        PreferenceRow(
            key,
            action = {
                field = key
                draft = value
            },
        ) {
            Label(value, 14, Gray, modifier = Modifier.widthIn(max = 165.dp), lines = 1)
            Icon(Icons.Rounded.ChevronRight, null, tint = Gray)
        }
    }
    if (field != "")
        EditValue(field, draft, { draft = it }, { field = "" }) { value ->
            s.updateProfile(
                user = if (field == "昵称") value else d.user,
                bio = if (field == "个人签名") value else d.bio,
                pet = if (field == "宠物名字") value else d.pet,
            )
            field = ""
        }
    Section("数据与隐私")
    PreferenceRow(
        "同步云端数据",
        if (s.cloudSyncing) "正在同步最新行程与日记…" else "自动同步你的行程、日记与偏好设置",
        icon = Icons.Rounded.CloudDone,
        action = { s.refreshFromCloud(false) },
    ) {
        Label(if (s.cloudSyncing) "同步中…" else "立即同步", 13, Leaf, true)
    }
    val prefEnabled = s.flag("允许使用本地偏好生成建议", true)
    Toggle(
        s,
        "允许使用本地偏好生成建议",
        "个性化建议",
        if (prefEnabled) "已启用 · 结合你的旅行偏好与雷区定制路线" else "已关闭 · 仅使用通用规则生成行程",
        default = true,
    )
    PreferenceRow(
        "清理临时缓存",
        action = {
            val files =
                s.getApplication<android.app.Application>().cacheDir.listFiles().orEmpty().filter {
                    it.name.startsWith("buddy_") || it.name == "img_cache" || it.name == "audio_cache"
                }
            s.hint(
                if (files.isEmpty()) "没有需要清理的缓存"
                else if (files.all { it.deleteRecursively() }) "缓存已清理" else "部分缓存正在使用"
            )
        },
    )
    if (showDevTools) {
        Section("开发者诊断")
        PreferenceRow("云端状态", s.cloudStatus, icon = Icons.Rounded.Info, action = { s.refreshFromCloud(false) }) {}
        PreferenceRow("本地网关", s.backendStatus, icon = Icons.Rounded.Dns, action = { s.checkBackendGateway() }) {
            Label("检测", 13, Forest, true)
        }
        if (BuildConfig.HAS_MAP_KEY) {
            PreferenceRow("在线地图", "切换在线/示意地图", action = { s.selectMap(!s.useOnlineMap) }) {
                Switch(s.useOnlineMap, null)
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    Action("退出登录 / 切换账号", Modifier.fillMaxWidth(), Peach) {
        s.logoutAccount()
    }
    Row(
        Modifier.fillMaxWidth()
            .clickable {
                devTapCount++
                if (devTapCount >= 5 && !showDevTools) {
                    showDevTools = true
                    s.checkBackendGateway()
                    s.hint("已展开开发者诊断项")
                }
            }
            .padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Section("WanderPop  v${BuildConfig.VERSION_NAME}")
    }
    Label("让每一次出发都有更懂你的路线与旅伴。", 13, Gray)
}

@Composable
private fun EditValue(
    title: String,
    value: String,
    update: (String) -> Unit,
    dismiss: () -> Unit,
    save: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = Color.White,
        title = { Label(title, 20, bold = true) },
        text = {
            TextField(
                value,
                update,
                Modifier.fillMaxWidth(),
                maxLines = 5,
                colors =
                    TextFieldDefaults.colors(
                        focusedContainerColor = Milk,
                        unfocusedContainerColor = Milk,
                    ),
            )
        },
        confirmButton = {
            TextButton({ save(value.trim()) }, enabled = value.isNotBlank()) { Text("保存") }
        },
        dismissButton = { TextButton(dismiss) { Text("取消") } },
    )
}

@Composable
private fun Gallery(s: Studio, shots: Boolean) {
    val files = if (shots) s.data.screenshots else s.data.images
    var selected by remember { mutableStateOf<String?>(null) }
    fun storeFiles(next: List<String>) {
        val d = s.data
        s.save(if (shots) d.copy(screenshots = next) else d.copy(images = next))
    }
    val pick = Picker(s) { storeFiles(it + files) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        if (files.isEmpty())
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(Modifier.fillMaxWidth().height(224.dp), contentAlignment = Alignment.Center) {
                    val art =
                        if (shots) listOf(R.drawable.art_dali, R.drawable.art_cafe)
                        else listOf(R.drawable.art_coast, R.drawable.art_xian)
                    art.forEachIndexed { i, res ->
                        Box(
                            Modifier.offset(
                                    x = if (i == 0) (-47).dp else 47.dp,
                                    y = if (i == 0) (-9).dp else 9.dp,
                                )
                                .rotate(if (i == 0) -10f else 8f)
                                .size(139.dp, 169.dp)
                                .background(Fog, RoundedCornerShape(10.dp))
                                .padding(6.dp)
                                .padding(bottom = 13.dp)
                        ) {
                            Photo(res, Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)))
                        }
                    }
                }
                Label(if (shots) "最近在看什么？" else "从喜欢的照片开始", 21, bold = true)
                Label(
                    if (shots) "歌单、书单或电影截图都可以" else "挑几张能代表你日常的照片",
                    14,
                    Gray,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        else
            LazyVerticalGrid(
                GridCells.Fixed(3),
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(files.size) { i ->
                    Photo(
                        R.drawable.buddy,
                        Modifier.aspectRatio(if (shots) .62f else 1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selected = files[i] },
                        files[i],
                    )
                }
            }
        Label(
            "仅保存在本机，其他人看不到原图",
            13,
            Gray,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 14.dp),
        )
        Action(
            if (shots) "选择截图" else "添加照片",
            Modifier.fillMaxWidth().padding(bottom = 18.dp),
            Ink,
            pick,
        )
    }
    selected?.let { file ->
        Dialog({ selected = null }) {
            Column(Modifier.background(Color.White, Round).padding(12.dp)) {
                Photo(
                    R.drawable.buddy,
                    Modifier.fillMaxWidth().heightIn(max = 400.dp).clip(Round),
                    file,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton({
                        storeFiles(files - file)
                        selected = null
                    }) {
                        Text("移出相册", color = Red)
                    }
                    TextButton({ selected = null }) { Text("完成") }
                }
            }
        }
    }
}

@Composable
private fun Memories(s: Studio) {
    val d = s.data
    var editing by remember { mutableIntStateOf(-1) }
    var draft by remember { mutableStateOf("") }
    Column {
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp),
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Face(size = 64)
                    Column {
                        Label("${d.pet}记住的事", 21, bold = true)
                        Label(
                            "${d.memories.size} 条偏好 · ${d.memos.count {it.synced}} 条碎碎念",
                            13,
                            Gray,
                        )
                    }
                }
                Section("偏好记录")
            }
            itemsIndexed(d.memories) { i, t ->
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable {
                        editing = i
                        draft = t
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.width(20.dp).fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Spacer(Modifier.width(1.dp).fillMaxHeight().background(Line))
                        Spacer(
                            Modifier.size(10.dp)
                                .background(if (i == 0) Forest else Color(0xffaaceb4), CircleShape)
                        )
                    }
                    Label(
                        t,
                        16,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 18.dp),
                    )
                    Icon(Icons.Rounded.Edit, null, Modifier.size(17.dp), Gray)
                }
            }
            if (d.memos.any { it.synced }) item { Section("碎碎念") }
            itemsIndexed(d.memos) { i, m ->
                if (m.synced) Box(Modifier.padding(vertical = 6.dp)) { MemoCard(s, i, m) }
            }
        }
        Action("确认并返回", Modifier.fillMaxWidth().padding(18.dp), Ink) { s.back() }
    }
    if (editing >= 0)
        AlertDialog(
            onDismissRequest = { editing = -1 },
            containerColor = Color.White,
            title = { Label("修改记忆", 20, bold = true) },
            text = { Field("偏好", draft) { draft = it } },
            dismissButton = { TextButton({ editing = -1 }) { Text("取消") } },
            confirmButton = {
                Row {
                    TextButton({
                        s.deleteMemoryAt(editing)
                        editing = -1
                    }) {
                        Text("删除", color = Red)
                    }
                    TextButton(
                        {
                            s.updateMemory(editing, draft.trim())
                            editing = -1
                        },
                        enabled = draft.isNotBlank(),
                    ) {
                        Text("保存")
                    }
                }
            },
        )
}

@Composable
private fun VisibilityPreview(s: Studio) {
    val d = s.data
    var personal by rememberSaveable { mutableStateOf(false) }
    Column {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                .background(Fog, CircleShape)
                .padding(4.dp)
        ) {
            listOf("别人看到的", "仅自己可见").forEachIndexed { i, t ->
                val active = personal == (i == 1)
                Box(
                    Modifier.weight(1f)
                        .clip(CircleShape)
                        .background(if (active) Color.White else Color.Transparent)
                        .clickable { personal = i == 1 }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Label(t, 14, if (active) Ink else Gray, true)
                }
            }
        }
        val notes = d.notes.filter { it.public != personal }
        LazyColumn(
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!personal)
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        MyAvatar(62, d.avatarUrl)
                        Column {
                            val cityLabel =
                                s.detectedCity.ifBlank {
                                    s.cloudUsers.firstOrNull { it.id == s.authUserId }?.homeCity?.ifBlank { "西安" }
                                        ?: "西安"
                                }
                            Label(d.user, 20, bold = true)
                            Label("${cityLabel}附近", 13, Gray)
                        }
                    }
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(top = 15.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        notes.map { tagLabel(it.tag) }.distinct().forEach { Tag(it) }
                    }
                }
            item { Section(if (personal) "私密笔记" else "公开笔记") }
            if (notes.isEmpty()) item { Label("还没有笔记", color = Gray) }
            itemsIndexed(notes) { _, e ->
                Row(
                    Modifier.fillMaxWidth().clickable { s.read(e) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Photo(
                        e.image,
                        Modifier.size(78.dp).clip(RoundedCornerShape(13.dp)),
                        e.photos.firstOrNull(),
                    )
                    Column(Modifier.weight(1f)) {
                        Label(e.title, 16, bold = true, lines = 2)
                        Label(e.place, 13, Gray)
                    }
                }
            }
            if (personal) {
                item {
                    Section("相册与截图")
                    Images(d.images + d.screenshots)
                    Section("碎碎念")
                }
                itemsIndexed(d.memos) { _, m ->
                    Label(m.time, 12, Gray)
                    Label(m.text, 15)
                    HorizontalDivider(color = Line)
                }
            }
        }
    }
}
