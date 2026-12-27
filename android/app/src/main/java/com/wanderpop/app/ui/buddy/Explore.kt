package com.wanderpop.app.ui.buddy

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.*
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.tencent.tencentmap.mapsdk.maps.model.LatLng
import com.wanderpop.app.BuildConfig
import com.wanderpop.app.R
import com.wanderpop.app.core.location.LocationHelper
import com.wanderpop.app.core.map.*
import kotlinx.coroutines.launch

@Composable
fun Explore(s: Studio) {
    var city by rememberSaveable { mutableStateOf("西安") }
    var query by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf(false) }
    var cities by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var order by rememberSaveable { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Entry?>(null) }
    var showPoiPicker by remember { mutableStateOf(false) }
    var focusCoord by remember { mutableStateOf<LatLng?>(null) }
    var focusToken by remember { mutableIntStateOf(0) }
    var locateToken by remember { mutableIntStateOf(0) }
    val tags = remember { listOf("全部", "小众冷门", "室内避雨", "避坑日记", "夜游") }
    val feed = s.exploreEntries()
    val items =
        remember(feed, city, query, filter, order) {
            val q = query.trim()
            val matches =
                feed.filter {
                    (q.isNotBlank() || it.city == city) &&
                        (filter == 0 || it.tag == tags[filter]) &&
                        (it.title + it.place + it.city + it.body + it.author + it.tag).contains(q)
                }
            when (order) {
                1 -> matches
                2 -> matches.filter { it.tag == "避坑日记" }.sortedByDescending { it.hearts() }
                else -> matches.sortedByDescending { it.hearts() }
            }
        }
    LaunchedEffect(items) { selected = null }
    var level by rememberSaveable { mutableIntStateOf(1) }
    val topOverlayPaddingPx = with(LocalDensity.current) { (if (search) 168.dp else 116.dp).roundToPx() }

    Box(Modifier.fillMaxSize()) {
        MapDraggableSheetScaffold(
            sheetLevel = level,
            onSheetLevelChange = { level = it },
            peekRatio = 0.15f,
            halfRatio = 0.48f,
            expandedRatio = 0.87f,
            sheetColor = Milk,
            sheetCornerRadius = 24.dp,
            mapContent = { bottomPadPx ->
                TravelMap(
                    s = s,
                    items = items,
                    selected = selected,
                    route = false,
                    focusTarget = focusCoord,
                    focusToken = focusToken,
                    locateToken = locateToken,
                    mapTopPaddingPx = topOverlayPaddingPx,
                    mapBottomPaddingPx = bottomPadPx,
                    onCityDetected = { detected ->
                        if (detected.isNotBlank() && detected != city) {
                            s.hint("当前位于 $detected")
                        }
                    },
                ) {
                    selected = it
                }
            },
            topOverlay = {
                Column(Modifier.fillMaxWidth()) {
                    // Solid opaque top bar: zero map pin bleed-through!
                    Column(Modifier.fillMaxWidth().background(Milk)) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box {
                                Row(
                                    Modifier.clip(CircleShape)
                                        .clickable { cities = true }
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Label(city, 17, Ink, true)
                                    Icon(Icons.Rounded.KeyboardArrowDown, "切换城市", Modifier.size(18.dp), Ink)
                                }
                                DropdownMenu(cities, { cities = false }) {
                                    feed
                                        .map { it.city }
                                        .distinct()
                                        .forEach {
                                            DropdownMenuItem(
                                                { Text(it) },
                                                {
                                                    city = it
                                                    cities = false
                                                    filter = 0
                                                    query = ""
                                                    order = 0
                                                },
                                            )
                                        }
                                }
                            }
                            Tool(Icons.Rounded.Search, "搜索", Color.White) {
                                search = !search
                                query = ""
                            }
                            Spacer(Modifier.weight(1f))
                            Row(
                                Modifier.heightIn(min = 42.dp)
                                    .clip(CircleShape)
                                    .background(Pine)
                                    .clickable {
                                        s.draftStop = null
                                        s.draftEntry = null
                                        s.draftCity = city
                                        s.open("创建计划")
                                    }
                                    .padding(horizontal = 15.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Rounded.AddLocationAlt, null, Modifier.size(16.dp), Lime)
                                Label("创建出行计划", 13, Color.White, true, lines = 1)
                            }
                        }
                        if (search) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(Modifier.weight(1f)) { Field("搜日记、城市、作者", query) { query = it } }
                                Action("全国地点", bg = Mint) { showPoiPicker = true }
                            }
                        }
                        HorizontalDivider(color = Hairline)
                    }

                    // Filter chip strip with right-edge gradient fade so chips never hard-clip into Refresh!
                    Row(
                        Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp, top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(Modifier.weight(1f)) {
                            Choices(tags, filter, trailingPadding = 24.dp) {
                                filter = it
                                order = 0
                            }
                            Box(
                                Modifier.align(Alignment.CenterEnd)
                                    .width(24.dp)
                                    .height(38.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color.Transparent, Milk.copy(alpha = 0.88f))
                                        )
                                    )
                            )
                        }
                        ToolRefresh(Modifier) {
                            selected = null
                            s.refreshFromCloud(false)
                        }
                    }
                }
            },
            floatingAboveSheet = {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    selected?.let { e ->
                        Row(
                            Modifier.fillMaxWidth()
                                .shadow(6.dp, RoundedCornerShape(16.dp), ambientColor = Color.Black.copy(.12f))
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .clickable { s.read(e) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Photo(e.image, Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)), e.photos.firstOrNull())
                            Column(Modifier.weight(1f)) {
                                Label(e.title, 14, Ink, true, lines = 1)
                                Label(s.distanceLabel(e.lat, e.lng, e.city) + " · 查看详情", 12, Gray, lines = 1)
                            }
                            Action("＋ 备选", bg = Mint) { s.add(e) }
                        }
                    }
                    // Always-visible Map Controls right above the sheet edge (Location + Fullscreen toggle!)
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            Modifier.shadow(4.dp, CircleShape, ambientColor = Color.Black.copy(.09f))
                                .clip(CircleShape)
                                .background(Color.White.copy(.96f))
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(Modifier.size(7.dp).background(Pine, CircleShape))
                            Label("$city · ${items.size} 条探索", 12, Ink, true)
                        }
                        Spacer(Modifier.weight(1f))
                        Tool(Icons.Rounded.MyLocation, "回到当前位置", Color.White.copy(.96f)) {
                            locateToken++
                        }
                        Tool(
                            if (level == 0) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                            if (level == 0) "恢复瀑布流" else "全屏看地图",
                            Color.White.copy(.96f),
                        ) {
                            level = if (level == 0) 1 else 0
                        }
                    }
                }
            },
            sheetHeader = { dragMod ->
                Column(Modifier.fillMaxWidth().then(dragMod)) {
                    Box(
                        Modifier.align(Alignment.CenterHorizontally)
                            .padding(top = 10.dp, bottom = 10.dp)
                            .size(38.dp, 4.dp)
                            .background(Color(0xffd2d4ce), CircleShape)
                    )
                    // Equal left/right edges (14.dp) aligned strictly with the Wall grid below!
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        listOf("热门帖子", "附近最新", "高赞避坑").forEachIndexed { i, t ->
                            Column(
                                Modifier.clickable {
                                    order = i
                                    if (level == 0) level = 1
                                }.padding(vertical = 4.dp)
                            ) {
                                Label(
                                    t,
                                    if (i == order) 17 else 14,
                                    if (i == order) Ink else Gray,
                                    i == order,
                                )
                                Spacer(Modifier.height(4.dp))
                                Spacer(
                                    Modifier.size(26.dp, 3.dp)
                                        .background(if (i == order) Pine else Color.Transparent, CircleShape)
                                )
                            }
                        }
                    }
                }
            },
            sheetBody = { extraBottomPadding ->
                Column(Modifier.fillMaxSize()) {
                    if (items.isEmpty()) {
                        Column(
                            Modifier.fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 20.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .border(1.dp, Hairline, RoundedCornerShape(16.dp))
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Label("当前筛选下还没有相关日记", 15, Ink, true)
                            Label("可以切回全部标签，或直接搜索全国真实地点加入行程。", 13, Gray)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (filter != 0 || query.isNotBlank()) {
                                    Action("查看全部", bg = Pine) {
                                        filter = 0
                                        query = ""
                                    }
                                }
                                Action("搜全国地点", bg = Mint) { showPoiPicker = true }
                            }
                        }
                    } else {
                        Wall(s, items, bottomSpace = extraBottomPadding + 20.dp)
                    }
                }
            },
        )
        if (showPoiPicker) {
            PoiSearchDialog(
                cityHint = city,
                userLat = s.userLat,
                userLng = s.userLng,
                title = "腾讯地图 · 搜索全国真实地点",
                onDismiss = { showPoiPicker = false },
                onSelect = { poi ->
                    if (poi.city.isNotBlank()) city = poi.city
                    focusCoord = LatLng(poi.lat, poi.lng)
                    focusToken++
                    selected =
                        Entry(
                            title = poi.title,
                            place = poi.title,
                            image = R.drawable.art_xian,
                            author = "腾讯位置服务",
                            tag = poi.category.ifBlank { "地点" }.substringBefore(":"),
                            lat = poi.lat,
                            lng = poi.lng,
                            city = poi.city.ifBlank { city },
                            body =
                                listOf(poi.city, poi.district, poi.address)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · "),
                            id = "poi_${poi.id.ifBlank { poi.title }}",
                            address = poi.address,
                            district = poi.district,
                        )
                    s.hint("已定位到 ${poi.title}")
                },
            )
        }
    }
}

@Composable
private fun ToolRefresh(modifier: Modifier, action: () -> Unit) {
    Box(modifier) { Tool(Icons.Rounded.Refresh, "刷新区域", action = action) }
}

@Composable
fun TravelMap(
    s: Studio,
    items: List<Entry>,
    selected: Entry?,
    route: Boolean,
    routePolyline: List<LatLng> = emptyList(),
    routeSegments: List<MapRouteSegment> = emptyList(),
    dayBadges: List<MapDayBadge> = emptyList(),
    onDayBadgeClick: (Int) -> Unit = {},
    pinColors: List<Int> = emptyList(),
    focusTarget: LatLng? = null,
    focusToken: Int = 0,
    locateToken: Int = 0,
    mapTopPaddingPx: Int = 0,
    mapBottomPaddingPx: Int = 0,
    onCityDetected: ((String) -> Unit)? = null,
    pick: (Entry?) -> Unit,
) {
    val enabled = BuildConfig.HAS_MAP_KEY && s.useOnlineMap
    var move by remember { mutableIntStateOf(0) }
    var target by remember { mutableStateOf<LatLng?>(null) }
    LaunchedEffect(focusToken) {
        if (focusToken > 0 && focusTarget != null) {
            target = focusTarget
            move++
        }
    }
    val context = LocalContext.current
    val locate =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            val loc = LocationHelper.getBestKnownLocation(context)
            target = loc
            if (loc == null) {
                s.hint("暂时无法获取位置")
            } else {
                move++
                s.updateUserLocation(loc.latitude, loc.longitude, onCityDetected)
            }
        }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(locateToken) {
        if (locateToken > 0) {
            if (!enabled) {
                zoom = 1f
                pan = Offset.Zero
                s.hint("示意地图已回到中心")
            } else {
                locate.launch(LocationHelper.LOCATION_PERMISSIONS)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (enabled) {
            // 260m anti-overlap clustering on explore map + cap to top 6 clusters so photo cards stay readable!
            val groupedPins =
                remember(items, route, pinColors, selected?.id) {
                    if (route) {
                        items.mapIndexed { i, e ->
                            MapPinItem(
                                id = e.id,
                                title = e.place,
                                imageResId = null,
                                authorName = e.author,
                                categoryLabel = e.tag,
                                cardAccentColor = pinColors.getOrNull(i) ?: 0xff224f40.toInt(),
                                lat = e.lat,
                                lng = e.lng,
                                badgeNumber = i + 1,
                            )
                        }
                    } else {
                        val clusters = mutableListOf<MutableList<Entry>>()
                        items.forEach { e ->
                            val hit =
                                clusters.firstOrNull {
                                    haversineMeters(it.first().lat, it.first().lng, e.lat, e.lng) <=
                                        260
                                }
                            if (hit != null) hit.add(e) else clusters.add(mutableListOf(e))
                        }
                        val prioritized =
                            clusters
                                .sortedByDescending { grp ->
                                    (if (grp.any { it.id == selected?.id }) 100000 else 0) +
                                        grp.first().hearts()
                                }
                                .take(6)
                        prioritized.map { grp ->
                            val top = grp.firstOrNull { it.id == selected?.id } ?: grp.first()
                            val label = if (grp.size > 1) "${top.tag}·${grp.size}篇" else top.tag
                            MapPinItem(
                                id = top.id,
                                title = top.place,
                                imageResId = top.image,
                                authorName = top.author,
                                categoryLabel = label,
                                cardAccentColor = 0xff224f40.toInt(),
                                lat = top.lat,
                                lng = top.lng,
                                badgeNumber = null,
                            )
                        }
                    }
                }
            TencentMapComposeView(
                groupedPins,
                selected?.id,
                { id -> pick(items.find { it.id == id }) },
                Modifier.fillMaxSize(),
                onMapClick = { pick(null) },
                cameraTarget = target?.let { it to 15.2f },
                cameraMoveToken = move,
                showMyLocationDot = s.userLat != null,
                drawRoutePolyline = route,
                routePolyline = routePolyline,
                routeSegments = routeSegments,
                dayBadges = dayBadges,
                onDayBadgeClick = onDayBadgeClick,
                mapTopPaddingPx = mapTopPaddingPx,
                mapBottomPaddingPx = mapBottomPaddingPx,
                onReady = s::mapLoaded,
                onUnavailable = {
                    s.selectMap(false, persist = false)
                    s.hint("在线地图加载失败，已切换到示意地图")
                },
            )
        } else {
            val w = maxWidth
            val h = maxHeight
            val unique = items.distinctBy { it.place }.let { if (route) it else it.take(5) }
            val minX = unique.minOfOrNull { it.lng } ?: 0.0
            val maxY = unique.maxOfOrNull { it.lat } ?: 0.0
            val width = ((unique.maxOfOrNull { it.lng } ?: 0.0) - minX).coerceAtLeast(.0001)
            val height = (maxY - (unique.minOfOrNull { it.lat } ?: 0.0)).coerceAtLeast(.0001)
            val positions =
                if (!route && unique.size > 1)
                    listOf(
                        Offset(.46f, .35f),
                        Offset(.68f, .68f),
                        Offset(.29f, .71f),
                        Offset(.15f, .40f),
                        Offset(.76f, .32f),
                    )
                else
                    unique.map {
                        if (unique.size == 1) Offset(.5f, .48f)
                        else
                            Offset(
                                .14f + .68f * ((it.lng - minX) / width).toFloat(),
                                .27f + .51f * ((maxY - it.lat) / height).toFloat(),
                            )
                    }
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, move, scale, _ ->
                            zoom = (zoom * scale).coerceIn(1f, 3f)
                            val limitX = size.width * (zoom - 1) / 2
                            val limitY = size.height * (zoom - 1) / 2
                            pan =
                                Offset(
                                    (pan.x + move.x).coerceIn(-limitX, limitX),
                                    (pan.y + move.y).coerceIn(-limitY, limitY),
                                )
                        }
                    }
                    .graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = pan.x
                        translationY = pan.y
                    }
            ) {
                Photo(R.drawable.city_map, Modifier.fillMaxSize())
                if (route)
                    Canvas(Modifier.fillMaxSize()) {
                        positions.zipWithNext { a, b ->
                            drawLine(
                                Leaf,
                                Offset(a.x * size.width, a.y * size.height),
                                Offset(b.x * size.width, b.y * size.height),
                                4.dp.toPx(),
                            )
                        }
                    }
                unique.forEachIndexed { i, e ->
                    val p = positions[i]
                    Column(
                        Modifier.offset(w * p.x - 35.dp, (h * p.y - 62.dp).coerceAtLeast(52.dp))
                            .width(70.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Column(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (e == selected) Lime else Color.White)
                                .clickable { pick(e) }
                                .padding(3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Photo(
                                e.image,
                                Modifier.fillMaxWidth()
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(11.dp)),
                                e.photos.firstOrNull(),
                            )
                            Label(
                                (if (route) "${i+1} " else "") + e.place,
                                10,
                                bold = true,
                                lines = 1,
                            )
                        }
                        Box(
                            Modifier.size(10.dp)
                                .background(Color.White, CircleShape)
                                .padding(2.dp)
                                .background(if (e == selected) Ink else Leaf, CircleShape)
                        )
                    }
                }
            }
            Box(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 32.dp)) {
                if (BuildConfig.HAS_MAP_KEY) {
                    Label(
                        "示意地图 · 切换在线地图",
                        12,
                        Leaf,
                        true,
                        Modifier.clip(CircleShape)
                            .background(Color.White)
                            .clickable { s.selectMap(true) }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                } else Label("示意地图", 10, Gray)
            }
        }
    }
}

fun Entry.hearts() = if (likes >= 0) likes else (186 - stop().coerceAtLeast(0) * 11)

fun Entry.distance() = "${(stop().coerceAtLeast(0)+1)*260} m"

fun Studio.add(e: Entry) {
    draftStop = e.stop().takeIf { it >= 0 }
    draftEntry = e
    sheet = "加入计划"
}

@Composable
private fun PostAvatar(s: Studio, e: Entry, size: Int) {
    val user = s.cloudUsers.find { it.id == e.authorId }
    when {
        e.id.startsWith("local") || e.authorId == s.authUserId -> MyAvatar(size, s.data.avatarUrl)
        user == null -> Face(e.author.hashCode().and(3), size)
        user.avatarUrl.isNotBlank() -> MyAvatar(size, user.avatarUrl)
        user.avatarKey.startsWith("visitor_") ->
            Face(user.avatarKey.substringAfter('_').toIntOrNull()?.coerceIn(0, 3) ?: 0, size)
        else -> Photo(drawableForKey(user.avatarKey), Modifier.size(size.dp).clip(CircleShape))
    }
}

@Composable
fun Wall(
    s: Studio,
    items: List<Entry>,
    mine: Boolean = false,
    modifier: Modifier = Modifier,
    bottomSpace: androidx.compose.ui.unit.Dp = 14.dp,
) {
    LazyVerticalStaggeredGrid(
        StaggeredGridCells.Fixed(2),
        modifier.background(Milk),
        contentPadding = PaddingValues(14.dp, 8.dp, 14.dp, bottomSpace),
        verticalItemSpacing = 10.dp,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(items) { i, e ->
            Column(
                Modifier.clip(RoundedCornerShape(14.dp))
                    .background(Color.White)
                    .border(0.8.dp, Hairline, RoundedCornerShape(14.dp))
                    .clickable { s.read(e) }
            ) {
                Box {
                    Photo(
                        e.image,
                        Modifier.fillMaxWidth()
                            .aspectRatio(
                                when (i % 4) {
                                    0,
                                    3 -> .79f
                                    1 -> .94f
                                    else -> 1.15f
                                }
                            ),
                        e.photos.firstOrNull(),
                    )
                    if (mine || e.photos.size > 1)
                        Box(Modifier.align(Alignment.TopEnd).padding(7.dp)) {
                            Tag(
                                if (mine) (if (e.public) "公开" else "私密") else "${e.photos.size} 张",
                                Ink.copy(.53f),
                                Color.White,
                            )
                        }
                }
                Column(
                    Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (e.place.isNotBlank())
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Place, null, Modifier.size(13.dp), Leaf)
                            Label(
                                e.place + " · " + s.distanceLabel(e.lat, e.lng, e.city),
                                11,
                                Gray,
                                modifier = Modifier.padding(start = 2.dp),
                                lines = 1,
                            )
                        }
                    Label(e.title, 15, bold = true, lines = 2)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PostAvatar(s, e, 21)
                        Label(
                            if (mine) "我" else e.author,
                            12,
                            Gray,
                            modifier = Modifier.weight(1f).padding(horizontal = 5.dp),
                            lines = 1,
                        )
                        if (!e.public) Label("仅自己可见", 11, Gray)
                        else {
                            val liked = e.id in s.data.likes
                            Row(
                                Modifier.clickable { s.toggleLike(e) }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    if (liked) Icons.Rounded.Favorite
                                    else Icons.Rounded.FavoriteBorder,
                                    "点赞",
                                    Modifier.size(18.dp),
                                    if (liked) Red else Gray,
                                )
                                Label(
                                    e.hearts().toString(),
                                    12,
                                    Gray,
                                    modifier = Modifier.padding(start = 3.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PostButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    count: Int,
    tint: Color = Ink,
    click: () -> Unit,
) {
    Row(
        Modifier.clip(CircleShape)
            .clickable(onClick = click)
            .padding(horizontal = 5.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, title, Modifier.size(23.dp), tint)
        Label(
            if (count > 9999) "9999+" else count.toString(),
            12,
            tint,
            modifier = Modifier.padding(start = 3.dp),
        )
    }
}

@Composable
fun Detail(s: Studio) {
    val d = s.data
    var link by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var commentDraft by rememberSaveable { mutableStateOf("") }
    var writing by remember { mutableStateOf(false) }
    val own = d.notes.find { it.id == s.selected.id }
    val e = own ?: s.cloudPosts.find { it.id == s.selected.id } ?: s.selected
    val comments = s.postComments[e.id].orEmpty()
    val post = !e.id.startsWith("poi_") && e.public
    val context = LocalContext.current
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(e.id) { if (post) s.loadPostComments(e.id) }
    Column(Modifier.fillMaxSize().background(Color.White)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Tool(Icons.Rounded.ChevronLeft, "返回", action = s::back)
            Row(
                Modifier.weight(1f).clickable(enabled = own == null && e.authorId.isNotBlank()) {
                    s.openPeerProfile(e.authorId)
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PostAvatar(s, e, 34)
                Label(
                    e.author.ifBlank { e.city },
                    15,
                    bold = true,
                    lines = 1,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (own == null && e.authorId.isNotBlank() && e.authorId != s.authUserId) {
                Label(
                    if (s.isFollowing(e.authorId)) "已关注" else "关注",
                    13,
                    Leaf,
                    true,
                    Modifier.clip(CircleShape)
                        .border(1.dp, Lime, CircleShape)
                        .clickable { s.toggleFollow(e.authorId) }
                        .padding(horizontal = 15.dp, vertical = 6.dp),
                )
            }
            if (own != null) {
                Tool(Icons.Rounded.Edit, "编辑笔记") { editingNote = true }
                Tool(Icons.Rounded.DeleteOutline, "删除笔记") { confirmDelete = true }
            }
            if (e.public)
                Tool(Icons.Rounded.Share, "分享") {
                    val intent =
                        android.content
                            .Intent(android.content.Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(
                                android.content.Intent.EXTRA_TEXT,
                                listOf(e.title, e.body, e.place)
                                    .filter { it.isNotBlank() }
                                    .joinToString("\n"),
                            )
                    context.startActivity(android.content.Intent.createChooser(intent, "分享旅行日记"))
                }
        }
        Column(Modifier.weight(1f).verticalScroll(scroll)) {
            PhotoPages(e.image, e.photos, Modifier.fillMaxWidth().aspectRatio(.93f))
            Column(
                Modifier.fillMaxWidth().padding(17.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                Label(e.title, 21, bold = true)
                if (e.body.isNotBlank()) Label(e.body, 16)
                if (e.tag.isNotBlank()) Label("#" + e.tag, 15, Leaf, true)
                if (e.place.isNotBlank()) {
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Fog)
                            .clickable { s.add(e) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.Place, null, tint = Leaf)
                        Column(Modifier.weight(1f)) {
                            Label(e.place, 15, bold = true)
                            Label(e.address.ifBlank { e.city }, 12, Gray, lines = 1)
                        }
                        Label("＋ 加入计划", 13, Leaf, true)
                    }
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Mint)
                            .clickable {
                                val cityKey = e.city.cityName()
                                val sameCityPosts =
                                    s.exploreEntries()
                                        .filter { it.city.cityName() == cityKey && it.place.isNotBlank() && it.place != e.place }
                                        .sortedByDescending { (if (it.authorId == e.authorId) 10000 else 0) + it.hearts() }
                                        .take(5)
                                val templateStops = (listOf(e) + sameCityPosts).map { it.asTripStop() }
                                s.openCreateFromTemplate("${cityKey} · 同款路线", templateStops)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp), Pine)
                        Label("一键抄作业 · 复制「${e.city.cityName()}」同款行程草稿", 13, Pine, true, Modifier.weight(1f))
                        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), Pine)
                    }
                } else if (own != null) Option("关联地点", Icons.Rounded.Place) { link = true }
                if (link && own != null) {
                    PoiSearchDialog(
                        cityHint = s.detectedCity.ifBlank { e.city.ifBlank { "西安" } },
                        userLat = s.userLat,
                        userLng = s.userLng,
                        title = "为笔记关联真实地点",
                        onDismiss = { link = false },
                        onSelect = { poi ->
                            val updated =
                                e.copy(
                                    place = poi.title,
                                    city = poi.city.ifBlank { e.city.ifBlank { "西安" } },
                                    lat = poi.lat,
                                    lng = poi.lng,
                                    address = poi.address,
                                    district = poi.district,
                                )
                            s.publishNote(updated, false)
                            s.selected = updated
                            link = false
                        },
                    )
                }

                if (post) {
                    HorizontalDivider(color = Fog)
                    Label("共 ${maxOf(comments.size,e.commentCount)} 条评论", 15, bold = true)
                    if (comments.isEmpty()) {
                        Label(
                            if (s.commentsLoadingPostId == e.id) "正在加载评论…"
                            else "还没有评论，来说说你的避坑或打卡体验吧～",
                            13,
                            Gray,
                        )
                    } else {
                        comments.forEach { c ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White)
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(
                                    Modifier.clickable(enabled = c.authorId != s.authUserId) {
                                        s.openPeerProfile(c.authorId)
                                    }
                                ) {
                                    if (c.authorAvatarUrl.isNotBlank()) {
                                        Photo(
                                            R.drawable.art_me,
                                            Modifier.size(34.dp).clip(CircleShape),
                                            c.authorAvatarUrl,
                                        )
                                    } else if (c.authorAvatarKey.startsWith("visitor_")) {
                                        Face(
                                            c.authorAvatarKey
                                                .removePrefix("visitor_")
                                                .toIntOrNull()
                                                ?.coerceIn(0, 3) ?: 0,
                                            34,
                                        )
                                    } else {
                                        Photo(
                                            drawableForKey(c.authorAvatarKey),
                                            Modifier.size(34.dp).clip(CircleShape),
                                        )
                                    }
                                }
                                Column(
                                    Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Label(c.authorName, 13, Ink, true)
                                        Label(formatIsoTime(c.createdAt), 11, Gray)
                                        Spacer(Modifier.weight(1f))
                                        if (c.authorId == s.authUserId) {
                                            Label(
                                                "删除",
                                                11,
                                                Red,
                                                modifier =
                                                    Modifier.clickable {
                                                        s.deletePostComment(e.id, c.id)
                                                    },
                                            )
                                        }
                                    }
                                    Label(c.content, 14, Ink)
                                }
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = Fog)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (post) {
                Label(
                    "说点什么…",
                    14,
                    Gray,
                    modifier =
                        Modifier.weight(1f)
                            .clip(CircleShape)
                            .background(Fog)
                            .clickable { writing = true }
                            .padding(12.dp),
                    lines = 1,
                )
                if (own == null) {
                    val liked = e.id in d.likes
                    val saved = e.id in d.saved
                    PostButton(
                        if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        "点赞",
                        e.hearts(),
                        if (liked) Red else Ink,
                    ) {
                        s.toggleLike(e)
                    }
                    PostButton(
                        if (saved) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        "收藏",
                        e.bookmarkCount,
                        if (saved) Color(0xffbe8521) else Ink,
                    ) {
                        s.toggleSave(e)
                    }
                }
                PostButton(
                    Icons.Rounded.ChatBubbleOutline,
                    "评论",
                    maxOf(comments.size, e.commentCount),
                ) {
                    if (comments.isEmpty()) writing = true
                    else scope.launch { scroll.animateScrollTo(scroll.maxValue) }
                }
            }
            if (own != null)
                Action(
                    if (e.public) "撤回公开" else "公开到探索",
                    if (post) Modifier else Modifier.weight(1f),
                ) {
                    if (e.place.isBlank()) link = true else s.toggleNotePublic(e)
                }
            if (!post && e.place.isNotBlank()) Action("加入计划", Modifier.weight(1f), Ink) { s.add(e) }
        }
    }
    if (writing)
        AlertDialog(
            onDismissRequest = { writing = false },
            title = { Text("写评论") },
            text = { Field("说点什么…", commentDraft, true) { commentDraft = it } },
            confirmButton = {
                TextButton(
                    enabled = commentDraft.isNotBlank(),
                    onClick = {
                        s.addPostComment(e.id, commentDraft.trim())
                        commentDraft = ""
                        writing = false
                    },
                ) {
                    Text("发送")
                }
            },
            dismissButton = { TextButton({ writing = false }) { Text("取消") } },
        )
    if (editingNote && own != null) {
        var titleDraft by remember(own.id) { mutableStateOf(own.title) }
        var bodyDraft by remember(own.id) { mutableStateOf(own.body) }
        AlertDialog(
            onDismissRequest = { editingNote = false },
            title = { Text("编辑笔记") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field("标题", titleDraft) { titleDraft = it }
                    Field("正文", bodyDraft, true) { bodyDraft = it }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = titleDraft.isNotBlank() || bodyDraft.isNotBlank(),
                    onClick = {
                        val updated =
                            own.copy(
                                title = titleDraft.trim().ifBlank { own.title },
                                body = bodyDraft.trim(),
                            )
                        s.publishNote(updated, false)
                        s.selected = updated
                        editingNote = false
                    },
                ) {
                    Text("保存")
                }
            },
            dismissButton = { TextButton({ editingNote = false }) { Text("取消") } },
        )
    }
    if (confirmDelete && own != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这篇笔记？") },
            text = { Text("删除后将同步从云端移除，不可恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        s.deleteNote(own)
                        s.back()
                    }
                ) {
                    Text("删除", color = Red)
                }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("取消") } },
        )
    }
}
