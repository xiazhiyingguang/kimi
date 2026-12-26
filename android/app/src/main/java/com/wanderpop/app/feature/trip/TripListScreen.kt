package com.wanderpop.app.feature.trip

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wanderpop.app.core.map.coverDrawableForName
import com.wanderpop.app.data.model.TripUiModel
import com.wanderpop.app.data.repo.WanderPopRepository
import com.wanderpop.app.ui.components.SoftAvatar
import com.wanderpop.app.ui.components.SoftCard
import com.wanderpop.app.ui.components.SoftFilterChip
import com.wanderpop.app.ui.components.SoftInputField
import com.wanderpop.app.ui.components.SoftPillButton
import com.wanderpop.app.ui.components.TonalBadge
import com.wanderpop.app.ui.components.memberAvatarTint
import com.wanderpop.app.ui.theme.CanvasPorcelain
import com.wanderpop.app.ui.theme.CoralPrimary
import com.wanderpop.app.ui.theme.CoralSoft
import com.wanderpop.app.ui.theme.InkPrimary
import com.wanderpop.app.ui.theme.InkSecondary
import com.wanderpop.app.ui.theme.InkTertiary
import com.wanderpop.app.ui.theme.MintAccent
import com.wanderpop.app.ui.theme.MintSoft
import com.wanderpop.app.ui.theme.SurfaceSubtle
import com.wanderpop.app.ui.theme.SurfaceWhite
import kotlinx.coroutines.launch

@Composable
fun TripListScreen(
    repo: WanderPopRepository,
    onOpenTrip: (String) -> Unit
) {
    val trips by repo.tripsFlow.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showJoinDialog by remember { mutableStateOf(false) }
    var renamingTrip by remember { mutableStateOf<TripUiModel?>(null) }

    val filteredTrips = remember(trips, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) trips
        else trips.filter { it.title.contains(q, true) || it.cityName.contains(q, true) || it.inviteCode.contains(q, true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasPorcelain)
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Text("我的行程", fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, color = InkPrimary)
        Spacer(Modifier.height(4.dp))
        Text("和好友一起规划路线、投票选点、分工清单与 AA 记账", fontSize = 13.sp, color = InkSecondary)

        Spacer(Modifier.height(14.dp))
        SoftInputField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = "搜索我的行程标题、城市或口令…",
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(12.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftPillButton(
                text = "新建行程",
                icon = Icons.Rounded.Add,
                containerColor = CoralPrimary,
                height = 42.dp,
                onClick = { showCreateDialog = true },
                modifier = Modifier.weight(1f)
            )
            SoftPillButton(
                text = "口令加入",
                icon = Icons.Rounded.Key,
                containerColor = SurfaceWhite,
                contentColor = InkPrimary,
                height = 42.dp,
                onClick = { showJoinDialog = true },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(16.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (filteredTrips.isEmpty()) {
                item {
                    SoftCard(modifier = Modifier.fillMaxWidth(), backgroundColor = SurfaceWhite) {
                        Text("暂无匹配的行程，点击上方「新建行程」或去地图广场抄一份作业吧。", fontSize = 13.sp, color = InkSecondary)
                    }
                }
            }
            items(filteredTrips, key = { it.id }) { trip ->
                CleanTripCard(
                    trip = trip,
                    onClick = { onOpenTrip(trip.id) },
                    onRename = { renamingTrip = trip },
                    onTogglePublic = { scope.launch { repo.togglePublic(trip.id, trip.isPublic) } },
                    onDelete = { scope.launch { repo.deleteTrip(trip.id) } }
                )
            }
        }
    }

    if (showCreateDialog) {
        var city by remember { mutableStateOf("大理") }
        var title by remember { mutableStateOf("") }
        var daysText by remember { mutableStateOf("3") }
        val quickCities = listOf("大理", "厦门", "成都", "万宁", "阿勒泰", "京都", "重庆", "杭州")
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("新建协同行程", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(quickCities) { c ->
                            SoftFilterChip(text = c, selected = city == c, onClick = { city = c }, unselectedBg = SurfaceSubtle)
                        }
                    }
                    SoftInputField(value = city, onValueChange = { city = it }, placeholder = "目的地城市")
                    SoftInputField(value = title, onValueChange = { title = it }, placeholder = "行程标题（留空自动生成）")
                    SoftInputField(value = daysText, onValueChange = { daysText = it.filter { c -> c.isDigit() } }, placeholder = "出行天数（1-14）")
                }
            },
            confirmButton = {
                SoftPillButton(text = "创建并进入", height = 38.dp, onClick = {
                    showCreateDialog = false
                    scope.launch {
                        val id = repo.createEmptyTrip(
                            title = title,
                            cityName = city.ifBlank { "大理" },
                            days = daysText.toIntOrNull() ?: 3,
                            styleTag = "搭子热议"
                        )
                        onOpenTrip(id)
                    }
                })
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("取消", color = InkSecondary) } }
        )
    }

    if (showJoinDialog) {
        var code by remember { mutableStateOf("KYOTO8") }
        AlertDialog(
            onDismissRequest = { showJoinDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("输入邀请口令", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("输入队友分享的 6 位口令即可加入同一行程房", fontSize = 12.sp, color = InkSecondary)
                    SoftInputField(value = code, onValueChange = { code = it.uppercase().take(8) }, placeholder = "例如 DALI88")
                }
            },
            confirmButton = {
                SoftPillButton(text = "加入行程", height = 38.dp, onClick = {
                    showJoinDialog = false
                    scope.launch {
                        val id = repo.joinTripByInviteCode(code)
                        onOpenTrip(id)
                    }
                })
            },
            dismissButton = { TextButton(onClick = { showJoinDialog = false }) { Text("取消", color = InkSecondary) } }
        )
    }

    renamingTrip?.let { target ->
        var newName by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renamingTrip = null },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("重命名行程", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = { SoftInputField(value = newName, onValueChange = { newName = it }, placeholder = "输入新行程名称") },
            confirmButton = {
                SoftPillButton(text = "保存", height = 38.dp, onClick = {
                    scope.launch { repo.renameTrip(target.id, newName) }
                    renamingTrip = null
                })
            },
            dismissButton = { TextButton(onClick = { renamingTrip = null }) { Text("取消", color = InkSecondary) } }
        )
    }
}

@Composable
private fun CleanTripCard(
    trip: TripUiModel,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onTogglePublic: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    SoftCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        elevation = 4.dp,
        onClick = onClick,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = coverDrawableForName(trip.cityName)),
                    contentDescription = trip.cityName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp))
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(trip.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TonalBadge("${trip.cityName} · ${trip.daysCount}天", SurfaceSubtle, InkSecondary, icon = Icons.Rounded.Place)
                        TonalBadge(
                            text = if (trip.isPublic) "广场公开" else "仅成员可见",
                            backgroundColor = if (trip.isPublic) MintSoft else SurfaceSubtle,
                            textColor = if (trip.isPublic) MintAccent else InkSecondary,
                            icon = if (trip.isPublic) Icons.Rounded.Public else Icons.Rounded.Lock
                        )
                    }
                }
                Box {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "更多操作",
                        tint = InkSecondary,
                        modifier = Modifier.size(24.dp).clickable { menuExpanded = true }.padding(2.dp)
                    )
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(text = { Text("重命名行程") }, onClick = { menuExpanded = false; onRename() })
                        DropdownMenuItem(
                            text = { Text(if (trip.isPublic) "设为仅成员可见" else "公开到地图广场") },
                            onClick = { menuExpanded = false; onTogglePublic() }
                        )
                        DropdownMenuItem(
                            text = { Text("删除行程", color = CoralPrimary) },
                            onClick = { menuExpanded = false; onDelete() }
                        )
                    }
                }
            }

            if (trip.forkedFromAuthor != null) {
                Spacer(Modifier.height(10.dp))
                TonalBadge("灵感源自 @${trip.forkedFromAuthor}", CoralSoft, CoralPrimary, icon = Icons.Rounded.ContentCopy)
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                    trip.members.forEachIndexed { idx, m ->
                        SoftAvatar(name = m.name, tintColor = memberAvatarTint(idx), size = 28.dp, online = m.isOnline)
                    }
                }
                Text("邀请码 ${trip.inviteCode}", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = InkTertiary)
            }
        }
    }
}
