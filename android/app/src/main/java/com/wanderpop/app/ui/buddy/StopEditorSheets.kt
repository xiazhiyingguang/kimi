package com.wanderpop.app.ui.buddy

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private data class ExpenseCategoryItem(
    val label: String,
    val icon: ImageVector,
)

private val ExpenseCategories =
    listOf(
        ExpenseCategoryItem("交通", Icons.Rounded.DirectionsBus),
        ExpenseCategoryItem("住宿", Icons.Rounded.Home),
        ExpenseCategoryItem("美食", Icons.Rounded.Restaurant),
        ExpenseCategoryItem("景点", Icons.Rounded.Landscape),
        ExpenseCategoryItem("购物", Icons.Rounded.ShoppingCart),
        ExpenseCategoryItem("活动", Icons.Rounded.LocalActivity),
        ExpenseCategoryItem("门票", Icons.Rounded.ConfirmationNumber),
        ExpenseCategoryItem("其它", Icons.Rounded.MoreHoriz),
    )

private data class CurrencyOption(
    val code: String,
    val symbol: String,
    val flag: String,
    val rateToCny: Double,
)

private val CurrencyOptions =
    listOf(
        CurrencyOption("CNY", "¥", "🇨🇳", 1.0),
        CurrencyOption("HKD", "HK$", "🇭🇰", 0.92),
        CurrencyOption("JPY", "JP¥", "🇯🇵", 0.048),
        CurrencyOption("USD", "$", "🇺🇸", 7.22),
    )

private fun evalSimpleExpr(expr: String): Double {
    val clean = expr.replace(" ", "")
    if (clean.isBlank()) return 0.0
    var total = 0.0
    var sign = 1.0
    val numBuf = StringBuilder()
    fun flush() {
        val v = numBuf.toString().toDoubleOrNull()
        if (v != null) total += sign * v
        numBuf.clear()
    }
    clean.forEach { ch ->
        when (ch) {
            '+' -> {
                flush()
                sign = 1.0
            }
            '-' -> {
                flush()
                sign = -1.0
            }
            '.' -> if (!numBuf.contains('.')) numBuf.append('.')
            in '0'..'9' -> numBuf.append(ch)
        }
    }
    flush()
    return total.coerceAtLeast(0.0)
}

/**
 * 参考高颜值旅行 App「添加账单」全屏记账界面：
 * - 顶部 2×4 图标分类网格（选中柔冰蓝高亮）
 * - 白色圆角信息卡（日期 / 地点 / AA 参与人数与人均实时计算 / 备注）
 * - 币种切换 + 醒目大金额显示条
 * - 内置数字计算器键盘（支持 + / - / = / 退格）+ 晴空蓝「完成」按钮
 */
@Composable
internal fun StopCostEditorPage(
    stop: PlanStop,
    onDismiss: () -> Unit,
    onSave: (PlanStop) -> Unit,
) {
    val defaultCatIdx =
        remember(stop) {
            when {
                stop.stopKind == "transit" -> 0
                stop.stopKind == "hotel" -> 1
                stop.isMeal -> 2
                else -> 3
            }
        }
    var selectedCat by remember { mutableIntStateOf(defaultCatIdx) }
    var peopleCount by remember { mutableIntStateOf(1) }
    var remark by remember(stop) { mutableStateOf(stop.name) }
    var currencyIdx by remember { mutableIntStateOf(0) }
    var expr by remember(stop) {
        mutableStateOf(if (stop.costCny > 0) stop.costCny.toString() else "0")
    }
    val currency = CurrencyOptions[currencyIdx]
    val evaluated = remember(expr) { evalSimpleExpr(expr) }
    val perPerson = remember(evaluated, peopleCount) {
        (evaluated / peopleCount.coerceAtLeast(1)).roundToInt()
    }
    val todayLabel = remember {
        SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date())
    }

    fun appendKey(key: String) {
        when (key) {
            "DEL" -> {
                expr = if (expr.length <= 1) "0" else expr.dropLast(1)
            }
            "+" , "-" -> {
                val last = expr.lastOrNull()
                if (last == '+' || last == '-') {
                    expr = expr.dropLast(1) + key
                } else if (expr != "0") {
                    expr += key
                }
            }
            "." -> {
                val seg = expr.substringAfterLast('+').substringAfterLast('-')
                if (!seg.contains('.')) expr += "."
            }
            "=" -> {
                val v = evalSimpleExpr(expr)
                expr = if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.US, "%.1f", v)
            }
            else -> {
                expr = if (expr == "0") key else if (expr.length < 14) expr + key else expr
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier.fillMaxSize()
                .background(Color.White)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // 顶栏
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.ChevronLeft, "返回", Modifier.size(28.dp), Ink)
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Label("添加账单", 18, Ink, true)
                }
                TextButton(
                    onClick = {
                        expr = "0"
                        onSave(stop.copy(costCny = 0))
                    }
                ) {
                    Label("清空", 13, Gray, true)
                }
            }

            // 中部滚动区：2×4 图标分类网格 + 白色圆角详情卡
            Column(
                Modifier.weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // 2×4 精致分类图标矩阵
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ExpenseCategories.chunked(4).forEachIndexed { rowIdx, rowItems ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            rowItems.forEachIndexed { colIdx, item ->
                                val idx = rowIdx * 4 + colIdx
                                val active = idx == selectedCat
                                Column(
                                    Modifier.weight(1f)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) { selectedCat = idx },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        Modifier.size(54.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(if (active) Color(0xffdff4ff) else Color(0xfff4f6f8))
                                            .border(
                                                width = if (active) 1.2.dp else 0.dp,
                                                color = if (active) Pine.copy(.45f) else Color.Transparent,
                                                shape = RoundedCornerShape(16.dp),
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            item.icon,
                                            item.label,
                                            Modifier.size(25.dp),
                                            if (active) Pine else Ink,
                                        )
                                    }
                                    Label(
                                        item.label,
                                        12,
                                        if (active) Ink else Gray,
                                        bold = active,
                                        lines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                // 白色浮起详情卡（日期 / 分类 / 参与人数与人均 / 备注）
                Column(
                    Modifier.fillMaxWidth()
                        .shadow(8.dp, RoundedCornerShape(20.dp), ambientColor = Pine.copy(.10f), spotColor = Pine.copy(.10f))
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .border(0.8.dp, Hairline, RoundedCornerShape(20.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(13.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Label("日期", 13, Gray, modifier = Modifier.width(34.dp))
                        Row(
                            Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Label(todayLabel, 14, Ink, true)
                            Label("今日", 13, Pine, true)
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Label("消费", 13, Gray, modifier = Modifier.width(34.dp))
                        Row(
                            Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Label("${peopleCount}人参与", 14, Ink, true)
                            Label("每人 ${currency.symbol}$perPerson", 13, Pine, true)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                Modifier.size(24.dp)
                                    .clip(CircleShape)
                                    .background(Wash)
                                    .clickable { if (peopleCount > 1) peopleCount-- },
                                contentAlignment = Alignment.Center,
                            ) { Label("−", 14, Pine, true) }
                            Box(
                                Modifier.size(24.dp)
                                    .clip(CircleShape)
                                    .background(Mint)
                                    .clickable { if (peopleCount < 12) peopleCount++ },
                                contentAlignment = Alignment.Center,
                            ) { Label("+", 14, Pine, true) }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Label("备注", 13, Gray, modifier = Modifier.width(34.dp))
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (remark.isEmpty()) Label("输入地点或消费说明", 14, Gray)
                            BasicTextField(
                                value = remark,
                                onValueChange = { remark = it.take(36) },
                                singleLine = true,
                                textStyle = TextStyle(color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                                cursorBrush = SolidColor(Pine),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // 币种 + 大额数字显示条
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp)
                    .shadow(6.dp, RoundedCornerShape(18.dp), ambientColor = Pine.copy(.10f), spotColor = Pine.copy(.10f))
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White)
                    .border(0.8.dp, Hairline, RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.clip(CircleShape)
                        .background(Wash)
                        .clickable { currencyIdx = (currencyIdx + 1) % CurrencyOptions.size }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Label(currency.flag, 15)
                    Label(currency.code, 13, Ink, true)
                    Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(16.dp), Gray)
                }
                Spacer(Modifier.weight(1f))
                Label(
                    "${currency.symbol} $expr",
                    24,
                    Ink,
                    true,
                    lines = 1,
                )
            }

            // 底部定制计算器键盘（完全复刻参考图布局）
            Column(
                Modifier.fillMaxWidth()
                    .background(Milk.copy(.65f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val rows =
                    listOf(
                        listOf("1", "2", "3", "DEL"),
                        listOf("4", "5", "6", "+"),
                        listOf("7", "8", "9", "-"),
                        listOf(".", "0", "=", "DONE"),
                    )
                rows.forEach { row ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        row.forEach { key ->
                            when (key) {
                                "DONE" -> {
                                    Box(
                                        Modifier.weight(1f)
                                            .height(52.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Pine)
                                            .clickable {
                                                val cny =
                                                    (evalSimpleExpr(expr) * currency.rateToCny)
                                                        .roundToInt()
                                                        .coerceIn(0, 99999)
                                                onSave(stop.copy(costCny = cny))
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Label("完成", 16, Color.White, true)
                                    }
                                }
                                "DEL" -> {
                                    Box(
                                        Modifier.weight(1f)
                                            .height(52.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color.White)
                                            .clickable { appendKey("DEL") },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.Backspace,
                                            "退格",
                                            Modifier.size(21.dp),
                                            Red,
                                        )
                                    }
                                }
                                else -> {
                                    Box(
                                        Modifier.weight(1f)
                                            .height(52.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color.White)
                                            .clickable { appendKey(key) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Label(
                                            key,
                                            if (key in listOf("+", "-", "=")) 22 else 20,
                                            if (key in listOf("+", "-", "=")) Pine else Ink,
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

/**
 * 参考高颜值旅行 App「地点图文备注」全屏便签界面：
 * - 顶部地点名称 + 蓝色地址卡
 * - 一键插入灵感快捷胶囊（需预约 / 最佳机位 / 必点菜 / 入口路线 / 避坑）
 * - 纯白无边框大呼吸感便签输入卡 + 晴空蓝字数统计（0/500）+ 实拍图预览
 * - 底部深炭黑圆角主按钮「确认修改」
 */
@Composable
internal fun StopNoteEditorPage(
    stop: PlanStop,
    onDismiss: () -> Unit,
    onSave: (PlanStop) -> Unit,
) {
    var note by remember(stop) { mutableStateOf(stop.userNote) }
    val resolvedPhoto by
        produceState<String?>(initialValue = null, key1 = stop.name, key2 = stop.city) {
            value = PlaceRecommender.resolvePhotoUrl(stop.name, stop.city)
        }
    val quickPrompts =
        listOf(
            "🎟️ 需提前线上预约",
            "📸 傍晚蓝调机位最出片",
            "🍜 必点本地招牌",
            "🚪 推荐西门/南门进人少",
            "☔ 下雨改室内备选",
            "⏰ 建议错峰出行",
        )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier.fillMaxSize()
                .background(Milk)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // 顶栏
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.ChevronLeft, "返回", Modifier.size(28.dp), Ink)
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Label("地点便签", 18, Ink, true)
                }
                val timeText =
                    listOf(stop.startTime, stop.endTime)
                        .filter { it.isNotBlank() }
                        .joinToString(" - ")
                        .ifBlank { "灵活时段" }
                Tag(timeText, Mint, Leaf)
            }

            Column(
                Modifier.weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 卡片 1：地点名称与蓝色地址（复刻参考图 5 顶部卡片）
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .border(0.8.dp, Hairline, RoundedCornerShape(18.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Label("地点名称", 14, Gray)
                        Label(stop.name, 16, Ink, true, lines = 1)
                    }
                    if (stop.address.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(Icons.Rounded.Place, null, Modifier.size(16.dp), Pine)
                            Label(stop.address, 13, Pine, true, lines = 2)
                        }
                    }
                }

                // 卡片 2：快捷灵感标签（1 秒点选插入，无需手打）
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("快捷插入提醒", 12, Gray, true, Modifier.padding(start = 4.dp))
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        quickPrompts.forEach { chip ->
                            Box(
                                Modifier.clip(CircleShape)
                                    .background(Color.White)
                                    .border(0.9.dp, Hairline, CircleShape)
                                    .clickable {
                                        val clean = chip.substringAfter(" ")
                                        note =
                                            if (note.isBlank()) clean
                                            else if (note.contains(clean)) note
                                            else "$note；$clean".take(500)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Label(chip, 12, Ink, true)
                            }
                        }
                    }
                }

                // 卡片 3：纯白无边框大编辑区 + 蓝字计数 + 实景照片（复刻参考图 5 主体卡）
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .border(0.8.dp, Hairline, RoundedCornerShape(18.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 132.dp)) {
                        if (note.isEmpty()) {
                            Label(
                                "写下该地点的场次时间、必点招牌、最佳拍照机位或避坑提醒…",
                                14,
                                Gray.copy(.75f),
                            )
                        }
                        BasicTextField(
                            value = note,
                            onValueChange = { note = it.take(500) },
                            textStyle = TextStyle(color = Ink, fontSize = 15.sp, lineHeight = 23.sp),
                            cursorBrush = SolidColor(Pine),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 132.dp),
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Label("${note.length}/500", 13, Pine, true)
                        if (note.isNotEmpty()) {
                            Label(
                                "清空文本",
                                12,
                                Gray,
                                modifier = Modifier.clickable { note = "" },
                            )
                        }
                    }
                    // 实景缩略图条
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(86.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Fog)
                        ) {
                            Photo(
                                res = drawableForKey(stop.coverKey),
                                modifier = Modifier.fillMaxSize(),
                                file = resolvedPhoto,
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Label("地点参考实景", 13, Ink, true)
                            Label(
                                stop.tip.ifBlank { "保存后将同步展示在行程时间轴与地点详情卡片中。" },
                                12,
                                Gray,
                                lines = 3,
                            )
                        }
                    }
                }
            }

            // 底部深炭黑圆角大按钮（复刻参考图 5）
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier.fillMaxWidth()
                        .height(52.dp)
                        .clip(CircleShape)
                        .background(Ink)
                        .clickable { onSave(stop.copy(userNote = note.trim())) },
                    contentAlignment = Alignment.Center,
                ) {
                    Label("确认修改", 16, Color.White, true)
                }
                Label("*以上内容仅作行程记录参考，请以实际开放信息为准", 11, Gray)
            }
        }
    }
}

/**
 * 登机牌 / 票券质感「预约与票务」全屏页（融合参考图 5 虚线票券卡 + 参考图 7 柔色胶囊）：
 * - 三态可视化状态卡（无需预约 / 待预约 / 已预约·已购票）
 * - 虚线分割票券卡：地点、时段、购票渠道快选、取票码/入园备注
 */
@Composable
internal fun StopBookingEditorPage(
    stop: PlanStop,
    onDismiss: () -> Unit,
    onSave: (PlanStop) -> Unit,
) {
    // 0 = 无需预约, 1 = 待预约, 2 = 已预约/已购票
    var statusIdx by remember(stop) { mutableIntStateOf(if (stop.booked) 2 else 1) }
    var channel by remember { mutableStateOf("官方小程序") }
    var sessionSlot by remember(stop) { mutableStateOf(stop.startTime.ifBlank { "10:00" }) }
    var voucherCode by remember { mutableStateOf("") }

    val channels = listOf("官方小程序", "美团", "携程", "公众号", "现场购票", "免费入园")
    val sessions = listOf("09:00", "10:30", "14:00", "16:30", "19:00")

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier.fillMaxSize()
                .background(Milk)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.ChevronLeft, "返回", Modifier.size(28.dp), Ink)
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Label("预约与票务", 18, Ink, true)
                }
                Spacer(Modifier.size(48.dp))
            }

            Column(
                Modifier.weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 三态彩色状态卡片（参考图 7 柔色模块风格）
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val statuses =
                        listOf(
                            Triple("无需预约", Icons.Rounded.DirectionsWalk, Color(0xffe8f4ff)),
                            Triple("待预约", Icons.Rounded.Schedule, Color(0xfffff5cc)),
                            Triple("已预约", Icons.Rounded.Verified, Color(0xffdff4ff)),
                        )
                    statuses.forEachIndexed { idx, (title, icon, tintBg) ->
                        val active = idx == statusIdx
                        Column(
                            Modifier.weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (active) tintBg else Color.White)
                                .border(
                                    width = if (active) 1.5.dp else 0.8.dp,
                                    color = if (active) Pine else Hairline,
                                    shape = RoundedCornerShape(18.dp),
                                )
                                .clickable { statusIdx = idx }
                                .padding(vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(icon, null, Modifier.size(24.dp), if (active) Pine else Gray)
                            Label(title, 13, if (active) Pine else Ink, bold = active)
                        }
                    }
                }

                // 虚线分割票券卡（复刻参考图 5 到达/离开卡片虚线分割感）
                Column(
                    Modifier.fillMaxWidth()
                        .shadow(6.dp, RoundedCornerShape(20.dp), ambientColor = Pine.copy(.10f), spotColor = Pine.copy(.10f))
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .border(0.8.dp, Hairline, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Label("预约景点 / 场馆", 12, Gray)
                            Label(stop.name, 17, Ink, true)
                        }
                        Tag(
                            when (statusIdx) {
                                2 -> "已出票 ✓"
                                1 -> "待抢票"
                                else -> "免预约"
                            },
                            if (statusIdx == 2) Mint else Wash,
                            if (statusIdx == 2) Pine else Gray,
                        )
                    }

                    // 精致虚线分割线
                    Canvas(Modifier.fillMaxWidth().height(1.dp)) {
                        drawLine(
                            color = Color(0xffcfe4f5),
                            start = Offset(0f, 0f),
                            end = Offset(size.width, 0f),
                            strokeWidth = 2f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f),
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Label("预约入园时段", 12, Gray, true)
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            sessions.forEach { slot ->
                                val active = slot == sessionSlot
                                Box(
                                    Modifier.clip(CircleShape)
                                        .background(if (active) Pine else Wash)
                                        .clickable { sessionSlot = slot }
                                        .padding(horizontal = 13.dp, vertical = 7.dp)
                                ) {
                                    Label(slot, 13, if (active) Color.White else Ink, active)
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Label("购票 / 预约渠道", 12, Gray, true)
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            channels.forEach { ch ->
                                val active = ch == channel
                                Box(
                                    Modifier.clip(CircleShape)
                                        .background(if (active) Mint else Color(0xfff5f8fb))
                                        .border(
                                            width = if (active) 1.dp else 0.8.dp,
                                            color = if (active) Pine else Hairline,
                                            shape = CircleShape,
                                        )
                                        .clickable { channel = ch }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Label(ch, 12, if (active) Leaf else Ink, active)
                                }
                            }
                        }
                    }

                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Wash.copy(.7f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Label("取票码 / 订单备注（选填）", 11, Gray)
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                            if (voucherCode.isEmpty()) {
                                Label("如：身份证刷证入园 / 订单号 8842", 13, Gray.copy(.7f))
                            }
                            BasicTextField(
                                value = voucherCode,
                                onValueChange = { voucherCode = it.take(60) },
                                singleLine = true,
                                textStyle = TextStyle(color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                                cursorBrush = SolidColor(Pine),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // 底部深炭黑圆角大按钮
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier.fillMaxWidth()
                        .height(52.dp)
                        .clip(CircleShape)
                        .background(Ink)
                        .clickable {
                            val isBooked = statusIdx == 2
                            val bookingSummary =
                                if (isBooked) {
                                    buildString {
                                        append("已预约($channel $sessionSlot")
                                        if (voucherCode.isNotBlank()) append(" · ${voucherCode.trim()}")
                                        append(")")
                                    }
                                } else ""
                            val mergedNote =
                                if (bookingSummary.isNotBlank()) {
                                    val base = stop.userNote.replace(Regex("已预约\\([^)]*\\)\\s*"), "").trim()
                                    if (base.isBlank()) bookingSummary else "$bookingSummary  $base"
                                } else stop.userNote
                            onSave(stop.copy(booked = isBooked, userNote = mergedNote))
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Label("确认保存预约", 16, Color.White, true)
                }
                Label("*预约信息保存在行程节点中，随时一键查看", 11, Gray)
            }
        }
    }
}
