package com.wanderpop.app.feature.profile

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tencent.tencentmap.mapsdk.maps.model.LatLng
import com.wanderpop.app.core.location.LocationHelper
import com.wanderpop.app.core.map.TencentMapComposeView
import com.wanderpop.app.core.map.MapPinItem
import com.wanderpop.app.data.model.FootprintCity
import com.wanderpop.app.data.model.UserProfileState
import com.wanderpop.app.data.repo.WanderPopRepository
import com.wanderpop.app.ui.components.SoftAvatar
import com.wanderpop.app.ui.components.SoftCard
import com.wanderpop.app.ui.components.SoftFilterChip
import com.wanderpop.app.ui.components.SoftInputField
import com.wanderpop.app.ui.components.SoftPillButton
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

private val ALL_TASTE_TAGS = listOf(
    "必逛街区", "宝藏小店", "美食小巷", "拍照机位",
    "咖啡探店", "自驾公路", "海岛放空", "胶片手账"
)

/**
 * 正式消费级「我的」个人中心：
 * - 无任何开发者调试痕迹（无后端状态徽章、无大模型手动配置、无后台全部用户管理）
 * - 顶部清爽个人资料 + 单行 4 项核心入口：关注 · 点赞 · 收藏 · 足迹
 * - 分组设置：位置权限、旅行偏好标签、消息与隐私、账号与安全（标准登录/注册）、关于
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    repo: WanderPopRepository,
    onOpenUserProfile: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val profile by repo.userProfile.collectAsState()
    val backendUsers by repo.backendUsers.collectAsState()
    val followedAuthors by repo.followedAuthors.collectAsState()
    val footprints by repo.footprints.collectAsState()
    val plazaPins by repo.plazaPins.collectAsState()

    val likedPins = remember(plazaPins) { plazaPins.filter { it.isLiked } }
    val bookmarkedPins = remember(plazaPins) { plazaPins.filter { it.isBookmarked } }

    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var showTagsDialog by remember { mutableStateOf(false) }
    var showFootprintMapModal by remember { mutableStateOf(false) }
    var showAddFootprintDialog by remember { mutableStateOf(false) }
    var selectedFootprint by remember { mutableStateOf<FootprintCity?>(null) }
    var showFriendsDialog by remember { mutableStateOf(false) }
    var showLikesDialog by remember { mutableStateOf(false) }
    var showBookmarksDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showLocationPermDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    var notifyChat by remember { mutableStateOf(true) }
    var publicProfile by remember { mutableStateOf(true) }
    var showHomeCity by remember { mutableStateOf(true) }

    var locationGranted by remember { mutableStateOf(LocationHelper.hasLocationPermission(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                locationGranted = LocationHelper.hasLocationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val locationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        locationGranted = grants.values.any { it } || LocationHelper.hasLocationPermission(context)
    }

    val avatarPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val savedPath = copyAvatarToInternalStorage(context, uri)
                if (savedPath != null) {
                    repo.updateUserProfile(profile.copy(avatarUri = savedPath))
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasPorcelain),
        contentPadding = PaddingValues(bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. 顶部个人头部区域
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFFFFEFEA), Color(0xFFFAF6F1), CanvasPorcelain)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("我的", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                        TopCircleIconBtn(Icons.Rounded.Settings, "账号与安全") { showAccountDialog = true }
                    }

                    Spacer(Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        UserAvatarView(
                            profile = profile,
                            size = 66.dp,
                            showEditBadge = true,
                            onClick = { showEditProfileDialog = true }
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { showEditProfileDialog = true }
                        ) {
                            Text(profile.nickname, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "IP 属地：${profile.homeCity}  ·  ID: ${profile.username}",
                                fontSize = 11.5.sp,
                                color = InkTertiary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = profile.bio.ifBlank { "点击填写你的旅行个性签名" },
                                fontSize = 12.5.sp,
                                color = InkSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(0.8.dp, HairlineBorder),
                            modifier = Modifier.clickable { showEditProfileDialog = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(13.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("编辑", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = InkPrimary)
                            }
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    // 精简单行 4 项核心入口：关注 / 点赞 / 收藏 / 足迹
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        MinimalStatColumn("${followedAuthors.size}", "关注") { showFriendsDialog = true }
                        MinimalStatColumn("${likedPins.size}", "点赞") { showLikesDialog = true }
                        MinimalStatColumn("${bookmarkedPins.size}", "收藏") { showBookmarksDialog = true }
                        MinimalStatColumn("${footprints.size}", "足迹") { showFootprintMapModal = true }
                    }
                }
            }
        }

        // 2. 分组设置卡片 1：个人偏好与权限
        item {
            GroupedSettingsCard(modifier = Modifier.padding(horizontal = 18.dp)) {
                SettingsRowItem(
                    icon = Icons.Rounded.MyLocation,
                    iconBg = if (locationGranted) MintSoft else CoralSoft,
                    iconTint = if (locationGranted) MintAccent else CoralPrimary,
                    title = "位置权限与定位",
                    trailingText = if (locationGranted) "已开启" else "未开启 · 去设置",
                    onClick = { showLocationPermDialog = true }
                )
                SettingsDivider()
                SettingsRowItem(
                    icon = Icons.AutoMirrored.Rounded.Label,
                    iconBg = AmberSoft,
                    iconTint = AmberAccent,
                    title = "旅行偏好标签",
                    trailingText = profile.tasteTags.take(2).joinToString(" · ").ifBlank { "未设置" },
                    onClick = { showTagsDialog = true }
                )
                SettingsDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.Notifications,
                    iconBg = SkySoft,
                    iconTint = SkyAccent,
                    title = "消息提醒与隐私",
                    trailingText = if (publicProfile) "主页公开" else "仅好友可见",
                    onClick = { showPrivacyDialog = true }
                )
            }
        }

        // 3. 分组设置卡片 2：账号与关于
        item {
            GroupedSettingsCard(modifier = Modifier.padding(horizontal = 18.dp)) {
                SettingsRowItem(
                    icon = Icons.Rounded.ManageAccounts,
                    iconBg = PeriwinkleSoft,
                    iconTint = PeriwinkleAccent,
                    title = "账号与安全",
                    trailingText = "@${profile.username}",
                    onClick = { showAccountDialog = true }
                )
                SettingsDivider()
                SettingsRowItem(
                    icon = Icons.Rounded.Info,
                    iconBg = SurfaceSubtle,
                    iconTint = InkSecondary,
                    title = "关于 WanderPop",
                    trailingText = "v2.0",
                    onClick = { showAboutDialog = true }
                )
            }
        }
    }

    // ---------- 弹窗 1：编辑个人资料与相册换头像 ----------
    if (showEditProfileDialog) {
        var nickname by remember(profile) { mutableStateOf(profile.nickname) }
        var homeCity by remember(profile) { mutableStateOf(profile.homeCity) }
        var bio by remember(profile) { mutableStateOf(profile.bio) }
        var colorIdx by remember(profile) { mutableIntStateOf(profile.avatarColorIndex) }

        AlertDialog(
            onDismissRequest = { showEditProfileDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("编辑个人资料", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        UserAvatarView(
                            profile = profile.copy(nickname = nickname.ifBlank { profile.nickname }, avatarColorIndex = colorIdx),
                            size = 56.dp,
                            showEditBadge = false,
                            onClick = { avatarPickerLauncher.launch("image/*") }
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SoftPillButton(
                                text = "从相册选头像",
                                icon = Icons.Rounded.CameraAlt,
                                containerColor = CoralSoft,
                                contentColor = CoralPrimary,
                                height = 34.dp,
                                onClick = { avatarPickerLauncher.launch("image/*") }
                            )
                            if (profile.avatarUri != null) {
                                Text(
                                    text = "恢复默认头像",
                                    fontSize = 11.sp,
                                    color = InkSecondary,
                                    modifier = Modifier.clickable {
                                        repo.updateUserProfile(profile.copy(avatarUri = null))
                                    }
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        (0..4).forEach { idx ->
                            val tint = memberAvatarTint(idx)
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(tint)
                                    .border(
                                        width = if (colorIdx == idx) 2.2.dp else 0.8.dp,
                                        color = if (colorIdx == idx) InkPrimary else HairlineBorder,
                                        shape = CircleShape
                                    )
                                    .clickable { colorIdx = idx },
                                contentAlignment = Alignment.Center
                            ) {
                                if (colorIdx == idx) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    SoftInputField(value = nickname, onValueChange = { nickname = it }, placeholder = "你的昵称")
                    SoftInputField(value = homeCity, onValueChange = { homeCity = it }, placeholder = "常驻城市")
                    SoftInputField(value = bio, onValueChange = { bio = it }, placeholder = "一句话旅行签名", singleLine = false, minLines = 2)
                }
            },
            confirmButton = {
                SoftPillButton(text = "保存", height = 38.dp, onClick = {
                    val updated = profile.copy(
                        nickname = nickname.trim().ifBlank { profile.nickname },
                        homeCity = homeCity.trim().ifBlank { "西安" },
                        bio = bio.trim().ifBlank { "记录每一次和朋友的出发" },
                        avatarColorIndex = colorIdx
                    )
                    scope.launch { repo.syncProfileToBackend(updated) }
                    showEditProfileDialog = false
                })
            },
            dismissButton = { TextButton(onClick = { showEditProfileDialog = false }) { Text("取消", color = InkSecondary) } }
        )
    }

    // ---------- 弹窗 2：标准消费级账号与安全（登录 / 注册，不暴露全平台用户列表） ----------
    if (showAccountDialog) {
        var modeRegister by remember { mutableStateOf(false) }
        var usernameInput by remember { mutableStateOf("") }
        var passwordInput by remember { mutableStateOf("") }
        var nicknameInput by remember { mutableStateOf("") }
        var statusMsg by remember { mutableStateOf<String?>(null) }
        var isError by remember { mutableStateOf(false) }
        var loading by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAccountDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("账号与安全", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CanvasPorcelain)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SoftAvatar(name = profile.nickname, tintColor = memberAvatarTint(profile.avatarColorIndex), size = 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("当前登录：${profile.nickname}", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                            Text("账号 ID：@${profile.username}", fontSize = 11.5.sp, color = InkSecondary)
                        }
                    }

                    HorizontalDivider(color = HairlineBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (modeRegister) "注册新账号" else "切换账号登录",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = InkPrimary
                        )
                        Text(
                            text = if (modeRegister) "已有账号？去登录" else "注册新账号",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = CoralPrimary,
                            modifier = Modifier.clickable {
                                modeRegister = !modeRegister
                                statusMsg = null
                            }
                        )
                    }

                    SoftInputField(value = usernameInput, onValueChange = { usernameInput = it }, placeholder = "请输入用户名")
                    if (modeRegister) {
                        SoftInputField(value = nicknameInput, onValueChange = { nicknameInput = it }, placeholder = "请输入昵称")
                    }
                    SoftInputField(value = passwordInput, onValueChange = { passwordInput = it }, placeholder = "请输入密码（至少 6 位）")

                    if (statusMsg != null) {
                        Text(
                            text = statusMsg!!,
                            fontSize = 12.sp,
                            color = if (isError) CoralPrimary else MintAccent,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            },
            confirmButton = {
                SoftPillButton(
                    text = if (loading) "处理中…" else if (modeRegister) "注册并登录" else "登录",
                    height = 38.dp,
                    enabled = !loading && usernameInput.isNotBlank() && passwordInput.length >= 6,
                    onClick = {
                        loading = true
                        statusMsg = null
                        scope.launch {
                            val res = if (modeRegister) {
                                repo.registerBackendAccount(usernameInput, passwordInput, nicknameInput.ifBlank { usernameInput })
                            } else {
                                repo.loginBackendAccount(usernameInput, passwordInput)
                            }
                            loading = false
                            res.fold(
                                onSuccess = {
                                    isError = false
                                    statusMsg = "欢迎回来，${it.nickname}"
                                    usernameInput = ""
                                    passwordInput = ""
                                    nicknameInput = ""
                                },
                                onFailure = {
                                    isError = true
                                    statusMsg = it.message ?: "请检查用户名或密码"
                                }
                            )
                        }
                    }
                )
            },
            dismissButton = { TextButton(onClick = { showAccountDialog = false }) { Text("关闭", color = InkSecondary) } }
        )
    }

    // ---------- 弹窗 3：全屏足迹地图 ----------
    if (showFootprintMapModal) {
        Dialog(
            onDismissRequest = { showFootprintMapModal = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = CanvasPorcelain) {
                Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "关闭",
                                tint = InkPrimary,
                                modifier = Modifier.size(24.dp).clickable { showFootprintMapModal = false }
                            )
                            Spacer(Modifier.width(12.dp))
                            Text("我的足迹地图 (${footprints.size}城)", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                        }
                        SoftPillButton(
                            text = "点亮城市",
                            icon = Icons.Rounded.Add,
                            containerColor = CoralSoft,
                            contentColor = CoralPrimary,
                            height = 32.dp,
                            onClick = { showAddFootprintDialog = true }
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp)
                            .padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .border(0.8.dp, HairlineBorder, RoundedCornerShape(22.dp))
                    ) {
                        val fpPins = remember(footprints) {
                            footprints.map {
                                MapPinItem(id = it.cityName, title = "${it.cityName} (${it.visitCount}次)", lat = it.lat, lng = it.lng)
                            }
                        }
                        TencentMapComposeView(
                            pins = fpPins,
                            selectedPinId = selectedFootprint?.cityName,
                            onPinSelected = { pinId -> selectedFootprint = footprints.firstOrNull { it.cityName == pinId } },
                            drawRoutePolyline = true,
                            defaultCenter = LatLng(31.5, 106.0),
                            defaultZoom = 3.8f
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(footprints.size, key = { footprints[it].cityName }) { idx ->
                            val city = footprints[idx]
                            SoftCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 16.dp,
                                elevation = 1.dp,
                                onClick = { selectedFootprint = city },
                                contentPadding = PaddingValues(13.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(CoralSoft),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Place, contentDescription = null, tint = CoralPrimary, modifier = Modifier.size(18.dp))
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${city.cityName} · 到访 ${city.visitCount} 次", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                                        Text("同去好友：${city.friendsAlsoVisited.joinToString("、") { it.first }}", fontSize = 12.sp, color = InkSecondary)
                                    }
                                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = InkTertiary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---------- 弹窗 4：旅行偏好标签 ----------
    if (showTagsDialog) {
        AlertDialog(
            onDismissRequest = { showTagsDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("旅行偏好标签", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ALL_TASTE_TAGS.forEach { tag ->
                        val active = tag in profile.tasteTags
                        TonalBadge(
                            text = tag,
                            backgroundColor = if (active) CoralSoft else SurfaceSubtle,
                            textColor = if (active) CoralPrimary else InkSecondary,
                            icon = if (active) Icons.Rounded.Check else null,
                            modifier = Modifier.clickable { repo.toggleTasteTag(tag) }
                        )
                    }
                }
            },
            confirmButton = { SoftPillButton(text = "完成", height = 36.dp, onClick = { showTagsDialog = false }) }
        )
    }

    // ---------- 弹窗 5：点亮新城市 ----------
    if (showAddFootprintDialog) {
        var cityInput by remember { mutableStateOf("") }
        val quickCities = WanderPopRepository.cityCoordsMap.keys.toList()
        AlertDialog(
            onDismissRequest = { showAddFootprintDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("点亮城市足迹", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoftInputField(value = cityInput, onValueChange = { cityInput = it }, placeholder = "输入或点选去过的城市")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        quickCities.forEach { c ->
                            SoftFilterChip(text = c, selected = cityInput == c, onClick = { cityInput = c })
                        }
                    }
                }
            },
            confirmButton = {
                SoftPillButton(
                    text = "点亮",
                    height = 38.dp,
                    enabled = cityInput.isNotBlank(),
                    onClick = {
                        val c = cityInput.trim()
                        val coord = WanderPopRepository.cityCoordsMap[c] ?: (34.2128 to 108.9642)
                        repo.addOrIncrementFootprint(c, coord.first, coord.second)
                        showAddFootprintDialog = false
                    }
                )
            },
            dismissButton = { TextButton(onClick = { showAddFootprintDialog = false }) { Text("取消", color = InkSecondary) } }
        )
    }

    // ---------- 弹窗 6：单个城市足迹编辑 ----------
    if (selectedFootprint != null) {
        val city = selectedFootprint!!
        AlertDialog(
            onDismissRequest = { selectedFootprint = null },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("${city.cityName} · 到访 ${city.visitCount} 次", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = { Text("同去好友：${city.friendsAlsoVisited.joinToString("、") { it.first }}", fontSize = 13.sp, color = InkSecondary) },
            confirmButton = {
                SoftPillButton(text = "+1 次到访", height = 38.dp, onClick = {
                    repo.addOrIncrementFootprint(city.cityName, city.lat, city.lng)
                    selectedFootprint = null
                })
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        repo.removeFootprint(city.cityName)
                        selectedFootprint = null
                    }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = CoralPrimary, modifier = Modifier.size(16.dp))
                        Text("移除", color = CoralPrimary)
                    }
                    TextButton(onClick = { selectedFootprint = null }) { Text("关闭", color = InkSecondary) }
                }
            }
        )
    }

    // ---------- 弹窗 7：我的关注 ----------
    if (showFriendsDialog) {
        val travelers = remember(backendUsers, followedAuthors) {
            (backendUsers.map { it.nickname } + followedAuthors).distinct().filter { it != profile.nickname }
        }
        AlertDialog(
            onDismissRequest = { showFriendsDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("我的关注 (${followedAuthors.size})", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    travelers.forEachIndexed { idx, author ->
                        val isFollowed = author in followedAuthors
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable {
                                    showFriendsDialog = false
                                    onOpenUserProfile(author)
                                }
                            ) {
                                SoftAvatar(name = author, tintColor = memberAvatarTint(idx), size = 32.dp, online = true)
                                Spacer(Modifier.width(10.dp))
                                Text(author, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                            }
                            TonalBadge(
                                text = if (isFollowed) "已关注" else "关注",
                                backgroundColor = if (isFollowed) SurfaceSubtle else CoralSoft,
                                textColor = if (isFollowed) InkSecondary else CoralPrimary,
                                icon = if (isFollowed) Icons.Rounded.Check else Icons.Rounded.PersonAdd,
                                modifier = Modifier.clickable { repo.toggleFollowAuthor(author) }
                            )
                        }
                    }
                }
            },
            confirmButton = { SoftPillButton(text = "完成", height = 36.dp, onClick = { showFriendsDialog = false }) }
        )
    }

    // ---------- 弹窗 8：我赞过的动态 ----------
    if (showLikesDialog) {
        AlertDialog(
            onDismissRequest = { showLikesDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("我赞过的动态 (${likedPins.size})", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                if (likedPins.isEmpty()) {
                    Text("还没有赞过的动态，去首页探索地图点亮小红心吧。", fontSize = 13.sp, color = InkSecondary)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        likedPins.forEach { pin ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(pin.cardBgHex))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pin.tripTitle, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                                    Text("@${pin.authorName} · ${pin.addressHint}", fontSize = 11.sp, color = InkSecondary)
                                }
                                TextButton(onClick = { repo.togglePlazaLike(pin.id) }) {
                                    Text("取消赞", fontSize = 12.sp, color = CoralPrimary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { SoftPillButton(text = "关闭", height = 36.dp, onClick = { showLikesDialog = false }) }
        )
    }

    // ---------- 弹窗 9：我的收藏 ----------
    if (showBookmarksDialog) {
        AlertDialog(
            onDismissRequest = { showBookmarksDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("我收藏的动态 (${bookmarkedPins.size})", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                if (bookmarkedPins.isEmpty()) {
                    Text("在首页探索地图点击任意帖子卡片并收藏，就会保存在这里。", fontSize = 13.sp, color = InkSecondary)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        bookmarkedPins.forEach { pin ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(pin.cardBgHex))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pin.shortTitle, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                                    Text(pin.addressHint, fontSize = 11.sp, color = InkSecondary)
                                }
                                TextButton(onClick = { repo.togglePlazaBookmark(pin.id) }) {
                                    Text("取消", fontSize = 12.sp, color = CoralPrimary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { SoftPillButton(text = "关闭", height = 36.dp, onClick = { showBookmarksDialog = false }) }
        )
    }

    // ---------- 弹窗 10：消息提醒与隐私 ----------
    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("消息提醒与隐私", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SwitchSettingRow("群聊与私聊消息提醒", notifyChat) { notifyChat = it }
                    SwitchSettingRow("广场公开我的打卡动态", publicProfile) { publicProfile = it }
                    SwitchSettingRow("主页展示 IP 属地", showHomeCity) { showHomeCity = it }
                }
            },
            confirmButton = { SoftPillButton(text = "完成", height = 36.dp, onClick = { showPrivacyDialog = false }) }
        )
    }

    // ---------- 弹窗 11：位置权限管理 ----------
    if (showLocationPermDialog) {
        AlertDialog(
            onDismissRequest = { showLocationPermDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("位置权限与实时定位", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TonalBadge(
                        text = if (locationGranted) "定位权限已开启" else "尚未开启定位权限",
                        backgroundColor = if (locationGranted) MintSoft else CoralSoft,
                        textColor = if (locationGranted) MintAccent else CoralPrimary
                    )
                    Text(
                        text = if (locationGranted) {
                            "已在探索地图中启用实时位置蓝点，点击右下角定位按钮即可一键回到你的当前位置。"
                        } else {
                            "开启位置权限后，可在探索地图一键定位当前位置，并在发动态或聊天发位置时更精准。"
                        },
                        fontSize = 13.sp,
                        color = InkSecondary,
                        lineHeight = 19.sp
                    )
                    if (!locationGranted) {
                        SoftPillButton(
                            text = "立即开启位置权限",
                            icon = Icons.Rounded.MyLocation,
                            containerColor = CoralPrimary,
                            height = 40.dp,
                            onClick = { locationPermLauncher.launch(LocationHelper.LOCATION_PERMISSIONS) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    SoftPillButton(
                        text = "去系统设置管理权限",
                        icon = Icons.Rounded.Settings,
                        containerColor = SurfaceSubtle,
                        contentColor = InkPrimary,
                        height = 38.dp,
                        onClick = { LocationHelper.openAppSettings(context) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showLocationPermDialog = false }) { Text("关闭", color = InkSecondary) } }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(24.dp),
            title = { Text("关于 WanderPop", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary) },
            text = { Text("WanderPop v2.0\n与朋友一起发现宝藏街区、共创多人行程、记录每一程共同足迹。", fontSize = 13.sp, color = InkSecondary, lineHeight = 20.sp) },
            confirmButton = { SoftPillButton(text = "知道了", height = 36.dp, onClick = { showAboutDialog = false }) }
        )
    }
}

@Composable
private fun TopCircleIconBtn(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = SurfaceWhite.copy(alpha = 0.92f),
        border = BorderStroke(0.6.dp, HairlineBorder),
        shadowElevation = 2.dp
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = desc, tint = InkPrimary, modifier = Modifier.size(19.dp))
        }
    }
}

@Composable
private fun MinimalStatColumn(value: String, label: String, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 11.5.sp, color = InkSecondary)
    }
}

@Composable
private fun GroupedSettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = SurfaceWhite,
        shadowElevation = 2.dp,
        border = BorderStroke(0.6.dp, HairlineBorder)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun SettingsRowItem(
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    title: String,
    trailingText: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = InkPrimary, modifier = Modifier.weight(1f))
        Text(trailingText, fontSize = 12.sp, color = InkTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = InkTertiary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        color = HairlineBorder.copy(alpha = 0.75f),
        thickness = 0.6.dp,
        modifier = Modifier.padding(start = 60.dp, end = 16.dp)
    )
}

@Composable
private fun SwitchSettingRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 13.5.sp, color = InkPrimary)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun UserAvatarView(
    profile: UserProfileState,
    size: Dp,
    showEditBadge: Boolean,
    onClick: () -> Unit
) {
    val avatarBitmap: ImageBitmap? = remember(profile.avatarUri) {
        val path = profile.avatarUri ?: return@remember null
        runCatching {
            val file = File(path)
            if (!file.exists()) return@runCatching null
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
        }.getOrNull()
    }

    Box(
        modifier = Modifier
            .size(size)
            .clickable(onClick = onClick)
    ) {
        if (avatarBitmap != null) {
            Image(
                bitmap = avatarBitmap,
                contentDescription = "用户头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .border(2.dp, SurfaceWhite, CircleShape)
            )
        } else {
            SoftAvatar(
                name = profile.nickname,
                tintColor = memberAvatarTint(profile.avatarColorIndex),
                size = size,
                online = !showEditBadge
            )
        }
        if (showEditBadge) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(CoralPrimary)
                    .border(1.8.dp, SurfaceWhite, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = "换头像", tint = SurfaceWhite, modifier = Modifier.size(12.dp))
            }
        }
    }
}

private suspend fun copyAvatarToInternalStorage(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        val target = File(context.filesDir, "user_avatar_${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        if (target.exists() && target.length() > 0) target.absolutePath else null
    }.getOrNull()
}
