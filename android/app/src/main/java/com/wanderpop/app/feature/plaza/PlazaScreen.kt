package com.wanderpop.app.feature.plaza

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tencent.tencentmap.mapsdk.maps.model.LatLng
import com.wanderpop.app.core.location.LocationHelper
import com.wanderpop.app.core.map.SpatialExploreMapView
import com.wanderpop.app.core.map.SpatialLayoutResult
import com.wanderpop.app.core.map.SpatialLodLevel
import com.wanderpop.app.core.map.coverDrawableForName
import com.wanderpop.app.data.model.PlazaMapPin
import com.wanderpop.app.data.model.SpotBucket
import com.wanderpop.app.data.repo.WanderPopRepository
import com.wanderpop.app.ui.components.SoftAvatar
import com.wanderpop.app.ui.components.SoftCard
import com.wanderpop.app.ui.components.SoftFilterChip
import com.wanderpop.app.ui.components.SoftPillButton
import com.wanderpop.app.ui.components.TonalBadge
import com.wanderpop.app.ui.components.WanderIcons
import com.wanderpop.app.ui.components.memberAvatarTint
import com.wanderpop.app.ui.components.visualStyle
import com.wanderpop.app.ui.theme.AmberAccent
import com.wanderpop.app.ui.theme.CanvasPorcelain
import com.wanderpop.app.ui.theme.CoralPrimary
import com.wanderpop.app.ui.theme.CoralSoft
import com.wanderpop.app.ui.theme.HairlineBorder
import com.wanderpop.app.ui.theme.InkPrimary
import com.wanderpop.app.ui.theme.InkSecondary
import com.wanderpop.app.ui.theme.InkTertiary
import com.wanderpop.app.ui.theme.MintAccent
import com.wanderpop.app.ui.theme.MintSoft
import com.wanderpop.app.ui.theme.SurfaceSubtle
import com.wanderpop.app.ui.theme.SurfaceWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val XIAN_DATANG_CENTER = LatLng(34.2155, 108.9648)
private const val XIAN_DATANG_ZOOM = 14.5f

private data class QuickRegionPreset(
    val label: String,
    val center: LatLng,
    val zoom: Float
)

private val REGION_PRESETS = listOf(
    QuickRegionPreset("全国总览", LatLng(30.2, 107.8), 4.6f),
    QuickRegionPreset("西安·商圈", LatLng(34.236, 108.956), 11.4f),
    QuickRegionPreset("大唐不夜城", LatLng(34.2155, 108.9648), 14.5f),
    QuickRegionPreset("不夜城微距", LatLng(34.2128, 108.9648), 16.4f),
    QuickRegionPreset("西安·钟楼", LatLng(34.2594, 108.9478), 14.2f),
    QuickRegionPreset("成都", LatLng(30.676, 104.095), 11.6f),
    QuickRegionPreset("大理", LatLng(25.808, 100.152), 11.6f),
    QuickRegionPreset("厦门", LatLng(24.440, 118.122), 12.2f),
    QuickRegionPreset("万宁", LatLng(18.645, 110.241), 12.0f)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlazaScreen(
    repo: WanderPopRepository,
    onForkedOpenTrip: (String) -> Unit,
    onOpenUserProfile: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val spotBuckets by repo.spotBuckets.collectAsState()
    val followedAuthors by repo.followedAuthors.collectAsState()
    val scope = rememberCoroutineScope()

    val tags = listOf("全部", "必逛街区", "宝藏小店", "美食小巷", "拍照机位", "景点打卡", "随手拍")
    var selectedTag by remember { mutableStateOf("全部") }
    var searchQuery by remember { mutableStateOf("") }
    var isCardFeedMode by remember { mutableStateOf(false) }
    var activeSpotId by remember { mutableStateOf<String?>(null) }
    var activePostId by remember { mutableStateOf<String?>(null) }
    var showPublishSheet by remember { mutableStateOf(false) }
    var publishTargetSpot by remember { mutableStateOf<SpotBucket?>(null) }
    var showRegionSwitcher by remember { mutableStateOf(false) }

    // 空间引擎实时视口状态（动态更新顶部区域名称）
    var viewportAreaLabel by remember { mutableStateOf("大唐不夜城") }
    var currentLod by remember { mutableStateOf(SpatialLodLevel.STREET) }

    // 真实位置权限与实时 GPS 定位状态
    var hasLocationPerm by remember { mutableStateOf(LocationHelper.hasLocationPermission(context)) }
    var liveUserLocation by remember { mutableStateOf<LatLng?>(null) }
    var cameraTarget by remember { mutableStateOf<Pair<LatLng, Float>?>(null) }
    var cameraMoveToken by remember { mutableIntStateOf(0) }
    var locationNotice by remember { mutableStateOf<String?>(null) }
    var needGoSystemSettings by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasLocationPerm = LocationHelper.hasLocationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(locationNotice) {
        if (locationNotice != null && !needGoSystemSettings) {
            delay(3000)
            locationNotice = null
        }
    }

    fun moveToRealUserLocation() {
        val loc = liveUserLocation ?: LocationHelper.getBestKnownLocation(context)
        if (loc != null) {
            cameraTarget = loc to 15.6f
            cameraMoveToken++
            needGoSystemSettings = false
            locationNotice = "已定位到你的当前位置"
        } else {
            needGoSystemSettings = false
            locationNotice = "已开启定位蓝点，正在获取卫星/网络位置…"
        }
    }

    val locationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants.values.any { it } || LocationHelper.hasLocationPermission(context)
        hasLocationPerm = granted
        if (granted) {
            moveToRealUserLocation()
        } else {
            needGoSystemSettings = true
            locationNotice = "未开启位置权限，无法定位到你的当前位置"
        }
    }

    // 过滤地点桶与桶内帖子
    val filteredBuckets = remember(spotBuckets, selectedTag, searchQuery) {
        val q = searchQuery.trim()
        spotBuckets.mapNotNull { bucket ->
            val matchingPosts = bucket.posts.filter { pin ->
                val tagOk = selectedTag == "全部" || pin.styleTag == selectedTag || bucket.category == selectedTag
                val queryOk = q.isEmpty() ||
                    bucket.cityName.contains(q, ignoreCase = true) ||
                    bucket.districtName.contains(q, ignoreCase = true) ||
                    bucket.shortName.contains(q, ignoreCase = true) ||
                    bucket.name.contains(q, ignoreCase = true) ||
                    pin.tripTitle.contains(q, ignoreCase = true) ||
                    pin.addressHint.contains(q, ignoreCase = true) ||
                    pin.highlightNote.contains(q, ignoreCase = true) ||
                    pin.authorName.contains(q, ignoreCase = true)
                tagOk && queryOk
            }
            if (matchingPosts.isEmpty()) null else bucket.copy(posts = matchingPosts)
        }
    }
    val filteredPins = remember(filteredBuckets) { filteredBuckets.flatMap { it.posts } }
    val activeSpot = remember(filteredBuckets, spotBuckets, activeSpotId) {
        filteredBuckets.firstOrNull { it.id == activeSpotId }
            ?: spotBuckets.firstOrNull { it.id == activeSpotId }
    }
    val activePin = remember(activeSpot, activePostId) {
        activeSpot?.posts?.firstOrNull { it.id == activePostId } ?: activeSpot?.topPost
    }

    Box(modifier = Modifier.fillMaxSize().background(CanvasPorcelain)) {
        if (!isCardFeedMode) {
            SpatialExploreMapView(
                spots = filteredBuckets,
                followedAuthors = followedAuthors,
                selectedSpotId = activeSpotId,
                onSpotSelected = { spot ->
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    showRegionSwitcher = false
                    activeSpotId = spot.id
                    activePostId = spot.topPost?.id
                },
                onViewportChanged = { layout: SpatialLayoutResult, _ ->
                    viewportAreaLabel = layout.areaLabel
                    currentLod = layout.lodLevel
                },
                onMapClick = {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    showRegionSwitcher = false
                    activeSpotId = null
                    activePostId = null
                },
                cameraTarget = cameraTarget,
                cameraMoveToken = cameraMoveToken,
                showMyLocationDot = hasLocationPerm,
                onMyLocationChanged = { latLng -> liveUserLocation = latLng },
                defaultCenter = XIAN_DATANG_CENTER,
                defaultZoom = XIAN_DATANG_ZOOM,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(top = 114.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (filteredPins.isEmpty()) {
                    item {
                        SoftCard(modifier = Modifier.fillMaxWidth(), backgroundColor = SurfaceWhite) {
                            Text(
                                text = "在附近没有找到匹配「$searchQuery」的动态，换个关键词试试吧。",
                                fontSize = 13.sp,
                                color = InkSecondary
                            )
                        }
                    }
                }
                items(filteredPins, key = { it.id }) { pin ->
                    val siblingCount = spotBuckets.firstOrNull { it.id == pin.spotId }?.postCount ?: 1
                    PlazaListPostCard(
                        pin = pin,
                        spotPostCount = siblingCount,
                        onOpenDetail = {
                            activeSpotId = pin.spotId.ifBlank { null }
                            activePostId = pin.id
                        },
                        onToggleBookmark = {
                            repo.togglePlazaBookmark(pin.id)
                            scope.launch { repo.syncPlazaBookmarkToBackend(pin.id) }
                        }
                    )
                }
            }
        }

        // 顶部动态区域坐标胶囊 + 真可输入搜索栏 + 列表切换 + 分类筛选
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    color = SurfaceWhite.copy(alpha = 0.97f),
                    shadowElevation = 6.dp,
                    border = BorderStroke(0.8.dp, HairlineBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                showRegionSwitcher = !showRegionSwitcher
                            }
                        ) {
                            Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = CoralPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(2.dp))
                            Text(
                                text = viewportAreaLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = InkPrimary,
                                maxLines = 1
                            )
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "切换城市与视角",
                                tint = InkSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Spacer(Modifier.width(7.dp))
                        Box(modifier = Modifier.width(1.dp).height(14.dp).background(HairlineBorder))
                        Spacer(Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "搜城市、商圈、小店或机位…",
                                    fontSize = 12.5.sp,
                                    color = InkTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(color = InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                                cursorBrush = SolidColor(CoralPrimary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清空搜索",
                                tint = InkSecondary,
                                modifier = Modifier
                                    .size(17.dp)
                                    .clickable { searchQuery = "" }
                            )
                        } else {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = InkTertiary, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = SurfaceWhite.copy(alpha = 0.97f),
                    shadowElevation = 6.dp,
                    border = BorderStroke(0.8.dp, HairlineBorder)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clickable {
                                showRegionSwitcher = false
                                isCardFeedMode = !isCardFeedMode
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isCardFeedMode) Icons.Rounded.Map else Icons.AutoMirrored.Rounded.FormatListBulleted,
                            contentDescription = "切换地图或列表",
                            tint = InkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // 展开的城市/视角切换胶囊条（一键切换全国总览 / 同城商圈 / 街区微距 / 热门目的地）
            if (showRegionSwitcher && !isCardFeedMode) {
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(REGION_PRESETS) { preset ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = SurfaceWhite.copy(alpha = 0.97f),
                            shadowElevation = 4.dp,
                            border = BorderStroke(0.8.dp, CoralPrimary.copy(alpha = 0.3f)),
                            modifier = Modifier.clickable {
                                cameraTarget = preset.center to preset.zoom
                                cameraMoveToken++
                                showRegionSwitcher = false
                                activeSpotId = null
                                activePostId = null
                            }
                        ) {
                            Text(
                                text = preset.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = InkPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(tags) { tag ->
                    SoftFilterChip(
                        text = tag,
                        selected = selectedTag == tag,
                        onClick = {
                            selectedTag = tag
                            activeSpotId = null
                            activePostId = null
                        },
                        unselectedBg = SurfaceWhite.copy(alpha = 0.95f)
                    )
                }
            }

            // 定位状态提示条（含未授权时一键去系统设置）
            if (locationNotice != null) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceWhite.copy(alpha = 0.97f),
                    shadowElevation = 5.dp,
                    border = BorderStroke(0.8.dp, HairlineBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.MyLocation,
                            contentDescription = null,
                            tint = if (needGoSystemSettings) CoralPrimary else MintAccent,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(locationNotice!!, fontSize = 12.sp, color = InkPrimary, modifier = Modifier.weight(1f))
                        if (needGoSystemSettings) {
                            Text(
                                text = "去开启",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = CoralPrimary,
                                modifier = Modifier.clickable {
                                    LocationHelper.openAppSettings(context)
                                    locationNotice = null
                                    needGoSystemSettings = false
                                }
                            )
                        } else if (locationNotice!!.contains("当前位置")) {
                            Text(
                                text = "回大唐不夜城",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = CoralPrimary,
                                modifier = Modifier.clickable {
                                    cameraTarget = XIAN_DATANG_CENTER to XIAN_DATANG_ZOOM
                                    cameraMoveToken++
                                    locationNotice = null
                                }
                            )
                        }
                    }
                }
            }

            if (searchQuery.isNotBlank() && !isCardFeedMode) {
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (filteredBuckets.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = SurfaceWhite.copy(alpha = 0.96f),
                                shadowElevation = 4.dp
                            ) {
                                Text(
                                    text = "未找到「$searchQuery」相关地点或帖子",
                                    fontSize = 12.sp,
                                    color = InkSecondary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    } else {
                        items(filteredBuckets, key = { "res_${it.id}" }) { spot ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(spot.cardBgHex),
                                shadowElevation = 4.dp,
                                border = BorderStroke(0.9.dp, Color(spot.cardAccentHex).copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clickable {
                                            cameraTarget = LatLng(spot.lat, spot.lng) to 15.2f
                                            cameraMoveToken++
                                            activeSpotId = spot.id
                                            activePostId = spot.topPost?.id
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Place, contentDescription = null, tint = Color(spot.cardAccentHex), modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (spot.postCount > 1) "${spot.shortName} · ${spot.postCount}篇" else spot.shortName,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = InkPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 右下角浮动功能键（真实 GPS 定位按钮 + 发图文帖子按钮）
        if (!isCardFeedMode) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.End
            ) {
                Surface(
                    shape = CircleShape,
                    color = SurfaceWhite.copy(alpha = 0.97f),
                    shadowElevation = 6.dp,
                    border = BorderStroke(0.8.dp, HairlineBorder)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clickable {
                                activeSpotId = null
                                activePostId = null
                                if (LocationHelper.hasLocationPermission(context)) {
                                    hasLocationPerm = true
                                    moveToRealUserLocation()
                                } else {
                                    locationPermLauncher.launch(LocationHelper.LOCATION_PERMISSIONS)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = "定位到当前位置",
                            tint = if (hasLocationPerm) Color(0xFF2878DA) else InkPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = CoralPrimary,
                    shadowElevation = 8.dp
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clickable {
                                publishTargetSpot = null
                                showPublishSheet = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "发布新帖子",
                            tint = SurfaceWhite,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }

    // 同地多帖抽屉（点击地图上某张卡片或微圆点弹出，支持横向切换该地点下所有旅友的帖子）
    if (activeSpot != null && activePin != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val isFollowing = activePin.authorName in followedAuthors
        ModalBottomSheet(
            onDismissRequest = {
                activeSpotId = null
                activePostId = null
            },
            sheetState = sheetState,
            containerColor = SurfaceWhite,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            PostDetailSheetContent(
                spot = activeSpot,
                pin = activePin,
                onSelectPost = { target -> activePostId = target.id },
                onAddPostAtSpot = {
                    publishTargetSpot = activeSpot
                    activeSpotId = null
                    activePostId = null
                    showPublishSheet = true
                },
                isFollowing = isFollowing,
                onOpenAuthorProfile = {
                    activeSpotId = null
                    activePostId = null
                    onOpenUserProfile(activePin.authorName)
                },
                onToggleFollow = { repo.toggleFollowAuthor(activePin.authorName) },
                onToggleLike = {
                    repo.togglePlazaLike(activePin.id)
                    scope.launch { repo.syncPlazaLikeToBackend(activePin.id) }
                },
                onToggleBookmark = {
                    repo.togglePlazaBookmark(activePin.id)
                    scope.launch { repo.syncPlazaBookmarkToBackend(activePin.id) }
                },
                onSubmitComment = { text ->
                    repo.addPlazaComment(activePin.id, text)
                    scope.launch { repo.syncPlazaCommentToBackend(activePin.id, text) }
                },
                onFork = {
                    scope.launch {
                        val newId = repo.forkPlazaTrip(activePin)
                        activeSpotId = null
                        activePostId = null
                        onForkedOpenTrip(newId)
                    }
                }
            )
        }
    }

    // 朋友圈/小红书式全屏多图发帖页（1~9张图片 + AI 自动扫描 + 45m 自动归并同地多帖）
    if (showPublishSheet) {
        PublishPostComposerDialog(
            targetSpot = publishTargetSpot,
            onDismiss = {
                showPublishSheet = false
                publishTargetSpot = null
            },
            onPublish = { title, body, images, style, colorIdx ->
                val target = publishTargetSpot
                val created = repo.publishPlazaPost(
                    title = title,
                    bodyText = body,
                    imageSources = images,
                    styleTag = style,
                    cardThemeIdx = colorIdx,
                    customLat = target?.lat,
                    customLng = target?.lng,
                    targetSpotId = target?.id
                )
                showPublishSheet = false
                publishTargetSpot = null
                selectedTag = "全部"
                searchQuery = ""
                activeSpotId = created.spotId
                activePostId = created.id
                scope.launch { repo.enhancePostWithBackendAiScan(created.id) }
            }
        )
    }
}

/**
 * 同地多帖 + 小红书风格帖子详情页：
 * - 当同一地点存在多篇帖子（spot.posts.size > 1）时，顶部展示「共 N 篇打卡」横向作者翻看条，一键切换不同旅友视角
 * - 1~9 图可左右滑动轮播（带右上角「1/4」页码胶囊 + 底部圆点）
 * - 纯文字正文 + AI 自动扫描条件卡片（有具体位置/店铺时才展示「打卡推荐」+「加入我的行程」，没有则只展示用户原生文字）
 * - 底部复刻小红书互动栏：[✎ 说点什么...]  ♡ 点赞  ☆ 收藏  💬 评论
 */
@Composable
private fun PostDetailSheetContent(
    spot: SpotBucket,
    pin: PlazaMapPin,
    onSelectPost: (PlazaMapPin) -> Unit,
    onAddPostAtSpot: () -> Unit,
    isFollowing: Boolean,
    onOpenAuthorProfile: () -> Unit,
    onToggleFollow: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleBookmark: () -> Unit,
    onSubmitComment: (String) -> Unit,
    onFork: () -> Unit
) {
    var commentDraft by remember(pin.id) { mutableStateOf("") }
    val commentFocusRequester = remember { FocusRequester() }
    val accent = Color(pin.cardAccentHex)
    val softBg = Color(pin.cardBgHex)
    val images = remember(pin.imageSources, pin.coverDrawableName) {
        pin.imageSources.ifEmpty { listOf("res:${pin.coverDrawableName}") }
    }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { images.size })
    LaunchedEffect(pin.id) {
        pagerState.scrollToPage(0)
    }

    val likeScale by animateFloatAsState(
        targetValue = if (pin.isLiked) 1.18f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "likePop"
    )
    val starScale by animateFloatAsState(
        targetValue = if (pin.isBookmarked) 1.18f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "starPop"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            // 同地多帖头部与作者翻看条（清晰展示：同一地点下有多位不同用户的分享）
            if (spot.posts.size > 1) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = softBg.copy(alpha = 0.65f),
                    border = BorderStroke(0.8.dp, accent.copy(alpha = 0.25f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Place, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "${spot.shortName} · 共 ${spot.posts.size} 篇打卡",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = InkPrimary
                                )
                            }
                            Text(
                                text = "+ 我也来打卡",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = accent,
                                modifier = Modifier.clickable(onClick = onAddPostAtSpot)
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(spot.posts, key = { "tab_${it.id}" }) { candidate ->
                                val selected = candidate.id == pin.id
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) accent else SurfaceWhite,
                                    border = BorderStroke(
                                        0.8.dp,
                                        if (selected) accent else HairlineBorder
                                    ),
                                    modifier = Modifier.clickable { onSelectPost(candidate) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = candidate.authorName,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) SurfaceWhite else InkPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            // 作者栏（小红书顶部头像 + 昵称 + 关注）
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable(onClick = onOpenAuthorProfile)
                ) {
                    SoftAvatar(name = pin.authorName, tintColor = memberAvatarTint(pin.authorName.hashCode()), size = 36.dp, online = true)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(pin.authorName, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                        Text(pin.addressHint.ifBlank { pin.cityName }, fontSize = 11.sp, color = InkTertiary)
                    }
                }
                SoftPillButton(
                    text = if (isFollowing) "已关注" else "关注",
                    containerColor = if (isFollowing) SurfaceSubtle else CoralSoft,
                    contentColor = if (isFollowing) InkSecondary else CoralPrimary,
                    height = 32.dp,
                    onClick = onToggleFollow
                )
            }

            Spacer(Modifier.height(12.dp))

            // 1~9 张多图轮播
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .clip(RoundedCornerShape(18.dp))
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    PostImageView(
                        source = images[page],
                        contentDescription = "${pin.tripTitle} 图 ${page + 1}",
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (images.size > 1) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Black.copy(alpha = 0.52f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1}/${images.size}",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // 轮播小圆点
            if (images.size > 1) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(images.size) { idx ->
                        val active = pagerState.currentPage == idx
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 3.dp)
                                .size(if (active) 7.dp else 5.dp)
                                .clip(CircleShape)
                                .background(if (active) CoralPrimary else HairlineBorder)
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // 帖子标题 + 用户原生描述文字
            Text(
                text = pin.tripTitle,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = InkPrimary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = pin.highlightNote,
                fontSize = 14.sp,
                color = InkPrimary.copy(alpha = 0.88f),
                lineHeight = 22.sp
            )

            // 仅当 AI 扫描从正文中识别出具体位置/店铺信息时，才展示「打卡推荐」卡片 + 「加入我的行程」按钮
            if (pin.sampleStops.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(softBg.copy(alpha = 0.72f))
                        .border(0.8.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
                        .padding(13.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("打卡推荐", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent)
                        }
                        if (!pin.aiScanSummary.isNullOrBlank()) {
                            Text(pin.aiScanSummary, fontSize = 10.5.sp, color = InkSecondary)
                        }
                    }

                    pin.sampleStops.forEach { stop ->
                        val (icon, tintBg, tintFg) = stop.eventType.visualStyle()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(tintBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(icon, contentDescription = null, tint = tintFg, modifier = Modifier.size(15.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stop.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                                Text("${stop.startTime} · ${stop.note}", fontSize = 11.sp, color = InkSecondary)
                            }
                        }
                    }

                    Spacer(Modifier.height(2.dp))
                    SoftPillButton(
                        text = "加入我的行程",
                        icon = Icons.Rounded.ContentCopy,
                        containerColor = accent,
                        height = 40.dp,
                        onClick = onFork,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = HairlineBorder, thickness = 0.6.dp)
            Spacer(Modifier.height(12.dp))

            Text("共 ${pin.comments.size} 条评论", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkSecondary)
            Spacer(Modifier.height(10.dp))

            if (pin.comments.isEmpty()) {
                Text("还没有人评论，来说第一句话吧～", fontSize = 12.5.sp, color = InkTertiary)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    pin.comments.forEach { cmt ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            SoftAvatar(name = cmt.authorName, tintColor = memberAvatarTint(cmt.authorName.hashCode()), size = 28.dp)
                            Spacer(Modifier.width(9.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cmt.authorName, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = InkSecondary)
                                Spacer(Modifier.height(2.dp))
                                Text(cmt.content, fontSize = 13.5.sp, color = InkPrimary, lineHeight = 19.sp)
                                Spacer(Modifier.height(2.dp))
                                Text(cmt.timeText, fontSize = 10.5.sp, color = InkTertiary)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }

        // 底部固定小红书风格互动栏：[ ✎ 说点什么... ]  ♡ 点赞  ☆ 收藏  💬 评论
        HorizontalDivider(color = HairlineBorder, thickness = 0.6.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceWhite)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFFF4F4F5))
                    .padding(horizontal = 13.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = null, tint = InkTertiary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(7.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (commentDraft.isEmpty()) {
                        Text("说点什么...", fontSize = 13.5.sp, color = InkTertiary)
                    }
                    BasicTextField(
                        value = commentDraft,
                        onValueChange = { commentDraft = it },
                        singleLine = true,
                        textStyle = TextStyle(color = InkPrimary, fontSize = 13.5.sp),
                        cursorBrush = SolidColor(CoralPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(commentFocusRequester)
                    )
                }
            }

            if (commentDraft.isNotBlank()) {
                SoftPillButton(
                    text = "发送",
                    containerColor = CoralPrimary,
                    height = 36.dp,
                    onClick = {
                        onSubmitComment(commentDraft)
                        commentDraft = ""
                    }
                )
            } else {
                // 小红书同款：♡ 点赞数   ☆ 收藏数   💬 评论数
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clickable(onClick = onToggleLike)
                        .padding(vertical = 2.dp)
                ) {
                    Box(modifier = Modifier.scale(likeScale)) {
                        WanderIcons.Heart(
                            tint = if (pin.isLiked) CoralPrimary else InkPrimary,
                            filled = pin.isLiked,
                            size = 22.dp
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${pin.likeCount}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (pin.isLiked) CoralPrimary else InkPrimary
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clickable(onClick = onToggleBookmark)
                        .padding(vertical = 2.dp)
                ) {
                    Box(modifier = Modifier.scale(starScale)) {
                        WanderIcons.Star(
                            tint = if (pin.isBookmarked) AmberAccent else InkPrimary,
                            filled = pin.isBookmarked,
                            size = 22.dp
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${pin.bookmarkCount}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (pin.isBookmarked) AmberAccent else InkPrimary
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clickable { runCatching { commentFocusRequester.requestFocus() } }
                        .padding(vertical = 2.dp)
                ) {
                    WanderIcons.Comment(tint = InkPrimary, size = 21.dp)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "${pin.comments.size}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkPrimary
                    )
                }
            }
        }
    }
}

/**
 * 朋友圈 / 小红书风格全屏多图发帖页：
 * - 支持相册一次多选 1~9 张图片（也支持快捷添入样图测试）
 * - 纯文字描述 + 选填标题，发布时自动运行 AI 扫描正文中的打卡地点/小店信息
 */
@Composable
private fun PublishPostComposerDialog(
    targetSpot: SpotBucket? = null,
    onDismiss: () -> Unit,
    onPublish: (title: String, body: String, images: List<String>, style: String, colorIdx: Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember { mutableStateOf("") }
    var bodyText by remember { mutableStateOf("") }
    val selectedImages = remember { mutableStateListOf<String>() }
    var style by remember { mutableStateOf("随手拍") }
    var colorIdx by remember { mutableIntStateOf(0) }

    val styles = listOf("随手拍", "必逛街区", "宝藏小店", "美食小巷", "拍照机位", "景点打卡")
    val swatches = listOf(
        Color(0xFFFFECEA) to Color(0xFFE04843),
        Color(0xFFFFF6E6) to Color(0xFFD9821E),
        Color(0xFFE6F8F1) to Color(0xFF1A966E),
        Color(0xFFF2EEFF) to Color(0xFF6B5CE7),
        Color(0xFFE8F4FF) to Color(0xFF2878DA),
        Color(0xFFFEEEF5) to Color(0xFFD64584)
    )
    val builtInSamples = listOf(
        "res:spot_datang", "res:spot_dayanta", "res:spot_changan12",
        "res:spot_coffee", "res:spot_furong", "res:spot_rooftop", "res:spot_roujiamo"
    )

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val remain = (9 - selectedImages.size).coerceAtLeast(0)
                val savedPaths = copyPostImagesToInternal(context, uris.take(remain))
                selectedImages.addAll(savedPaths)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = SurfaceWhite) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                // 顶栏：取消 | 发动态 | 发布
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "取消",
                        fontSize = 15.sp,
                        color = InkSecondary,
                        modifier = Modifier.clickable(onClick = onDismiss)
                    )
                    Text("发布动态", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                    SoftPillButton(
                        text = "发布",
                        containerColor = CoralPrimary,
                        height = 34.dp,
                        enabled = bodyText.isNotBlank() || title.isNotBlank(),
                        onClick = {
                            onPublish(title, bodyText, selectedImages.toList(), style, colorIdx)
                        }
                    )
                }
                HorizontalDivider(color = HairlineBorder, thickness = 0.6.dp)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (targetSpot != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(targetSpot.cardBgHex),
                            border = BorderStroke(0.8.dp, Color(targetSpot.cardAccentHex).copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Place, contentDescription = null, tint = Color(targetSpot.cardAccentHex), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "将自动归并到「${targetSpot.shortName}」（当前 ${targetSpot.postCount} 篇同地打卡）",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = InkPrimary
                                )
                            }
                        }
                    }

                    // 1~9 图九宫格选图区（小红书/朋友圈同款）
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("添加图片 (${selectedImages.size}/9)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                        if (selectedImages.size < 9) {
                            Text(
                                text = "+ 精选配图",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = CoralPrimary,
                                modifier = Modifier.clickable {
                                    val next = builtInSamples.firstOrNull { it !in selectedImages } ?: builtInSamples.random()
                                    selectedImages.add(next)
                                }
                            )
                        }
                    }

                    val gridItems = selectedImages.toList() + if (selectedImages.size < 9) listOf("__ADD__") else emptyList()
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        gridItems.chunked(3).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowItems.forEach { item ->
                                    if (item == "__ADD__") {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(SurfaceSubtle)
                                                .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
                                                .clickable { multiPhotoPicker.launch("image/*") },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "选图", tint = InkSecondary, modifier = Modifier.size(26.dp))
                                                Spacer(Modifier.height(4.dp))
                                                Text("相册选图", fontSize = 11.sp, color = InkTertiary)
                                            }
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(14.dp))
                                        ) {
                                            PostImageView(source = item, contentDescription = null, modifier = Modifier.fillMaxSize())
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(5.dp)
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Black.copy(alpha = 0.58f))
                                                    .clickable { selectedImages.remove(item) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Rounded.Close, contentDescription = "删除图片", tint = Color.White, modifier = Modifier.size(13.dp))
                                            }
                                        }
                                    }
                                }
                                repeat(3 - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    // 标题输入
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        if (title.isEmpty()) {
                            Text("填写标题会有更多旅友看到哦（选填）", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = InkTertiary)
                        }
                        BasicTextField(
                            value = title,
                            onValueChange = { title = it },
                            singleLine = true,
                            textStyle = TextStyle(color = InkPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                            cursorBrush = SolidColor(CoralPrimary),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    HorizontalDivider(color = HairlineBorder, thickness = 0.6.dp)

                    // 正文自由书写区
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(130.dp)
                    ) {
                        if (bodyText.isEmpty()) {
                            Text(
                                text = "写下此刻的感受、逛到的小店或美食体验…\n\n提示：发布后 AI 会自动扫描正文，若包含具体地点或店铺，将单独为你生成「打卡推荐」卡片；纯心情文字则直接清爽展示。",
                                fontSize = 14.sp,
                                color = InkTertiary,
                                lineHeight = 21.sp
                            )
                        }
                        BasicTextField(
                            value = bodyText,
                            onValueChange = { bodyText = it },
                            textStyle = TextStyle(color = InkPrimary, fontSize = 14.5.sp, lineHeight = 22.sp),
                            cursorBrush = SolidColor(CoralPrimary),
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // 标签与地图卡片配色
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("分类标签", fontSize = 12.sp, color = InkSecondary)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(styles) { s ->
                                SoftFilterChip(text = s, selected = style == s, onClick = { style = s })
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("地图悬浮卡片配色", fontSize = 12.sp, color = InkSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            swatches.forEachIndexed { idx, (bg, accent) ->
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(bg)
                                        .border(
                                            width = if (colorIdx == idx) 2.2.dp else 1.dp,
                                            color = if (colorIdx == idx) accent else accent.copy(alpha = 0.4f),
                                            shape = CircleShape
                                        )
                                        .clickable { colorIdx = idx },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (colorIdx == idx) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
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

@Composable
private fun PostImageView(
    source: String,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val isFile = source.startsWith("/") || source.startsWith("file:")
    if (isFile) {
        val filePath = source.removePrefix("file:")
        val bmp = remember(filePath) {
            runCatching {
                val f = File(filePath)
                if (!f.exists()) null
                else BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap()
            }.getOrNull()
        }
        if (bmp != null) {
            Image(bitmap = bmp, contentDescription = contentDescription, contentScale = ContentScale.Crop, modifier = modifier)
        } else {
            Image(
                painter = painterResource(id = coverDrawableForName("spot_datang")),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = modifier
            )
        }
    } else {
        Image(
            painter = painterResource(id = coverDrawableForName(source.removePrefix("res:"))),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    }
}

@Composable
private fun PlazaListPostCard(
    pin: PlazaMapPin,
    spotPostCount: Int = 1,
    onOpenDetail: () -> Unit,
    onToggleBookmark: () -> Unit
) {
    val bg = Color(pin.cardBgHex)
    val accent = Color(pin.cardAccentHex)
    val firstImg = pin.imageSources.firstOrNull() ?: "res:${pin.coverDrawableName}"

    SoftCard(
        modifier = Modifier.fillMaxWidth(),
        backgroundColor = bg,
        borderColor = accent.copy(alpha = 0.28f),
        cornerRadius = 22.dp,
        elevation = 3.dp,
        onClick = onOpenDetail,
        contentPadding = PaddingValues(12.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(165.dp)
                    .clip(RoundedCornerShape(16.dp))
            ) {
                PostImageView(source = firstImg, contentDescription = pin.tripTitle, modifier = Modifier.fillMaxSize())
                TonalBadge(
                    text = "${pin.cityName} · ${pin.spotCategory}",
                    backgroundColor = accent,
                    textColor = SurfaceWhite,
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                )
                Row(
                    modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (spotPostCount > 1) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = accent.copy(alpha = 0.92f)
                        ) {
                            Text(
                                text = "同地${spotPostCount}篇",
                                color = Color.White,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (pin.imageSources.size > 1) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color.Black.copy(alpha = 0.55f)
                        ) {
                            Text(
                                text = "${pin.imageSources.size}图",
                                color = Color.White,
                                fontSize = 10.5.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(pin.tripTitle, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
            Spacer(Modifier.height(4.dp))
            Text(pin.highlightNote, fontSize = 12.5.sp, color = InkSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SoftAvatar(name = pin.authorName, tintColor = memberAvatarTint(pin.authorName.hashCode()), size = 24.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(pin.authorName, fontSize = 12.sp, color = InkSecondary)
                }
                Box(modifier = Modifier.clickable(onClick = onToggleBookmark)) {
                    WanderIcons.Star(
                        tint = if (pin.isBookmarked) AmberAccent else InkSecondary,
                        filled = pin.isBookmarked,
                        size = 20.dp
                    )
                }
            }
        }
    }
}

private suspend fun copyPostImagesToInternal(context: Context, uris: List<Uri>): List<String> = withContext(Dispatchers.IO) {
    uris.mapNotNull { uri ->
        runCatching {
            val file = File(context.filesDir, "post_img_${System.currentTimeMillis()}_${(100..999).random()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            if (file.exists() && file.length() > 0) file.absolutePath else null
        }.getOrNull()
    }
}
