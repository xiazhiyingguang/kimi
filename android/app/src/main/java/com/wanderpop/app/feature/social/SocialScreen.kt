package com.wanderpop.app.feature.social

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Luggage
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tencent.tencentmap.mapsdk.maps.model.LatLng
import com.wanderpop.app.core.location.LocationHelper
import com.wanderpop.app.core.map.TencentMapComposeView
import com.wanderpop.app.core.map.MapPinItem
import com.wanderpop.app.data.model.BackendUser
import com.wanderpop.app.data.model.ChatRoomUiModel
import com.wanderpop.app.data.repo.WanderPopRepository
import com.wanderpop.app.ui.components.SoftAvatar
import com.wanderpop.app.ui.components.SoftInputField
import com.wanderpop.app.ui.components.SoftPillButton
import com.wanderpop.app.ui.components.SoftSegmentedControl
import com.wanderpop.app.ui.components.TonalBadge
import com.wanderpop.app.ui.components.memberAvatarTint
import com.wanderpop.app.ui.theme.AmberAccent
import com.wanderpop.app.ui.theme.AmberSoft
import com.wanderpop.app.ui.theme.CanvasPorcelain
import com.wanderpop.app.ui.theme.CoralPrimary
import com.wanderpop.app.ui.theme.CoralSoft
import com.wanderpop.app.ui.theme.HairlineBorder
import com.wanderpop.app.ui.theme.InkPrimary
import com.wanderpop.app.ui.theme.InkSecondary
import com.wanderpop.app.ui.theme.InkTertiary
import com.wanderpop.app.ui.theme.MintAccent
import com.wanderpop.app.ui.theme.MintSoft
import com.wanderpop.app.ui.theme.PeriwinkleAccent
import com.wanderpop.app.ui.theme.PeriwinkleSoft
import com.wanderpop.app.ui.theme.SkyAccent
import com.wanderpop.app.ui.theme.SkySoft
import com.wanderpop.app.ui.theme.SurfaceSubtle
import com.wanderpop.app.ui.theme.SurfaceWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Composable
fun SocialScreen(
    repo: WanderPopRepository,
    onOpenChatRoom: (String) -> Unit,
    onOpenUserProfile: (String) -> Unit
) {
    val profile by repo.userProfile.collectAsState()
    val backendUsers by repo.backendUsers.collectAsState()
    val chatRooms by repo.chatRooms.collectAsState()
    val pinnedRoomIds by repo.pinnedRoomIds.collectAsState()
    val mutedRoomIds by repo.mutedRoomIds.collectAsState()
    val isConnected by repo.backendConnected.collectAsState()
    val scope = rememberCoroutineScope()

    var activeSubTab by remember { mutableIntStateOf(0) } // 0 = 消息, 1 = 通讯录
    var query by remember { mutableStateOf("") }
    var showPlusMenu by remember { mutableStateOf(false) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }

    val otherUsers = remember(backendUsers, profile.userId) {
        backendUsers.filter { it.id != profile.userId }
    }
    val sortedRooms = remember(chatRooms, pinnedRoomIds, query) {
        val q = query.trim()
        val matched = if (q.isEmpty()) chatRooms else chatRooms.filter {
            it.name.contains(q, ignoreCase = true) || it.lastMessage.contains(q, ignoreCase = true)
        }
        matched.sortedByDescending { it.id in pinnedRoomIds }
    }
    val filteredUsers = remember(otherUsers, query) {
        val q = query.trim()
        if (q.isEmpty()) otherUsers
        else otherUsers.filter {
            it.nickname.contains(q, ignoreCase = true) ||
                it.username.contains(q, ignoreCase = true) ||
                it.homeCity.contains(q, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasPorcelain)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("社交", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = InkPrimary)

            Box {
                Surface(
                    shape = CircleShape,
                    color = SurfaceWhite,
                    border = BorderStroke(0.8.dp, HairlineBorder),
                    shadowElevation = 2.dp
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clickable { showPlusMenu = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "发起聊天", tint = InkPrimary, modifier = Modifier.size(22.dp))
                    }
                }
                DropdownMenu(
                    expanded = showPlusMenu,
                    onDismissRequest = { showPlusMenu = false },
                    modifier = Modifier.background(SurfaceWhite)
                ) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.GroupAdd, contentDescription = null, tint = CoralPrimary) },
                        text = { Text("发起旅行群聊", fontSize = 14.sp, color = InkPrimary) },
                        onClick = {
                            showPlusMenu = false
                            showCreateGroupDialog = true
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.PersonAdd, contentDescription = null, tint = MintAccent) },
                        text = { Text("找旅友单聊", fontSize = 14.sp, color = InkPrimary) },
                        onClick = {
                            showPlusMenu = false
                            activeSubTab = 1
                        }
                    )
                }
            }
        }

        SoftSegmentedControl(
            tabs = listOf("消息 (${chatRooms.size})", "通讯录 (${otherUsers.size})"),
            selectedIndex = activeSubTab,
            onSelect = { activeSubTab = it },
            modifier = Modifier.padding(horizontal = 18.dp)
        )

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SoftInputField(
                value = query,
                onValueChange = { query = it },
                placeholder = if (activeSubTab == 0) "搜索聊天、群聊或记录…" else "搜索旅友昵称、账号或城市…",
                modifier = Modifier.weight(1f)
            )
            if (query.isNotEmpty()) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "清空",
                    tint = InkSecondary,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { query = "" }
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (activeSubTab == 0) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 14.dp),
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                color = SurfaceWhite,
                border = BorderStroke(0.6.dp, HairlineBorder)
            ) {
                LazyColumn(contentPadding = PaddingValues(vertical = 6.dp)) {
                    items(sortedRooms, key = { it.id }) { room ->
                        ChatSessionRow(
                            room = room,
                            isPinned = room.id in pinnedRoomIds,
                            isMuted = room.id in mutedRoomIds,
                            onClick = {
                                scope.launch { repo.loadChatMessages(room.id) }
                                onOpenChatRoom(room.id)
                            }
                        )
                        HorizontalDivider(
                            color = HairlineBorder.copy(alpha = 0.7f),
                            thickness = 0.6.dp,
                            modifier = Modifier.padding(start = 76.dp, end = 16.dp)
                        )
                    }
                }
            }
        } else {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 14.dp),
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                color = SurfaceWhite,
                border = BorderStroke(0.6.dp, HairlineBorder)
            ) {
                LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showCreateGroupDialog = true }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(CoralSoft),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Groups, contentDescription = null, tint = CoralPrimary, modifier = Modifier.size(24.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("发起新的旅行群聊", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                                Text("勾选好友一键拉群，实时讨论行程与攻略", fontSize = 12.sp, color = InkSecondary)
                            }
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = CoralPrimary, modifier = Modifier.size(20.dp))
                        }
                        HorizontalDivider(color = HairlineBorder, thickness = 0.6.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    }

                    items(filteredUsers, key = { it.id }) { user ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenUserProfile(user.id) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RoundedSquareAvatar(name = user.nickname, colorIdx = user.colorIndex, size = 46.dp, online = true)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(user.nickname, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                                    Spacer(Modifier.width(6.dp))
                                    Text("@${user.username}", fontSize = 11.sp, color = InkTertiary)
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${user.homeCity} · ${user.bio.ifBlank { "点击查看 TA 的主页与足迹" }}",
                                    fontSize = 12.sp,
                                    color = InkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            SoftPillButton(
                                text = "发消息",
                                containerColor = SurfaceSubtle,
                                contentColor = InkPrimary,
                                height = 32.dp,
                                onClick = {
                                    scope.launch {
                                        val room = repo.openOrCreateDirectChat(user)
                                        onOpenChatRoom(room.id)
                                    }
                                }
                            )
                        }
                        HorizontalDivider(
                            color = HairlineBorder.copy(alpha = 0.65f),
                            thickness = 0.6.dp,
                            modifier = Modifier.padding(start = 74.dp, end = 16.dp)
                        )
                    }
                }
            }
        }
    }

    if (showCreateGroupDialog) {
        CreateGroupDialog(
            candidates = otherUsers,
            onDismiss = { showCreateGroupDialog = false },
            onCreate = { groupName, picked ->
                showCreateGroupDialog = false
                scope.launch {
                    val created = repo.createGroupChat(groupName, picked)
                    onOpenChatRoom(created.id)
                }
            }
        )
    }
}

@Composable
private fun ChatSessionRow(
    room: ChatRoomUiModel,
    isPinned: Boolean,
    isMuted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isPinned) Color(0xFFFAF7F3) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (room.roomType == "GROUP") {
            WeChatGroupAvatarGrid(members = room.members, size = 50.dp)
        } else {
            val peer = room.members.lastOrNull()
            RoundedSquareAvatar(
                name = room.name,
                colorIdx = peer?.colorIndex ?: room.name.hashCode(),
                size = 50.dp,
                online = true
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    if (isPinned) {
                        Icon(Icons.Rounded.PushPin, contentDescription = "已置顶", tint = CoralPrimary, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = room.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (room.roomType == "GROUP") {
                        Spacer(Modifier.width(5.dp))
                        Text("(${room.members.size})", fontSize = 12.sp, color = InkTertiary)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(room.lastTime, fontSize = 11.sp, color = InkTertiary)
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val formattedPreview = formatLastMessagePreview(room.lastMessage)
                val preview = if (room.roomType == "GROUP" && room.lastSenderName.isNotBlank()) {
                    "${room.lastSenderName}: $formattedPreview"
                } else {
                    formattedPreview
                }
                Text(
                    text = preview,
                    fontSize = 12.5.sp,
                    color = InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isMuted) {
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Rounded.NotificationsOff, contentDescription = "免打扰", tint = InkTertiary, modifier = Modifier.size(15.dp))
                } else if (room.unreadCount > 0) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(CoralPrimary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("${room.unreadCount}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = SurfaceWhite)
                    }
                }
            }
        }
    }
}

private fun formatLastMessagePreview(raw: String): String = when {
    raw.startsWith("IMG|") -> "[图片]"
    raw.startsWith("LOC|") -> "[位置] ${raw.split("|").getOrNull(1).orEmpty()}"
    raw.startsWith("TRIP|") -> "[行程邀请] ${raw.split("|").getOrNull(2).orEmpty()}"
    raw.startsWith("POST|") -> "[分享动态] ${raw.split("|").getOrNull(1).orEmpty()}"
    else -> raw
}

/**
 * 微信风格全屏聊天窗口：
 * - 点击任意头像（对方/群友）直达 TA 的真实个人主页（可看资料、动态帖子、足迹地图）
 * - 点击右上角 `...` 打开真正可用的全屏「聊天详情」页（置顶、免打扰、查聊天记录、拉人建群、群公告、清记录）
 * - 点击左下角 `+` 展开微信式工具面板：相册图片 / 真实地图选点发位置 / 分享我的行程房 / 分享收藏动态
 */
@Composable
fun ChatRoomScreen(
    roomId: String,
    repo: WanderPopRepository,
    onBack: () -> Unit,
    onOpenUserProfile: (String) -> Unit,
    onOpenTripRoom: (String) -> Unit,
    onSwitchChatRoom: (String) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val profile by repo.userProfile.collectAsState()
    val rooms by repo.chatRooms.collectAsState()
    val messagesMap by repo.chatMessages.collectAsState()
    val allUsers by repo.backendUsers.collectAsState()
    val myTrips by repo.tripsFlow.collectAsState(initial = emptyList())
    val allPosts by repo.plazaPins.collectAsState()
    val scope = rememberCoroutineScope()

    val room = rooms.firstOrNull { it.id == roomId }
    val messages = messagesMap[roomId].orEmpty()
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    var showAttachTray by remember { mutableStateOf(false) }
    var showChatDetailScreen by remember { mutableStateOf(false) }
    var showLocationPicker by remember { mutableStateOf(false) }
    var showShareTripDialog by remember { mutableStateOf(false) }
    var showSharePostDialog by remember { mutableStateOf(false) }
    var previewImagePath by remember { mutableStateOf<String?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val path = copyChatImageToInternal(context, uri)
                if (path != null) {
                    showAttachTray = false
                    repo.sendChatMessage(roomId, "IMG|$path", "IMAGE")
                }
            }
        }
    }

    LaunchedEffect(roomId) {
        repo.loadChatMessages(roomId)
    }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    if (showChatDetailScreen && room != null) {
        ChatDetailScreen(
            room = room,
            repo = repo,
            allUsers = allUsers,
            myUserId = profile.userId,
            onBack = { showChatDetailScreen = false },
            onOpenUserProfile = { uid ->
                showChatDetailScreen = false
                onOpenUserProfile(uid)
            },
            onCreatedNewGroup = { newRoomId ->
                showChatDetailScreen = false
                onSwitchChatRoom(newRoomId)
            }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF5F4F0))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // 顶部导航栏
        Surface(color = SurfaceWhite, shadowElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = InkPrimary)
                }
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val title = if (room?.roomType == "GROUP") "${room.name} (${room.members.size})" else room?.name ?: "聊天"
                    Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val subtitle = if (room?.roomType == "GROUP") {
                        room.members.joinToString("、") { it.nickname }
                    } else {
                        "点击对方头像查看个人主页与足迹"
                    }
                    Text(subtitle, fontSize = 11.sp, color = InkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { showChatDetailScreen = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.MoreHoriz, contentDescription = "聊天详情", tint = InkPrimary)
                }
            }
        }

        // 消息列表
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null
                ) {
                    showAttachTray = false
                    focusManager.clearFocus()
                    keyboardController?.hide()
                },
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                val isMe = msg.senderId == profile.userId
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start,
                    verticalAlignment = Alignment.Top
                ) {
                    if (!isMe) {
                        Box(modifier = Modifier.clickable { onOpenUserProfile(msg.senderId) }) {
                            RoundedSquareAvatar(name = msg.senderName, colorIdx = msg.senderName.hashCode(), size = 38.dp)
                        }
                        Spacer(Modifier.width(8.dp))
                    }

                    Column(horizontalAlignment = if (isMe) Alignment.End else Alignment.Start) {
                        if (!isMe && room?.roomType == "GROUP") {
                            Text(
                                text = msg.senderName,
                                fontSize = 11.sp,
                                color = InkTertiary,
                                modifier = Modifier
                                    .clickable { onOpenUserProfile(msg.senderId) }
                                    .padding(start = 4.dp, bottom = 3.dp)
                            )
                        }

                        ChatMessageBubbleContent(
                            msgType = msg.msgType,
                            content = msg.content,
                            isMe = isMe,
                            onPreviewImage = { path -> previewImagePath = path },
                            onOpenTrip = onOpenTripRoom
                        )

                        Text(
                            text = msg.timeText,
                            fontSize = 10.sp,
                            color = InkTertiary,
                            modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp)
                        )
                    }

                    if (isMe) {
                        Spacer(Modifier.width(8.dp))
                        Box(modifier = Modifier.clickable { onOpenUserProfile(profile.userId) }) {
                            RoundedSquareAvatar(name = profile.nickname, colorIdx = profile.avatarColorIndex, size = 38.dp)
                        }
                    }
                }
            }
        }

        // 底部输入栏 + 微信风格「+」扩展工具抽屉
        Surface(color = SurfaceWhite, shadowElevation = 6.dp) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (showAttachTray) CoralSoft else SurfaceSubtle,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable { showAttachTray = !showAttachTray },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (showAttachTray) Icons.Rounded.Close else Icons.Rounded.Add,
                                contentDescription = "更多功能",
                                tint = if (showAttachTray) CoralPrimary else InkPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    SoftInputField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = "发消息…",
                        modifier = Modifier.weight(1f)
                    )

                    Surface(
                        shape = CircleShape,
                        color = if (inputText.isNotBlank()) MintAccent else SurfaceSubtle
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clickable(enabled = inputText.isNotBlank()) {
                                    val text = inputText
                                    inputText = ""
                                    scope.launch { repo.sendChatMessage(roomId, text) }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowUpward,
                                contentDescription = "发送",
                                tint = if (inputText.isNotBlank()) SurfaceWhite else InkTertiary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // 微信式 4 格实用工具面板（无任何写死景点）
                AnimatedVisibility(visible = showAttachTray) {
                    Column {
                        HorizontalDivider(color = HairlineBorder, thickness = 0.6.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(CanvasPorcelain)
                                .padding(horizontal = 16.dp, vertical = 18.dp),
                            horizontalArrangement = Arrangement.SpaceAround
                        ) {
                            ChatAttachTile(Icons.Rounded.Image, "相册图片", SkySoft, SkyAccent) {
                                imagePicker.launch("image/*")
                            }
                            ChatAttachTile(Icons.Rounded.LocationOn, "发送位置", MintSoft, MintAccent) {
                                showAttachTray = false
                                showLocationPicker = true
                            }
                            ChatAttachTile(Icons.Rounded.Luggage, "分享行程", CoralSoft, CoralPrimary) {
                                showAttachTray = false
                                showShareTripDialog = true
                            }
                            ChatAttachTile(Icons.Rounded.Bookmark, "分享收藏", AmberSoft, AmberAccent) {
                                showAttachTray = false
                                showSharePostDialog = true
                            }
                        }
                    }
                }
            }
        }
    }

    // 1. 真实地图选点发送位置弹窗（支持当前 GPS 或在地图上自由选点）
    if (showLocationPicker) {
        LocationPickerDialog(
            onDismiss = { showLocationPicker = false },
            onConfirm = { label, latLng ->
                showLocationPicker = false
                val latStr = String.format(Locale.US, "%.5f", latLng.latitude)
                val lngStr = String.format(Locale.US, "%.5f", latLng.longitude)
                scope.launch {
                    repo.sendChatMessage(roomId, "LOC|$label|$latStr,$lngStr", "LOCATION")
                }
            }
        )
    }

    // 2. 分享我的真实行程房弹窗
    if (showShareTripDialog) {
        AlertDialog(
            onDismissRequest = { showShareTripDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("分享我的行程房", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                if (myTrips.isEmpty()) {
                    Text("你还没有创建行程，先去「行程」页创建一个吧。", fontSize = 13.sp, color = InkSecondary)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        myTrips.forEach { t ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(CanvasPorcelain)
                                    .clickable {
                                        showShareTripDialog = false
                                        scope.launch {
                                            repo.sendChatMessage(
                                                roomId,
                                                "TRIP|${t.id}|${t.title}|${t.cityName} · ${t.daysCount}天 · 口令 ${t.inviteCode}",
                                                "TRIP_CARD"
                                            )
                                        }
                                    }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(CoralSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Luggage, contentDescription = null, tint = CoralPrimary, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(t.title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                                    Text("${t.cityName} · ${t.daysCount}天 · 邀请码 ${t.inviteCode}", fontSize = 11.5.sp, color = InkSecondary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showShareTripDialog = false }) { Text("取消", color = InkSecondary) } }
        )
    }

    // 3. 分享我收藏或发布的动态（完全动态，不写死）
    if (showSharePostDialog) {
        val shareable = remember(allPosts, profile.nickname) {
            allPosts.filter { it.isBookmarked || it.authorName == profile.nickname }
        }
        AlertDialog(
            onDismissRequest = { showSharePostDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("分享我的收藏与动态", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                if (shareable.isEmpty()) {
                    Text("还没有收藏或发布的动态。在首页收藏喜欢的帖子或发布一条动态后，就可以在这里直接分享给好友了。", fontSize = 13.sp, color = InkSecondary, lineHeight = 19.sp)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        shareable.forEach { p ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(p.cardBgHex))
                                    .clickable {
                                        showSharePostDialog = false
                                        scope.launch {
                                            repo.sendChatMessage(roomId, "POST|${p.tripTitle}|${p.highlightNote.take(45)}", "POST_CARD")
                                        }
                                    }
                                    .padding(11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(p.tripTitle, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                                    Text(p.highlightNote, fontSize = 11.5.sp, color = InkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSharePostDialog = false }) { Text("关闭", color = InkSecondary) } }
        )
    }

    // 4. 全屏图片预览
    if (previewImagePath != null) {
        Dialog(onDismissRequest = { previewImagePath = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f))
                    .clickable { previewImagePath = null },
                contentAlignment = Alignment.Center
            ) {
                val bmp = remember(previewImagePath) {
                    runCatching { BitmapFactory.decodeFile(previewImagePath)?.asImageBitmap() }.getOrNull()
                }
                if (bmp != null) {
                    Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun ChatMessageBubbleContent(
    msgType: String,
    content: String,
    isMe: Boolean,
    onPreviewImage: (String) -> Unit,
    onOpenTrip: (String) -> Unit
) {
    when {
        msgType == "IMAGE" || content.startsWith("IMG|") -> {
            val path = content.removePrefix("IMG|")
            val bmp = remember(path) {
                runCatching {
                    val f = File(path)
                    if (f.exists()) BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap()
                    else null
                }.getOrNull()
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                shadowElevation = 2.dp,
                color = SurfaceWhite,
                modifier = Modifier.clickable { onPreviewImage(path) }
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = "聊天图片",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(width = 180.dp, height = 180.dp)
                    )
                } else {
                    Box(modifier = Modifier.size(140.dp), contentAlignment = Alignment.Center) {
                        Text("图片已发送", fontSize = 12.sp, color = InkSecondary)
                    }
                }
            }
        }

        msgType == "LOCATION" || content.startsWith("LOC|") -> {
            val parts = content.removePrefix("LOC|").split("|")
            val locTitle = parts.getOrNull(0).orEmpty().ifBlank { "位置分享" }
            val coords = parts.getOrNull(1).orEmpty()
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceWhite,
                shadowElevation = 2.dp,
                border = BorderStroke(0.6.dp, HairlineBorder),
                modifier = Modifier.width(235.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MintSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = MintAccent, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(9.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(locTitle, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (coords.isNotBlank()) {
                                Text("坐标：$coords", fontSize = 11.sp, color = InkTertiary)
                            }
                        }
                    }
                }
            }
        }

        msgType == "TRIP_CARD" || content.startsWith("TRIP|") -> {
            val parts = content.removePrefix("TRIP|").split("|")
            val tripId = parts.getOrNull(0).orEmpty()
            val title = parts.getOrNull(1).orEmpty().ifBlank { "多人行程房" }
            val meta = parts.getOrNull(2).orEmpty()
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceWhite,
                shadowElevation = 2.dp,
                border = BorderStroke(0.8.dp, CoralPrimary.copy(alpha = 0.28f)),
                modifier = Modifier
                    .width(240.dp)
                    .clickable(enabled = tripId.isNotBlank()) { onOpenTrip(tripId) }
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Luggage, contentDescription = null, tint = CoralPrimary, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("行程房邀请", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = CoralPrimary)
                    }
                    Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                    if (meta.isNotBlank()) {
                        Text(meta, fontSize = 11.5.sp, color = InkSecondary)
                    }
                    HorizontalDivider(color = HairlineBorder, thickness = 0.5.dp)
                    Text("点击直接进入行程房 →", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = CoralPrimary)
                }
            }
        }

        msgType == "POST_CARD" || content.startsWith("POST|") -> {
            val parts = content.removePrefix("POST|").split("|")
            val title = parts.getOrNull(0).orEmpty()
            val desc = parts.getOrNull(1).orEmpty()
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceWhite,
                shadowElevation = 2.dp,
                border = BorderStroke(0.6.dp, HairlineBorder),
                modifier = Modifier.width(235.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("分享动态", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = AmberAccent)
                    Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                    if (desc.isNotBlank()) {
                        Text(desc, fontSize = 12.sp, color = InkSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        else -> {
            Surface(
                shape = RoundedCornerShape(
                    topStart = if (isMe) 18.dp else 6.dp,
                    topEnd = if (isMe) 6.dp else 18.dp,
                    bottomStart = 18.dp,
                    bottomEnd = 18.dp
                ),
                color = if (isMe) Color(0xFF95EC69) else SurfaceWhite,
                shadowElevation = 1.dp,
                modifier = Modifier.widthIn(max = 260.dp)
            ) {
                Text(
                    text = content,
                    fontSize = 14.5.sp,
                    color = InkPrimary,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)
                )
            }
        }
    }
}

/**
 * 微信式全屏「聊天详情」界面（替代简陋的小弹窗）：
 * - 顶部成员网格（点击任意成员头像直达 TA 的真实个人主页 + 虚线「+」号拉人建群/邀人入群）
 * - 群名修改、群公告编辑（群聊专属）
 * - 查找聊天记录、置顶聊天、消息免打扰、查看 TA 的主页（单聊）、清空聊天记录（真实生效）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatDetailScreen(
    room: ChatRoomUiModel,
    repo: WanderPopRepository,
    allUsers: List<BackendUser>,
    myUserId: String,
    onBack: () -> Unit,
    onOpenUserProfile: (String) -> Unit,
    onCreatedNewGroup: (String) -> Unit
) {
    val pinnedIds by repo.pinnedRoomIds.collectAsState()
    val mutedIds by repo.mutedRoomIds.collectAsState()
    val messagesMap by repo.chatMessages.collectAsState()
    val announcements by repo.groupAnnouncements.collectAsState()
    val scope = rememberCoroutineScope()

    val isPinned = room.id in pinnedIds
    val isMuted = room.id in mutedIds
    val roomMessages = messagesMap[room.id].orEmpty()
    val announcement = announcements[room.id] ?: repo.getGroupAnnouncement(room.id)
    val peer = remember(room.members, myUserId) { room.members.firstOrNull { it.id != myUserId } }

    var showAddPeopleDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showAnnouncementDialog by remember { mutableStateOf(false) }
    var showSearchHistoryDialog by remember { mutableStateOf(false) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasPorcelain)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Surface(color = SurfaceWhite, shadowElevation = 1.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = InkPrimary)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (room.roomType == "GROUP") "群聊信息 (${room.members.size})" else "聊天详情",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkPrimary
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. 微信同款顶部成员网格（点击头像进个人主页，点击「+」拉人入群或单聊转群聊）
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = SurfaceWhite,
                border = BorderStroke(0.6.dp, HairlineBorder)
            ) {
                FlowRow(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    room.members.forEach { m ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(56.dp)
                                .clickable { onOpenUserProfile(m.id) }
                        ) {
                            RoundedSquareAvatar(name = m.nickname, colorIdx = m.colorIndex, size = 50.dp)
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = m.nickname,
                                fontSize = 11.5.sp,
                                color = InkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // 虚线「+」格：单聊可拉更多人建群，群聊可邀请新成员
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(56.dp)
                            .clickable { showAddPeopleDialog = true }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(SurfaceSubtle)
                                .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "邀请好友", tint = InkSecondary, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = if (room.roomType == "GROUP") "邀请" else "建群",
                            fontSize = 11.5.sp,
                            color = InkTertiary
                        )
                    }
                }
            }

            // 2. 群聊专属设置卡（群名 + 群公告）
            if (room.roomType == "GROUP") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(0.6.dp, HairlineBorder)
                ) {
                    Column {
                        DetailActionRow(
                            icon = Icons.Rounded.Edit,
                            title = "群聊名称",
                            trailing = room.name,
                            onClick = { showRenameDialog = true }
                        )
                        HorizontalDivider(color = HairlineBorder.copy(alpha = 0.7f), thickness = 0.6.dp, modifier = Modifier.padding(start = 52.dp))
                        DetailActionRow(
                            icon = Icons.Rounded.Campaign,
                            title = "群公告",
                            trailing = announcement.ifBlank { "未设置" },
                            onClick = { showAnnouncementDialog = true }
                        )
                    }
                }
            } else if (peer != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(0.6.dp, HairlineBorder)
                ) {
                    DetailActionRow(
                        icon = Icons.Rounded.Person,
                        title = "查看 ${peer.nickname} 的个人主页",
                        trailing = "足迹 · 动态",
                        onClick = { onOpenUserProfile(peer.id) }
                    )
                }
            }

            // 3. 微信核心会话设置卡（查找聊天记录 / 置顶聊天 / 消息免打扰）
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = SurfaceWhite,
                border = BorderStroke(0.6.dp, HairlineBorder)
            ) {
                Column {
                    DetailActionRow(
                        icon = Icons.Rounded.Search,
                        title = "查找聊天记录",
                        trailing = "${roomMessages.size} 条",
                        onClick = { showSearchHistoryDialog = true }
                    )
                    HorizontalDivider(color = HairlineBorder.copy(alpha = 0.7f), thickness = 0.6.dp, modifier = Modifier.padding(start = 52.dp))
                    DetailSwitchRow(
                        icon = Icons.Rounded.PushPin,
                        title = "置顶聊天",
                        checked = isPinned,
                        onCheckedChange = { repo.togglePinRoom(room.id) }
                    )
                    HorizontalDivider(color = HairlineBorder.copy(alpha = 0.7f), thickness = 0.6.dp, modifier = Modifier.padding(start = 52.dp))
                    DetailSwitchRow(
                        icon = Icons.Rounded.NotificationsOff,
                        title = "消息免打扰",
                        checked = isMuted,
                        onCheckedChange = { repo.toggleMuteRoom(room.id) }
                    )
                }
            }

            // 4. 清空聊天记录
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = SurfaceWhite,
                border = BorderStroke(0.6.dp, HairlineBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showClearConfirmDialog = true }
                        .padding(vertical = 15.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = CoralPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("清空聊天记录", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = CoralPrimary)
                }
            }
        }
    }

    // 拉人入群 / 单聊拉人建新群
    if (showAddPeopleDialog) {
        val candidates = allUsers.filter { u -> room.members.none { it.id == u.id } }
        val pickedIds = remember { mutableStateListOf<String>() }
        var newGroupName by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddPeopleDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = if (room.roomType == "GROUP") "邀请好友加入群聊" else "拉人发起新群聊",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = InkPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (room.roomType != "GROUP") {
                        SoftInputField(value = newGroupName, onValueChange = { newGroupName = it }, placeholder = "新群聊名称（选填）")
                    }
                    if (candidates.isEmpty()) {
                        Text("通讯录里所有旅友都已经在会话中啦。", fontSize = 13.sp, color = InkSecondary)
                    } else {
                        candidates.forEach { u ->
                            val checked = u.id in pickedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (checked) CoralSoft.copy(alpha = 0.5f) else CanvasPorcelain)
                                    .clickable { if (checked) pickedIds.remove(u.id) else pickedIds.add(u.id) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    SoftAvatar(name = u.nickname, tintColor = memberAvatarTint(u.colorIndex), size = 28.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("${u.nickname} · ${u.homeCity}", fontSize = 13.sp, color = InkPrimary)
                                }
                                if (checked) Icon(Icons.Rounded.Check, contentDescription = null, tint = CoralPrimary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                SoftPillButton(
                    text = "确定",
                    height = 36.dp,
                    enabled = pickedIds.isNotEmpty(),
                    onClick = {
                        val pickedUsers = candidates.filter { it.id in pickedIds }
                        showAddPeopleDialog = false
                        scope.launch {
                            if (room.roomType == "GROUP") {
                                repo.addMembersToGroup(room.id, pickedUsers)
                            } else {
                                val combined = (listOfNotNull(peer) + pickedUsers).distinctBy { it.id }
                                val title = newGroupName.ifBlank { "${peer?.nickname ?: "旅友"}等人的群聊" }
                                val created = repo.createGroupChat(title, combined)
                                onCreatedNewGroup(created.id)
                            }
                        }
                    }
                )
            },
            dismissButton = { TextButton(onClick = { showAddPeopleDialog = false }) { Text("取消", color = InkSecondary) } }
        )
    }

    if (showRenameDialog) {
        var nameInput by remember(room.name) { mutableStateOf(room.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("修改群聊名称", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = { SoftInputField(value = nameInput, onValueChange = { nameInput = it }, placeholder = "输入新的群聊名称") },
            confirmButton = {
                SoftPillButton(text = "保存", height = 36.dp, enabled = nameInput.isNotBlank(), onClick = {
                    scope.launch { repo.renameGroupChat(room.id, nameInput) }
                    showRenameDialog = false
                })
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("取消", color = InkSecondary) } }
        )
    }

    if (showAnnouncementDialog) {
        var annInput by remember(announcement) { mutableStateOf(announcement) }
        AlertDialog(
            onDismissRequest = { showAnnouncementDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("群公告", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                SoftInputField(
                    value = annInput,
                    onValueChange = { annInput = it },
                    placeholder = "发布集合时间、行程提醒或注意事项…",
                    singleLine = false,
                    minLines = 3
                )
            },
            confirmButton = {
                SoftPillButton(text = "发布公告", height = 36.dp, onClick = {
                    repo.setGroupAnnouncement(room.id, annInput)
                    showAnnouncementDialog = false
                })
            },
            dismissButton = { TextButton(onClick = { showAnnouncementDialog = false }) { Text("取消", color = InkSecondary) } }
        )
    }

    if (showSearchHistoryDialog) {
        var kw by remember { mutableStateOf("") }
        val hits = remember(roomMessages, kw) {
            val q = kw.trim()
            if (q.isEmpty()) roomMessages else roomMessages.filter { it.content.contains(q, ignoreCase = true) || it.senderName.contains(q, ignoreCase = true) }
        }
        AlertDialog(
            onDismissRequest = { showSearchHistoryDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("查找聊天记录", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftInputField(value = kw, onValueChange = { kw = it }, placeholder = "输入关键词或发送人…")
                    if (hits.isEmpty()) {
                        Text("没有找到匹配的聊天记录", fontSize = 12.5.sp, color = InkTertiary)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            hits.takeLast(6).forEach { m ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(CanvasPorcelain)
                                        .padding(9.dp)
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(m.senderName, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                                        Text(m.timeText, fontSize = 10.sp, color = InkTertiary)
                                    }
                                    Text(formatLastMessagePreview(m.content), fontSize = 12.5.sp, color = InkSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { SoftPillButton(text = "关闭", height = 36.dp, onClick = { showSearchHistoryDialog = false }) }
        )
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("确认清空聊天记录？", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = { Text("清空后将删除该会话中的历史消息，无法恢复。", fontSize = 13.sp, color = InkSecondary) },
            confirmButton = {
                SoftPillButton(text = "确认清空", containerColor = CoralPrimary, height = 36.dp, onClick = {
                    scope.launch { repo.clearChatMessages(room.id) }
                    showClearConfirmDialog = false
                })
            },
            dismissButton = { TextButton(onClick = { showClearConfirmDialog = false }) { Text("取消", color = InkSecondary) } }
        )
    }
}

@Composable
private fun LocationPickerDialog(
    onDismiss: () -> Unit,
    onConfirm: (label: String, latLng: LatLng) -> Unit
) {
    val context = LocalContext.current
    val initialLoc = remember {
        LocationHelper.getBestKnownLocation(context) ?: LatLng(34.2150, 108.9658)
    }
    var pickedLatLng by remember { mutableStateOf(initialLoc) }
    var locationLabel by remember { mutableStateOf(if (LocationHelper.hasLocationPermission(context)) "我的当前位置" else "标记位置") }
    var cameraMoveToken by remember { mutableIntStateOf(0) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize(), color = SurfaceWhite) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("取消", fontSize = 15.sp, color = InkSecondary, modifier = Modifier.clickable(onClick = onDismiss))
                    Text("发送位置", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                    SoftPillButton(
                        text = "发送",
                        containerColor = MintAccent,
                        height = 34.dp,
                        onClick = { onConfirm(locationLabel.ifBlank { "分享位置" }, pickedLatLng) }
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    TencentMapComposeView(
                        pins = listOf(
                            MapPinItem(
                                id = "picked_loc",
                                title = locationLabel.ifBlank { "选中位置" },
                                lat = pickedLatLng.latitude,
                                lng = pickedLatLng.longitude
                            )
                        ),
                        selectedPinId = "picked_loc",
                        onPinSelected = {},
                        cameraTarget = pickedLatLng to 15.5f,
                        cameraMoveToken = cameraMoveToken,
                        showMyLocationDot = LocationHelper.hasLocationPermission(context),
                        onMyLocationChanged = { live ->
                            pickedLatLng = live
                        },
                        defaultCenter = pickedLatLng,
                        defaultZoom = 15.2f
                    )

                    Surface(
                        shape = CircleShape,
                        color = SurfaceWhite,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp)
                            .size(44.dp)
                            .clickable {
                                LocationHelper.getBestKnownLocation(context)?.let {
                                    pickedLatLng = it
                                    locationLabel = "我的当前位置"
                                    cameraMoveToken++
                                }
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.MyLocation, contentDescription = "定位", tint = MintAccent, modifier = Modifier.size(20.dp))
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceWhite)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "坐标：${String.format(Locale.US, "%.5f", pickedLatLng.latitude)}, ${String.format(Locale.US, "%.5f", pickedLatLng.longitude)}",
                        fontSize = 11.5.sp,
                        color = InkTertiary
                    )
                    SoftInputField(
                        value = locationLabel,
                        onValueChange = { locationLabel = it },
                        placeholder = "输入位置备注（如：我在地铁口等你）"
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatAttachTile(
    icon: ImageVector,
    label: String,
    bg: Color,
    tint: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 11.5.sp, color = InkSecondary, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun DetailActionRow(
    icon: ImageVector,
    title: String,
    trailing: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, fontSize = 14.5.sp, color = InkPrimary, modifier = Modifier.weight(1f))
        Text(trailing, fontSize = 12.5.sp, color = InkTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = InkTertiary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun DetailSwitchRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, fontSize = 14.5.sp, color = InkPrimary, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun CreateGroupDialog(
    candidates: List<BackendUser>,
    onDismiss: () -> Unit,
    onCreate: (String, List<BackendUser>) -> Unit
) {
    var groupName by remember { mutableStateOf("") }
    val selectedIds = remember { mutableStateListOf<String>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceWhite,
        shape = RoundedCornerShape(24.dp),
        title = { Text("发起多人旅行群聊", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftInputField(value = groupName, onValueChange = { groupName = it }, placeholder = "群聊名称（如 周末出游小分队）")
                Text("选择邀请的旅友（已选 ${selectedIds.size} 人）", fontSize = 12.sp, color = InkSecondary)
                candidates.forEach { u ->
                    val checked = u.id in selectedIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (checked) CoralSoft.copy(alpha = 0.5f) else CanvasPorcelain)
                            .clickable { if (checked) selectedIds.remove(u.id) else selectedIds.add(u.id) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SoftAvatar(name = u.nickname, tintColor = memberAvatarTint(u.colorIndex), size = 30.dp)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(u.nickname, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                                Text("${u.homeCity} · @${u.username}", fontSize = 11.sp, color = InkSecondary)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (checked) CoralPrimary else SurfaceWhite)
                                .border(1.2.dp, if (checked) CoralPrimary else HairlineBorder, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (checked) Icon(Icons.Rounded.Check, contentDescription = null, tint = SurfaceWhite, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            SoftPillButton(
                text = "立即建群",
                height = 38.dp,
                enabled = selectedIds.isNotEmpty(),
                onClick = {
                    val picked = candidates.filter { it.id in selectedIds }
                    onCreate(groupName.ifBlank { "${picked.first().nickname}等人的旅行群" }, picked)
                }
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = InkSecondary) }
        }
    )
}

@Composable
private fun RoundedSquareAvatar(
    name: String,
    colorIdx: Int,
    size: Dp,
    online: Boolean = false
) {
    val tint = memberAvatarTint(kotlin.math.abs(colorIdx))
    val ch = name.trim().firstOrNull()?.uppercase() ?: "W"
    Box(modifier = Modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(14.dp))
                .background(tint),
            contentAlignment = Alignment.Center
        ) {
            Text(ch, fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.Bold, color = InkPrimary)
        }
        if (online) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(MintAccent)
                    .border(1.5.dp, SurfaceWhite, CircleShape)
            )
        }
    }
}

@Composable
private fun WeChatGroupAvatarGrid(
    members: List<BackendUser>,
    size: Dp
) {
    val cells = members.take(4)
    val cellSize = (size - 6.dp) / 2
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceSubtle)
            .padding(2.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                cells.getOrNull(0)?.let { MiniGridCell(it, cellSize) }
                cells.getOrNull(1)?.let { MiniGridCell(it, cellSize) }
            }
            if (cells.size > 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    cells.getOrNull(2)?.let { MiniGridCell(it, cellSize) }
                    cells.getOrNull(3)?.let { MiniGridCell(it, cellSize) }
                }
            }
        }
    }
}

@Composable
private fun MiniGridCell(user: BackendUser, size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(4.dp))
            .background(memberAvatarTint(user.colorIndex)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = user.nickname.firstOrNull()?.toString() ?: "W",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = InkPrimary
        )
    }
}

private suspend fun copyChatImageToInternal(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        val target = File(context.filesDir, "chat_img_${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        if (target.exists() && target.length() > 0) target.absolutePath else null
    }.getOrNull()
}
