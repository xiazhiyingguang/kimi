package com.wanderpop.app.ui.buddy

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.geometry.Offset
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

@Composable
fun Explore(s: Studio) {
    var city by rememberSaveable { mutableStateOf("西安") }
    var query by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf(false) }
    var cities by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var order by rememberSaveable { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Entry?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var showPoiPicker by remember { mutableStateOf(false) }
    var focusCoord by remember { mutableStateOf<LatLng?>(null) }
    var focusToken by remember { mutableIntStateOf(0) }
    val tags = listOf("全部", "小众冷门", "室内避雨", "避坑日记", "夜游")
    val feed = s.exploreEntries()
    val matches =
        feed.filter {
            (query.isNotBlank() || it.city == city) &&
                (filter == 0 || it.tag == tags[filter]) &&
                (it.title + it.place + it.city + it.body + it.author).contains(query.trim())
        }
    val items =
        when (order) {
            1 -> matches
            2 -> matches.filter { it.tag == "避坑日记" }.sortedByDescending { it.hearts() }
            else -> matches.sortedByDescending { it.hearts() }
        }
    LaunchedEffect(items) { selected = null }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        val px = with(LocalDensity.current) { height.toPx() }
        var level by rememberSaveable { mutableIntStateOf(1) }
        var drag by remember { mutableFloatStateOf(0f) }
        val ratio by animateFloatAsState(listOf(.16f, .48f, .87f)[level], label = "帖子高度")
        val fraction = (ratio - drag / px).coerceIn(.16f, .87f)
        Column(Modifier.height((height * (1f - fraction) + 22.dp).coerceAtLeast(195.dp))) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box {
                    Label(
                        "$city⌄",
                        16,
                        bold = true,
                        modifier = Modifier.clickable { cities = true }.padding(6.dp),
                    )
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
                                        refresh++
                                    },
                                )
                            }
                    }
                }
                Tool(Icons.Rounded.Search, "搜索") {
                    search = !search
                    query = ""
                }
                Action("创建我的出行计划", Modifier.weight(1f)) {
                    s.draftStop = null
                    s.draftEntry = null
                    s.sheet = "创建计划"
                }
            }
            if (search)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.weight(1f)) { Field("搜日记、城市、作者", query) { query = it } }
                    Action("搜全国地点", bg = Mint) { showPoiPicker = true }
                }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                key(refresh) {
                    TravelMap(
                        s = s,
                        items = items,
                        selected = selected,
                        route = false,
                        focusTarget = focusCoord,
                        focusToken = focusToken,
                        onCityDetected = { detected ->
                            if (detected.isNotBlank() && detected != city) {
                                s.hint("当前位于 $detected")
                            }
                        },
                    ) { selected = it }
                }
                Box(Modifier.padding(12.dp)) {
                    Choices(tags, filter) {
                        filter = it
                        order = 0
                    }
                }
                ToolRefresh(Modifier.align(Alignment.CenterEnd).padding(10.dp)) {
                    refresh++
                    selected = null
                    s.refreshFromCloud(false)
                }
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(height * fraction)
                .background(Milk, RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .draggable(
                        rememberDraggableState { drag += it },
                        Orientation.Vertical,
                        onDragStopped = { velocity ->
                            val delta = if (kotlin.math.abs(velocity) > 400) velocity else drag
                            level =
                                (level +
                                        when {
                                            delta < -22 -> 1
                                            delta > 22 -> -1
                                            else -> 0
                                        })
                                    .coerceIn(0, 2)
                            drag = 0f
                        },
                    )
            ) {
                Box(
                    Modifier.align(Alignment.CenterHorizontally)
                        .padding(top = 10.dp, bottom = 12.dp)
                        .size(38.dp, 4.dp)
                        .background(Color.LightGray, CircleShape)
                )
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf("热门帖子", "附近最新", "高赞避坑").forEachIndexed { i, t ->
                        Column(
                            Modifier.clickable {
                                order = i
                                if (level == 0) level = 1
                            }
                        ) {
                            Label(
                                t,
                                if (i == order) 18 else 14,
                                if (i == order) Ink else Gray,
                                true,
                            )
                            if (i == order)
                                Spacer(Modifier.size(30.dp, 4.dp).background(Lime, CircleShape))
                        }
                    }
                }
            }
            if (items.isEmpty())
                Label("这里还没有相关日记", color = Gray, modifier = Modifier.padding(22.dp))
            Wall(s, items, bottomSpace = DockHeight + 24.dp)
        }
        if (level < 2)
            selected?.let { e ->
                Row(
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = height * fraction + 6.dp, start = 10.dp, end = 10.dp)
                        .background(Color.White, Round)
                        .clickable { s.read(e) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Photo(e.image, Modifier.size(50.dp).clip(Round), e.photos.firstOrNull())
                    Column(Modifier.weight(1f)) {
                        Label(e.title, bold = true, lines = 1)
                        Label(s.distanceLabel(e.lat, e.lng, e.city) + " · 查看详情", 12, Gray)
                    }
                    Action("＋ 行程备选") { s.add(e) }
                }
            }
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
                            body = listOf(poi.city, poi.district, poi.address).filter { it.isNotBlank() }.joinToString(" · "),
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
    focusTarget: LatLng? = null,
    focusToken: Int = 0,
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
    BoxWithConstraints(Modifier.fillMaxSize().clip(Round)) {
        if (enabled) {
            // 45m Snap-to-Spot grouping on explore map so co-located posts show an accurate count badge
            val groupedPins =
                remember(items, route) {
                    if (route) {
                        items.mapIndexed { i, e ->
                            MapPinItem(
                                id = e.id,
                                title = e.place,
                                imageResId = null,
                                authorName = e.author,
                                categoryLabel = e.tag,
                                cardAccentColor = 0xff306553.toInt(),
                                lat = e.lat,
                                lng = e.lng,
                                badgeNumber = i + 1,
                            )
                        }
                    } else {
                        val clusters = mutableListOf<MutableList<Entry>>()
                        items.forEach { e ->
                            val hit = clusters.firstOrNull { haversineMeters(it.first().lat, it.first().lng, e.lat, e.lng) <= 45 }
                            if (hit != null) hit.add(e) else clusters.add(mutableListOf(e))
                        }
                        clusters.map { grp ->
                            val top = grp.first()
                            val label = if (grp.size > 1) "${top.tag}·${grp.size}篇" else top.tag
                            MapPinItem(
                                id = top.id,
                                title = top.place,
                                imageResId = top.image,
                                authorName = top.author,
                                categoryLabel = label,
                                cardAccentColor = 0xff306553.toInt(),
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
                cameraTarget = target?.let { it to 15f },
                cameraMoveToken = move,
                showMyLocationDot = s.userLat != null,
                drawRoutePolyline = route,
                routePolyline = routePolyline,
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
        if (!route)
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 42.dp)) {
                Tool(Icons.Rounded.MyLocation, "回到当前位置") {
                    if (!enabled) {
                        zoom = 1f
                        pan = Offset.Zero
                        s.hint("示意地图已回到中心")
                    } else locate.launch(LocationHelper.LOCATION_PERMISSIONS)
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
fun Wall(
    s: Studio,
    items: List<Entry>,
    mine: Boolean = false,
    modifier: Modifier = Modifier,
    bottomSpace: androidx.compose.ui.unit.Dp = 14.dp,
) {
    LazyVerticalStaggeredGrid(
        StaggeredGridCells.Fixed(2),
        modifier,
        contentPadding = PaddingValues(14.dp, 14.dp, 14.dp, bottomSpace),
        verticalItemSpacing = 14.dp,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(items) { i, e ->
            Column(Modifier.clip(Round).background(Color.White).clickable { s.read(e) }) {
                Box {
                    Photo(
                        e.image,
                        Modifier.fillMaxWidth()
                            .aspectRatio(if (i % 3 == 0) .83f else 1.14f)
                            .clip(Round),
                        e.photos.firstOrNull(),
                    )
                    Box(Modifier.align(Alignment.BottomStart).padding(8.dp)) {
                        Tag(
                            if (mine) (if (e.public) "公开" else "私密")
                            else e.place + " · " + s.distanceLabel(e.lat, e.lng, e.city),
                            Ink.copy(.66f),
                            Color.White,
                        )
                    }
                }
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Label(e.title, 15, bold = true, lines = 2)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (mine || e.id.startsWith("local") || e.authorId == s.authUserId) MyAvatar(22, s.data.avatarUrl) else Face(i % 4, 22)
                        Label(
                            if (mine) "我" else e.author,
                            11,
                            Gray,
                            modifier = Modifier.weight(1f).padding(start = 4.dp),
                            lines = 1,
                        )
                        if (!e.public) Label("仅自己可见", 11, Gray)
                        else {
                            val liked = e.id in s.data.likes
                            Label(
                                if (liked) "♥ ${e.hearts()}" else "♡ ${e.hearts()}",
                                12,
                                if (liked) Red else Gray,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Detail(s: Studio) {
    val d = s.data
    var link by remember { mutableStateOf(false) }
    var commentDraft by remember { mutableStateOf("") }
    val own = d.notes.find { it.id == s.selected.id }
    val freshCloud = s.cloudPosts.find { it.id == s.selected.id }
    val e = own ?: freshCloud ?: s.selected
    val comments = s.postComments[e.id].orEmpty()

    LaunchedEffect(e.id) {
        if (!e.id.startsWith("poi_")) s.loadPostComments(e.id)
    }

    Column {
        Bar(e.place.ifBlank { "我的笔记" }, s::back)
        Body(Modifier.weight(1f)) {
            if (e.photos.isEmpty())
                Photo(e.image, Modifier.fillMaxWidth().aspectRatio(1.15f).clip(Round))
            e.photos.forEach {
                Photo(e.image, Modifier.fillMaxWidth().aspectRatio(1f).clip(Round), it)
            }
            Label(e.title, 23, bold = true)
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier.clickable(enabled = own == null && e.authorId.isNotBlank()) {
                        s.openPeerProfile(e.authorId)
                    }
                ) {
                    Tag(
                        if (own != null) "我 · " + if (e.public) "公开" else "私密"
                        else "${e.author} · ${e.tag}  ↗"
                    )
                }
                if (e.address.isNotBlank()) {
                    Label(e.address, 12, Gray, lines = 1, modifier = Modifier.weight(1f))
                }
            }
            if (e.body.isNotBlank() || own == null)
                Label(e.body.ifBlank { "这次在${e.place}慢慢逛了一圈。喜欢这里傍晚的光，留点时间，沿着附近的小路随意走走。" }, 16)
            if (own != null && e.place.isBlank()) {
                Option("关联全国真实地点后可公开", Icons.Rounded.Place) { link = true }
            }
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
            if (!e.id.startsWith("poi_")) {
                HorizontalDivider(color = Fog)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("评论（${maxOf(comments.size, e.commentCount)}）", 16, Ink, true)
                    Label("♥ ${e.hearts()}  ·  ★ ${e.bookmarkCount}", 12, Gray)
                }
                if (comments.isEmpty()) {
                    Label(
                        if (s.commentsLoadingPostId == e.id) "正在加载评论…" else "还没有评论，来说说你的避坑或打卡体验吧～",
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
                                    Photo(R.drawable.art_me, Modifier.size(34.dp).clip(CircleShape), c.authorAvatarUrl)
                                } else if (c.authorAvatarKey.startsWith("visitor_")) {
                                    Face(c.authorAvatarKey.removePrefix("visitor_").toIntOrNull()?.coerceIn(0, 3) ?: 0, 34)
                                } else {
                                    Photo(drawableForKey(c.authorAvatarKey), Modifier.size(34.dp).clip(CircleShape))
                                }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Label(c.authorName, 13, Ink, true)
                                    Label(formatIsoTime(c.createdAt), 11, Gray)
                                    Spacer(Modifier.weight(1f))
                                    if (c.authorId == s.authUserId) {
                                        Label(
                                            "删除",
                                            11,
                                            Red,
                                            modifier = Modifier.clickable { s.deletePostComment(e.id, c.id) },
                                        )
                                    }
                                }
                                Label(c.content, 14, Ink)
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = commentDraft,
                        onValueChange = { commentDraft = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("写一条评论…") },
                        shape = Round,
                        singleLine = true,
                    )
                    Action("发送", bg = Lime) {
                        if (commentDraft.isNotBlank()) {
                            s.addPostComment(e.id, commentDraft)
                            commentDraft = ""
                        }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (own != null)
                Action(if (e.public) "撤回公开" else "公开到探索", Modifier.weight(1f)) {
                    if (e.place.isBlank()) link = true
                    else s.toggleNotePublic(e)
                }
            else {
                Action(if (e.id in d.saved) "已收藏" else "收藏", bg = Sky) {
                    s.toggleSave(e)
                }
                Action(if (e.id in d.likes) "已赞 ${e.hearts()}" else "点赞 ${e.hearts()}", bg = Peach) {
                    s.toggleLike(e)
                }
            }
            if (e.place.isNotBlank()) Action("＋ 加入计划", Modifier.weight(1f)) { s.add(e) }
        }
    }
}
