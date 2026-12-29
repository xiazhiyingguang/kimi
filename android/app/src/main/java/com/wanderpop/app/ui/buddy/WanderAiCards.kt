package com.wanderpop.app.ui.buddy

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private fun wpCardEntry(s: Studio, card: WpPlaceCard): Entry? {
    val byPost = card.postId?.let { s.findEntry(it) }
    if (byPost != null) return byPost
    val lat = card.lat ?: return null
    val lng = card.lng ?: return null
    val cleanCity = card.city.ifBlank { "西安" }
    return Entry(
        title = card.reason.ifBlank { "${card.name} 灵感推荐" },
        place = card.name,
        image = drawableForKey(card.coverKey.ifBlank { "art_xian" }),
        author = "AI 灵感推荐",
        tag = "小众冷门",
        lat = lat,
        lng = lng,
        city = cleanCity,
        body = listOf(card.reason, card.tip).filter { it.isNotBlank() }.joinToString("\n"),
        id = "ai_poi_${card.name}_${lat.toString().take(6)}",
        address = card.address,
        coverKey = card.coverKey.ifBlank { "art_xian" },
    )
}

@Composable
fun WpPlaceCardItem(s: Studio, card: WpPlaceCard) {
    val entry = wpCardEntry(s, card)
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Milk)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("📍 ${card.name}", 14, Ink, true, modifier = Modifier.weight(1f), lines = 1)
            Tag(if (!card.postId.isNullOrBlank() && entry != null) "真实笔记" else "灵感推荐", bg = Mint, color = Leaf)
        }
        val locationLine =
            listOf(card.city, card.address).filter { it.isNotBlank() }.distinct().joinToString(" · ")
        if (locationLine.isNotBlank()) Label(locationLine, 11, Gray, lines = 2)
        if (card.reason.isNotBlank()) Label(card.reason, 13, Ink, lines = 3)
        if (card.tip.isNotBlank()) Label("提醒：${card.tip}", 12, Gray, lines = 2)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (card.postId != null && entry != null) {
                Action("看相关笔记", Modifier.weight(1f), bg = Color.White) { s.read(entry) }
            }
            if (entry != null) {
                Action("＋ 加入行程", Modifier.weight(1f), bg = Color.White) { s.add(entry) }
            }
        }
    }
}

@Composable
fun WpTripChangeCard(
    s: Studio,
    messageId: String,
    change: WpTripChange,
    auditScore: Int? = null,
) {
    val applied = messageId in s.appliedAiChangeIds
    val scoreDelta = s.aiChangeScoreChanges[messageId]
    val openPlanDetail: () -> Unit = {
        val idx = s.data.plans.indexOfFirst { it.id == change.planId }
        if (idx >= 0) {
            s.plan = idx
            s.open("行程详情")
        } else s.hint("这份行程暂未同步或已删除")
    }

    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Milk)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("行程修改预览", 14, Pine, true, modifier = Modifier.weight(1f), lines = 1)
            if (auditScore != null) {
                Tag("体检 $auditScore 分", bg = Mint, color = Leaf)
            }
        }
        if (change.planTitle.isNotBlank()) {
            Label("目标行程：${change.planTitle}", 12, Gray, lines = 1)
        }
        change.items.forEach { item ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val headline =
                    when (item.action) {
                        "remove" -> "第${item.day}天：删掉「${item.target}」"
                        "add" -> "第${item.day}天：新增「${item.newName}」"
                        else -> "第${item.day}天：${item.target} → ${item.newName}"
                    }
                Label(headline, 13, Ink, true, lines = 2)
                if (item.reason.isNotBlank()) Label("理由：${item.reason}", 12, Gray, lines = 2)
            }
        }
        if (scoreDelta != null) {
            Label("体检分数：${scoreDelta.first} → ${scoreDelta.second} 分", 12, Leaf, true, lines = 1)
        } else if (applied) {
            Label("已应用到行程（可点击撤销恢复）", 12, Leaf, true, lines = 1)
        }

        if (applied) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Action("撤销这次修改", Modifier.weight(1f), bg = Mint) { s.undoAiTripChange(messageId) }
                Action("去行程页查看", Modifier.weight(1f), bg = Color.White, action = openPlanDetail)
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Action("应用到行程", Modifier.weight(1f), bg = Pine) {
                    s.applyAiTripChange(messageId, change)
                }
                Action("去行程页看", Modifier.weight(0.8f), bg = Color.White, action = openPlanDetail)
            }
        }
    }
}

@Composable
fun WpFollowupChips(s: Studio, followups: List<String>) {
    val items = followups.filter { it.isNotBlank() }.take(3)
    if (items.isEmpty()) return
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.forEach { text ->
            Box(
                Modifier.clip(CircleShape)
                    .background(Color.White)
                    .border(1.dp, Hairline, CircleShape)
                    .clickable { s.sendCloudMessage(text) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Label(text, 12, Pine, true, lines = 1)
            }
        }
    }
}
