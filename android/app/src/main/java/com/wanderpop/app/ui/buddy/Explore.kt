package com.wanderpop.app.ui.buddy

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tencent.tencentmap.mapsdk.maps.model.LatLng
import com.wanderpop.app.BuildConfig
import com.wanderpop.app.R
import com.wanderpop.app.core.location.LocationHelper
import com.wanderpop.app.core.map.*
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PopularExploreCities =
    listOf(
        "西安", "北京", "上海", "成都", "大理", "厦门",
        "杭州", "重庆", "广州", "深圳", "南京", "长沙",
        "青岛", "三亚", "苏州", "万宁", "阿勒泰", "拉萨",
    )

private fun LbsPoi.toLiveEntry(fallbackCity: String): Entry {
    val cleanCity = city.ifBlank { fallbackCity }.replace("市", "")
    val cover =
        when {
            cleanCity.contains("西安") -> R.drawable.art_xian
            cleanCity.contains("大理") -> R.drawable.art_dali
            cleanCity.contains("厦门") || cleanCity.contains("三亚") || cleanCity.contains("青岛") -> R.drawable.art_coast
            cleanCity.contains("成都") -> R.drawable.cover_chengdu
            cleanCity.contains("万宁") -> R.drawable.cover_wanning
            cleanCity.contains("阿勒泰") -> R.drawable.cover_altay
            category.contains("咖啡") || category.contains("茶") -> R.drawable.art_cafe
            else -> R.drawable.art_xian
        }
    return Entry(
        title = title,
        place = title,
        image = cover,
        author = "全网地点",
        tag = category.ifBlank { "地点" }.substringBefore(":"),
        lat = lat,
        lng = lng,
        city = cleanCity,
        body = listOf(cleanCity, district, address).filter { it.isNotBlank() }.joinToString(" · "),
        id = "poi_${id.ifBlank { "${title}_${lat}_${lng}" }}",
        address = address,
        district = district,
        likes = 0,
    )
}

private fun matchUgcScore(entry: Entry, query: String): Int {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return 1
    val titleL = entry.title.lowercase()
    val placeL = entry.place.lowercase()
    val cityL = entry.city.lowercase()
    val allL =
        listOf(entry.title, entry.place, entry.city, entry.district, entry.address, entry.body, entry.author, entry.tag)
            .joinToString(" ")
            .lowercase()
    if (placeL == q || titleL == q) return 100
    if (placeL.contains(q) || titleL.contains(q)) return 80
    if (cityL.contains(q)) return 65
    if (allL.contains(q)) return 50
    // 支持分词与小众店模糊召回（例如搜「曲江 咖啡」或「大悦城 悟空」）
    val tokens = q.split(Regex("\\s+")).filter { it.length >= 2 }
    if (tokens.size >= 2 && tokens.all { allL.contains(it) }) return 45
    if (q.length >= 3) {
        val biGrams = (0 until q.length - 1).map { q.substring(it, it + 2) }
        val hitCount = biGrams.count { allL.contains(it) }
        if (hitCount >= (biGrams.size + 1) / 2) return 30 + hitCount * 4
    }
    return 0
}

@Composable
fun Explore(s: Studio) {
    var city by rememberSaveable { mutableStateOf("西安") }
    var query by remember { mutableStateOf("") }
    var search by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    var cities by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var order by rememberSaveable { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Entry?>(null) }
    var showPoiPicker by remember { mutableStateOf(false) }
    var focusCoord by remember { mutableStateOf<LatLng?>(null) }
    var focusToken by remember { mutableIntStateOf(0) }
    var locateToken by remember { mutableIntStateOf(0) }
    // 地图视口中心实时追踪（支撑 Viewport-Biased Spatial Search：拖到哪就优先搜哪！）
    var mapCenter by remember { mutableStateOf<LatLng?>(null) }
    var viewportCity by rememberSaveable { mutableStateOf("西安") }
    var lastGeocodedCenter by remember { mutableStateOf<LatLng?>(null) }
    var userPannedMap by remember { mutableStateOf(false) }
    var cityPickToken by remember { mutableIntStateOf(0) }
    var lastAutoFlownKey by remember { mutableStateOf("") }
    val viewportBucket =
        remember(mapCenter) {
            mapCenter?.let { "${(it.latitude * 33).toInt()}_${(it.longitude * 33).toInt()}" } ?: ""
        }
    val exploreScope = rememberCoroutineScope()
    // tags 是存储值（筛选、排序都用它）；tagLabels 只用于首页筛选条展示
    val tags = remember { listOf("全部", "小众冷门", "室内避雨", "避坑日记", "夜游") }
    val tagLabels = remember { tags.map { tagLabel(it) } }
    val feed = s.exploreEntries()
    val allCities =
        remember(feed) { (feed.map { it.city } + PopularExploreCities).distinct() }

    // 混合地理检索状态：社区小众 UGC 优先 + 知名地标先验 & 用户记忆个性化重排 + 腾讯全国实时 LBS 补全
    var rawLivePois by remember { mutableStateOf<List<LbsPoi>>(emptyList()) }
    var liveSearching by remember { mutableStateOf(false) }
    var rawCityHotPois by remember { mutableStateOf<List<LbsPoi>>(emptyList()) }
    var cityHotLoading by remember { mutableStateOf(false) }

    // 与 s.distanceLabel 使用同一参照点，保证「附近最新」下卡片显示的距离严格递增
    val feedRefLat = s.userLat ?: 34.2190
    val feedRefLng = s.userLng ?: 108.9640
    val items =
        remember(feed, city, viewportCity, mapCenter, query, filter, order, feedRefLat, feedRefLng) {
            val q = query.trim()
            val explicitCity = PlaceRecommender.detectExplicitCityInQuery(q)
            val activeCity = explicitCity ?: viewportCity.ifBlank { city }
            val scored =
                feed.mapNotNull { e ->
                    val tagOk = filter == 0 || e.tag == tags[filter]
                    if (!tagOk) return@mapNotNull null
                    if (q.isNotBlank()) {
                        val base = matchUgcScore(e, q)
                        if (base > 0) {
                            // 视口本地优先加权：拖到哪个区域，同城/当前视口附近社区帖排最前面
                            val sameCityBoost = if (e.city == activeCity) 120 else 0
                            val nearBoost =
                                mapCenter?.let { mc ->
                                    val dm = haversineMeters(mc.latitude, mc.longitude, e.lat, e.lng)
                                    when {
                                        dm <= 5_000 -> 80
                                        dm <= 25_000 -> 45
                                        else -> 0
                                    }
                                } ?: 0
                            e to (base + sameCityBoost + nearBoost)
                        } else null
                    } else {
                        if (e.city != city) return@mapNotNull null
                        if (order == 2 && !isTipOffEntry(e)) return@mapNotNull null
                        e to 1
                    }
                }
            when {
                q.isNotBlank() -> scored.sortedByDescending { it.second }.map { it.first }
                order == 1 ->
                    scored
                        .sortedWith(
                            compareBy<Pair<Entry, Int>> {
                                // 按 600m 距离圈分档（近的排前），同圈内优先展示最新发布的帖子
                                (haversineMeters(feedRefLat, feedRefLng, it.first.lat, it.first.lng) / 600.0).toInt()
                            }.thenByDescending { it.first.createdEpochMs }
                        )
                        .map { it.first }
                order == 2 ->
                    scored
                        .sortedByDescending {
                            it.first.hearts() + it.first.bookmarkCount * 2 + it.first.commentCount * 3
                        }
                        .map { it.first }
                else ->
                    scored
                        .sortedByDescending { it.first.hearts() }
                        .map { it.first }
            }
        }

    // 切换到暂无足够社区帖子的城市（如北京、上海、杭州等）时：
    // 1. 已有知名地标库的城市 0ms 瞬出卡片，后台静默补充腾讯 LBS 周边；
    // 2. 非内置小城才触发一次 fetchCityHotSpots
    LaunchedEffect(city, query) {
        if (query.isNotBlank()) return@LaunchedEffect
        val localCount = feed.count { it.city == city }
        if (localCount < 3) {
            if (!PlaceRecommender.hasCuratedCity(city)) {
                cityHotLoading = true
            }
            val res = SupabaseStore.fetchCityHotSpots(city = city, limit = 10, lat = s.userLat, lng = s.userLng)
            rawCityHotPois = res.getOrDefault(emptyList())
            cityHotLoading = false
        } else {
            rawCityHotPois = emptyList()
            cityHotLoading = false
        }
    }

    // 顶部搜索栏输入关键词或拖动地图到新区域时（Viewport-Biased Spatial Search：优先搜当前地图所在地区，再按需扩展全国！）
    LaunchedEffect(query, viewportCity, viewportBucket) {
        val q = query.trim()
        if (q.isEmpty()) {
            rawLivePois = emptyList()
            liveSearching = false
            return@LaunchedEffect
        }
        val cleanCityQuery = q.removeSuffix("市").removeSuffix("省")
        val explicitCity = PlaceRecommender.detectExplicitCityInQuery(q)
        val nonCityMarketWords =
            setOf("农贸", "古玩", "花鸟", "海鲜", "二手", "跳蚤", "旧货", "大型", "小型", "便利", "社区", "批发", "零售", "综合", "步行", "地下", "网上")
        val isCityQuery =
            cleanCityQuery in PopularExploreCities ||
                (q.endsWith("市") &&
                    cleanCityQuery.length in 2..4 &&
                    cleanCityQuery !in nonCityMarketWords &&
                    !cleanCityQuery.endsWith("超") &&
                    !cleanCityQuery.endsWith("夜") &&
                    !cleanCityQuery.endsWith("早") &&
                    !cleanCityQuery.endsWith("菜"))
        val anchorLat = if (explicitCity == null) (mapCenter?.latitude ?: s.userLat) else null
        val anchorLng = if (explicitCity == null) (mapCenter?.longitude ?: s.userLng) else null

        var activeSearchCity = explicitCity ?: viewportCity.ifBlank { city }
        if (isCityQuery) {
            city = cleanCityQuery
            viewportCity = cleanCityQuery
            activeSearchCity = cleanCityQuery
            userPannedMap = false
        }
        val hasInstantLocal =
            items.isNotEmpty() ||
                PlaceRecommender.hasCuratedCity(cleanCityQuery) ||
                PlaceRecommender.rankLivePois(
                    emptyList(),
                    activeSearchCity,
                    q,
                    s.data.memories,
                    s.data.flags,
                    anchorLat,
                    anchorLng,
                ).isNotEmpty()
        liveSearching = !hasInstantLocal
        delay(120)
        // 若用户刚拖到一座非内置热门城市（如苏州/洛阳/宁波）且立即搜索，先快速逆地理拿到真实城市名，避免沿用旧城市！
        val mc = mapCenter
        if (explicitCity == null && !isCityQuery && mc != null) {
            val needGeo =
                lastGeocodedCenter == null ||
                    haversineMeters(
                        lastGeocodedCenter!!.latitude,
                        lastGeocodedCenter!!.longitude,
                        mc.latitude,
                        mc.longitude,
                    ) > 12_000
            if (needGeo) {
                lastGeocodedCenter = mc
                val geo = SupabaseStore.reverseGeocode(mc.latitude, mc.longitude).getOrNull()
                val detected = geo?.city?.removeSuffix("市")?.removeSuffix("省").orEmpty()
                if (detected.isNotBlank()) {
                    viewportCity = detected
                    activeSearchCity = detected
                }
            }
        }
        val raw =
            if (isCityQuery && PlaceRecommender.hasCuratedCity(cleanCityQuery)) {
                SupabaseStore.searchPois(
                    keyword = "${cleanCityQuery}景点",
                    city = cleanCityQuery,
                    strictCity = true,
                    lat = anchorLat,
                    lng = anchorLng,
                ).getOrDefault(emptyList())
            } else if (isCityQuery) {
                SupabaseStore.fetchCityHotSpots(
                    city = cleanCityQuery,
                    limit = 10,
                    lat = anchorLat,
                    lng = anchorLng,
                ).getOrDefault(emptyList())
            } else {
                // 核心：先严格在「当前地图所在城市 + 地图中心坐标」检索！
                val localHits =
                    SupabaseStore.searchPois(
                        keyword = q,
                        city = activeSearchCity,
                        strictCity = true,
                        lat = anchorLat,
                        lng = anchorLng,
                    ).getOrDefault(emptyList())
                if (localHits.size >= 3) {
                    localHits
                } else {
                    // 本地结果太少（如在西安搜「外滩」或极小众异地店）才自然补全全国结果，本地结果排前
                    val nationHits =
                        SupabaseStore.searchPois(
                            keyword = q,
                            city = "",
                            strictCity = false,
                            lat = anchorLat,
                            lng = anchorLng,
                        ).getOrDefault(emptyList())
                    (localHits + nationHits)
                }
            }
        rawLivePois = raw.distinctBy { "${it.title}_${it.city}" }.take(14)
        liveSearching = false
    }

    // 核心重排：当前地图视口偏置 + 知名度先验 + 用户记忆个性化加权
    val rankedLiveSpots =
        remember(query, city, viewportCity, mapCenter, rawLivePois, rawCityHotPois, items, s.data.memories, s.data.flags) {
            val q = query.trim()
            val explicitCity = PlaceRecommender.detectExplicitCityInQuery(q)
            val activeSearchCity = explicitCity ?: viewportCity.ifBlank { city }
            val showCityFallback = q.isEmpty() && feed.count { it.city == city } < 3
            if (q.isEmpty() && !showCityFallback) {
                emptyList()
            } else {
                val sourceRaw = if (q.isNotEmpty()) rawLivePois else rawCityHotPois
                PlaceRecommender.rankLivePois(
                    rawLbsPois = sourceRaw,
                    cityName = activeSearchCity,
                    query = q,
                    memories = s.data.memories,
                    flags = s.data.flags,
                    viewportLat = if (explicitCity == null) mapCenter?.latitude else null,
                    viewportLng = if (explicitCity == null) mapCenter?.longitude else null,
                ).filter { spot ->
                    items.none { ugc ->
                        ugc.place == spot.poi.title ||
                            haversineMeters(ugc.lat, ugc.lng, spot.poi.lat, spot.poi.lng) <= 60
                    }
                }
            }
        }

    // 并发预取实景图片 URL + 写入本地磁盘缓存，确保「地图悬浮卡片」与「底部推荐卡片」100% 展示同一张真图！
    val context = LocalContext.current
    val resolvedPhotoUrls = remember { mutableStateMapOf<String, String>() }
    val resolvedLocalPhotoPaths = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(rankedLiveSpots) {
        val targets = rankedLiveSpots.take(10)
        if (targets.isEmpty()) return@LaunchedEffect
        kotlinx.coroutines.coroutineScope {
            targets.forEach { spot ->
                val p = spot.poi
                val key = "${p.city.ifBlank { city }}|${p.title}"
                launch {
                    val url =
                        resolvedPhotoUrls[key]
                            ?: PlaceRecommender.cachedPhotoUrl(p.title, p.city.ifBlank { city })
                            ?: PlaceRecommender.resolvePhotoUrl(p.title, p.city.ifBlank { city })
                    if (url.isNotBlank()) {
                        resolvedPhotoUrls[key] = url
                        if (resolvedLocalPhotoPaths[key].isNullOrBlank()) {
                            val localFile = ensureCachedImageFile(context, url)
                            if (!localFile.isNullOrBlank()) {
                                resolvedLocalPhotoPaths[key] = localFile
                            }
                        }
                    }
                }
            }
        }
    }

    // 仅在「用户主动切换城市」或「输入新搜索词且目标不在当前视野」时自动平滑飞镜；手动拖地图时绝不拉回！
    LaunchedEffect(rankedLiveSpots.firstOrNull()?.poi?.id, query, cityPickToken) {
        val top = rankedLiveSpots.firstOrNull()?.poi ?: return@LaunchedEffect
        val q = query.trim()
        val explicitCity = PlaceRecommender.detectExplicitCityInQuery(q)
        val isCityQuery = q.removeSuffix("市") in PopularExploreCities
        val flyKey = "$q|$cityPickToken|$city"
        if (flyKey == lastAutoFlownKey) return@LaunchedEffect
        val shouldFly =
            when {
                q.isEmpty() -> !userPannedMap
                isCityQuery || explicitCity != null -> true
                else -> {
                    val mc = mapCenter
                    mc == null || haversineMeters(mc.latitude, mc.longitude, top.lat, top.lng) > 15_000
                }
            }
        if (shouldFly) {
            lastAutoFlownKey = flyKey
            focusCoord = LatLng(top.lat, top.lng)
            focusToken++
        }
    }

    val mapEntries =
        remember(items, rankedLiveSpots, city, selected, resolvedPhotoUrls.toMap(), resolvedLocalPhotoPaths.toMap()) {
            val liveEntries =
                rankedLiveSpots.take(10).map { spot ->
                    val p = spot.poi
                    val key = "${p.city.ifBlank { city }}|${p.title}"
                    val photoSrc = resolvedLocalPhotoPaths[key] ?: resolvedPhotoUrls[key]
                    p.toLiveEntry(city).copy(
                        body = spot.highlight,
                        photos = listOfNotNull(photoSrc?.takeIf { it.isNotBlank() }),
                    )
                }
            val base = items + liveEntries
            val sel = selected
            if (sel != null && base.none { it.id == sel.id }) base + sel else base
        }

    LaunchedEffect(items) { selected = null }
    var level by rememberSaveable { mutableIntStateOf(1) }
    val topOverlayPaddingPx = with(LocalDensity.current) { 116.dp.roundToPx() }
    val searchFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    fun dismissInput(forceCollapse: Boolean = false) {
        focusManager.clearFocus()
        keyboard?.hide()
        if (forceCollapse || query.isBlank()) {
            if (forceCollapse) query = ""
            search = false
        }
    }

    LaunchedEffect(search) {
        if (search) {
            runCatching { searchFocusRequester.requestFocus() }
        } else {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    // 切去其他 Tab 或进入子页面时，自动退出搜索并收起输入法，返回首页永远保持清爽正常态
    LaunchedEffect(s.tab, s.stack.size) {
        if (s.tab != 0 || s.stack.isNotEmpty()) {
            dismissInput(forceCollapse = true)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            focusManager.clearFocus()
            keyboard?.hide()
            query = ""
            search = false
        }
    }
    BackHandler(enabled = search) {
        dismissInput(forceCollapse = true)
    }

    Box(Modifier.fillMaxSize()) {
        MapDraggableSheetScaffold(
            sheetLevel = level,
            onSheetLevelChange = {
                level = it
                if (searchFocused || (search && query.isBlank())) dismissInput()
            },
            peekRatio = 0.15f,
            halfRatio = 0.48f,
            expandedRatio = 0.87f,
            sheetColor = Milk,
            sheetCornerRadius = 24.dp,
            mapContent = { bottomPadPx ->
                TravelMap(
                    s = s,
                    items = mapEntries,
                    selected = selected,
                    route = false,
                    focusTarget = focusCoord,
                    focusToken = focusToken,
                    locateToken = locateToken,
                    autoFitBounds = !userPannedMap,
                    mapTopPaddingPx = topOverlayPaddingPx,
                    mapBottomPaddingPx = bottomPadPx,
                    onCameraSettled = { center, _ ->
                        val prev = mapCenter
                        mapCenter = center
                        if (prev != null && haversineMeters(prev.latitude, prev.longitude, center.latitude, center.longitude) > 350) {
                            userPannedMap = true
                        }
                        val instantCity = PlaceRecommender.inferNearestCuratedCity(center.latitude, center.longitude)
                        if (instantCity != null && instantCity != viewportCity) {
                            viewportCity = instantCity
                            city = instantCity
                        }
                        val movedFar =
                            lastGeocodedCenter == null ||
                                haversineMeters(
                                    lastGeocodedCenter!!.latitude,
                                    lastGeocodedCenter!!.longitude,
                                    center.latitude,
                                    center.longitude,
                                ) > 12_000
                        if (movedFar) {
                            lastGeocodedCenter = center
                            exploreScope.launch {
                                val geo = SupabaseStore.reverseGeocode(center.latitude, center.longitude).getOrNull()
                                val detected = geo?.city?.removeSuffix("市")?.removeSuffix("省").orEmpty()
                                if (detected.isNotBlank() && detected != viewportCity) {
                                    viewportCity = detected
                                    city = detected
                                }
                            }
                        }
                    },
                    onCityDetected = { detected ->
                        if (detected.isNotBlank() && detected != city) {
                            s.hint("当前位于 $detected")
                        }
                    },
                ) { tapped ->
                    if (tapped == null) {
                        // 点击地图空白：若正在输入先收起输入法（空文本直接还原搜索图标）；若已收起输入法且再点空白，自动收起搜索栏
                        val wasSelected = selected != null
                        selected = null
                        if (search) {
                            if (searchFocused) {
                                dismissInput(forceCollapse = query.isBlank())
                            } else if (!wasSelected) {
                                dismissInput(forceCollapse = true)
                            }
                        } else {
                            focusManager.clearFocus()
                            keyboard?.hide()
                        }
                    } else {
                        dismissInput()
                        selected = tapped
                    }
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
                            val displayCity = PlaceRecommender.detectExplicitCityInQuery(query) ?: viewportCity.ifBlank { city }
                            Box {
                                Row(
                                    Modifier.clip(CircleShape)
                                        .clickable {
                                            dismissInput()
                                            cities = true
                                        }
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Label(displayCity, 17, Ink, true)
                                    Icon(Icons.Rounded.KeyboardArrowDown, "切换城市", Modifier.size(18.dp), Ink)
                                }
                                DropdownMenu(cities, { cities = false }) {
                                    allCities.forEach { cName ->
                                        val isCur = cName == displayCity
                                        val postCnt = feed.count { it.city == cName }
                                        DropdownMenuItem(
                                            text = {
                                                Row(
                                                    Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Label(
                                                        if (isCur) "✓ $cName" else cName,
                                                        14,
                                                        if (isCur) Pine else Ink,
                                                        isCur,
                                                    )
                                                    if (postCnt > 0) {
                                                        Label(" · ${postCnt}篇", 11, Gray)
                                                    }
                                                }
                                            },
                                            onClick = {
                                                city = cName
                                                viewportCity = cName
                                                userPannedMap = false
                                                cityPickToken++
                                                cities = false
                                                filter = 0
                                                order = 0
                                                dismissInput(forceCollapse = true)
                                            },
                                        )
                                    }
                                }
                            }
                            // Inline morphing search button -> pill search bar
                            val searchBorderColor by
                                animateColorAsState(
                                    if (search) Pine.copy(.32f) else Hairline,
                                    label = "searchBorder",
                                )
                            Row(
                                Modifier.then(if (search) Modifier.weight(1f) else Modifier)
                                    .height(42.dp)
                                    .animateContentSize(
                                        animationSpec =
                                            spring(
                                                dampingRatio = Spring.DampingRatioLowBouncy,
                                                stiffness = Spring.StiffnessMediumLow,
                                            )
                                    )
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .border(1.dp, searchBorderColor, CircleShape)
                                    .then(
                                        if (!search)
                                            Modifier.clickable {
                                                search = true
                                                query = ""
                                            }
                                        else Modifier
                                    )
                                    .padding(horizontal = if (search) 12.dp else 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Search,
                                    "搜索",
                                    Modifier.size(20.dp),
                                    if (search) Pine else Ink,
                                )
                                if (search) {
                                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                        if (query.isEmpty()) {
                                            Label("在${viewportCity.ifBlank { city }}搜景点、小店、日记", 13, Gray, lines = 1)
                                        }
                                        BasicTextField(
                                            value = query,
                                            onValueChange = { query = it },
                                            singleLine = true,
                                            textStyle = TextStyle(color = Ink, fontSize = 13.5.sp),
                                            cursorBrush = SolidColor(Pine),
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                            keyboardActions =
                                                KeyboardActions(
                                                    onSearch = { dismissInput() },
                                                    onDone = { dismissInput() },
                                                ),
                                            modifier =
                                                Modifier.fillMaxWidth()
                                                    .focusRequester(searchFocusRequester)
                                                    .onFocusChanged { searchFocused = it.isFocused },
                                        )
                                    }
                                    Row(
                                        Modifier.clip(CircleShape)
                                            .background(Mint)
                                            .clickable { showPoiPicker = true }
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.TravelExplore,
                                            "全国地点",
                                            Modifier.size(13.dp),
                                            Leaf,
                                        )
                                        Label("全国", 11, Leaf, true, lines = 1)
                                    }
                                    Box(
                                        Modifier.size(24.dp)
                                            .clip(CircleShape)
                                            .background(Fog)
                                            .clickable {
                                                if (query.isNotEmpty()) {
                                                    query = ""
                                                } else {
                                                    search = false
                                                }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            "关闭搜索",
                                            Modifier.size(14.dp),
                                            Gray,
                                        )
                                    }
                                }
                            }
                            if (!search) {
                                Spacer(Modifier.weight(1f))
                            }
                            // Right CTA: full pill normally -> smoothly shrinks into a 42dp circle icon when searching!
                            Row(
                                Modifier.height(42.dp)
                                    .widthIn(min = 42.dp)
                                    .animateContentSize(
                                        animationSpec =
                                            spring(
                                                dampingRatio = Spring.DampingRatioLowBouncy,
                                                stiffness = Spring.StiffnessMediumLow,
                                            )
                                    )
                                    .clip(CircleShape)
                                    .background(Pine)
                                    .clickable {
                                        s.draftStop = null
                                        s.draftEntry = null
                                        s.draftCity = city
                                        s.open("创建计划")
                                    }
                                    .padding(horizontal = if (search) 11.dp else 15.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.AddLocationAlt,
                                    "创建出行计划",
                                    Modifier.size(if (search) 20.dp else 16.dp),
                                    Color.White,
                                )
                                AnimatedVisibility(
                                    visible = !search,
                                    enter =
                                        fadeIn(spring(stiffness = Spring.StiffnessMedium)) +
                                            expandHorizontally(
                                                spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = Spring.StiffnessMedium,
                                                )
                                            ),
                                    exit =
                                        fadeOut(spring(stiffness = Spring.StiffnessMedium)) +
                                            shrinkHorizontally(
                                                spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = Spring.StiffnessMedium,
                                                )
                                            ),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Spacer(Modifier.width(6.dp))
                                        Label("创建出行计划", 13, Color.White, true, lines = 1)
                                    }
                                }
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
                            Choices(tagLabels, filter, trailingPadding = 24.dp) {
                                dismissInput()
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
                            dismissInput()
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
                            val totalCount = items.size + rankedLiveSpots.size
                            val badgeCity = PlaceRecommender.detectExplicitCityInQuery(query) ?: viewportCity.ifBlank { city }
                            Label("$badgeCity · $totalCount 处探索", 12, Ink, true)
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
                Column(
                    Modifier.fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (searchFocused || (search && query.isBlank())) dismissInput()
                        }
                        .then(dragMod)
                ) {
                    Box(
                        Modifier.align(Alignment.CenterHorizontally)
                            .padding(top = 10.dp, bottom = 10.dp)
                            .size(38.dp, 4.dp)
                            .background(Color(0xffbad8ee), CircleShape)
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
                                    if (i == 2) filter = 0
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
                val isSearchingNow = query.isNotBlank()
                val showLiveSection = rankedLiveSpots.isNotEmpty() || liveSearching || cityHotLoading
                if (items.isNotEmpty() && !showLiveSection) {
                    Column(Modifier.fillMaxSize()) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            when (order) {
                                0 -> {
                                    Tag("热度榜", Peach, Color(0xffc95a2b))
                                    Label("按点赞热度从高到低 · 共 ${items.size} 篇", 12, Gray, lines = 1)
                                }
                                1 -> {
                                    Tag("近者优先", Sky, Leaf)
                                    Label("按距离分档由近到远，同圈看最新发布", 12, Gray, lines = 1)
                                }
                                else -> {
                                    Tag("避坑精选", Mint, Leaf)
                                    Label("只显示避坑攻略帖 · 按热度与口碑排序（${items.size} 篇）", 12, Gray, lines = 1)
                                }
                            }
                        }
                        Wall(
                            s,
                            items,
                            bottomSpace = extraBottomPadding + 20.dp,
                            mode = order,
                            refLat = feedRefLat,
                            refLng = feedRefLng,
                        )
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp)
                            .padding(top = 6.dp, bottom = extraBottomPadding + 28.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // 1. 社区私藏小众帖子永远优先置顶展示（传统地图搜不到的私藏小店/小巷/机位由我们的帖子先露出来！）
                        if (items.isNotEmpty()) {
                            Row(
                                Modifier.fillMaxWidth().padding(top = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Tag("社区私藏 · 小众发现", Mint, Leaf)
                                Label("匹配到 ${items.size} 篇旅友实拍帖", 12, Gray)
                            }
                            items.chunked(2).forEach { pair ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    pair.forEach { e ->
                                        Box(Modifier.weight(1f)) {
                                            CardItem(s, e)
                                        }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        } else if (isSearchingNow && !liveSearching && rankedLiveSpots.isEmpty()) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White)
                                    .border(1.dp, Hairline, RoundedCornerShape(16.dp))
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Label("暂未找到「${query.trim()}」的相关帖子或地点", 15, Ink, true)
                                Label("试试换个关键词，或直接点下方去记录这个私藏小地方～", 13, Gray)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Action("清空搜索", bg = Fog) { query = "" }
                                    Action("去发首篇打卡", bg = Pine) {
                                        s.draftEntry =
                                            Entry(
                                                title = query.trim(),
                                                place = query.trim(),
                                                image = R.drawable.art_xian,
                                                author = s.data.user,
                                                tag = "小众冷门",
                                                lat = s.userLat ?: 34.2155,
                                                lng = s.userLng ?: 108.9648,
                                                city = city,
                                                body = "",
                                            )
                                        s.open("记笔记")
                                    }
                                }
                            }
                        }

                        // 2. 知名度先验 + 用户记忆个性化推荐 + 实时实拍图卡片
                        if (liveSearching || cityHotLoading) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White)
                                    .border(1.dp, Hairline, RoundedCornerShape(14.dp))
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Pine,
                                )
                                Label(
                                    if (isSearchingNow) "正在结合地标知名度与你的偏好检索「${query.trim()}」…"
                                    else "正在加载 $city 精选必去地标…",
                                    13,
                                    Gray,
                                )
                            }
                        } else if (rankedLiveSpots.isNotEmpty()) {
                            val hasPersonalizedHits = rankedLiveSpots.any { it.isPersonalized }
                            Row(
                                Modifier.fillMaxWidth().padding(top = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Tag(
                                    if (hasPersonalizedHits) "为你个性精选" else "经典必去 TOP",
                                    if (hasPersonalizedHits) Peach else Sky,
                                    if (hasPersonalizedHits) Color(0xffc95a2b) else Leaf,
                                )
                                Label(
                                    if (isSearchingNow) {
                                        val area = PlaceRecommender.detectExplicitCityInQuery(query) ?: viewportCity.ifBlank { city }
                                        "优先展示「$area」当前区域结果"
                                    } else if (hasPersonalizedHits) "已按地标知名度 + 你的旅行记忆智能排序"
                                    else "按地标知名度为你优选 ${rankedLiveSpots.size} 处热门去处",
                                    12,
                                    Gray,
                                    lines = 1,
                                )
                            }
                            rankedLiveSpots.forEachIndexed { idx, spot ->
                                val key = "${spot.poi.city.ifBlank { city }}|${spot.poi.title}"
                                LiveRecommendedSpotCard(
                                    spot = spot,
                                    rankIndex = idx,
                                    city = viewportCity.ifBlank { city },
                                    prefetchedPhoto = resolvedLocalPhotoPaths[key] ?: resolvedPhotoUrls[key],
                                    userLat = mapCenter?.latitude ?: s.userLat,
                                    userLng = mapCenter?.longitude ?: s.userLng,
                                    onLocate = { liveEntry ->
                                        dismissInput()
                                        if (spot.poi.city.isNotBlank()) {
                                            val cleanC = spot.poi.city.cityName()
                                            city = cleanC
                                            viewportCity = cleanC
                                        }
                                        focusCoord = LatLng(spot.poi.lat, spot.poi.lng)
                                        focusToken++
                                        selected = liveEntry
                                        level = 0
                                        s.hint("已定位到 ${spot.poi.title}")
                                    },
                                    onAddPlan = { liveEntry -> s.add(liveEntry) },
                                    onWritePost = { liveEntry ->
                                        s.draftEntry = liveEntry
                                        s.open("记笔记")
                                    },
                                )
                            }
                        }
                    }
                }
            },
        )
        if (showPoiPicker) {
            PoiSearchDialog(
                cityHint = viewportCity.ifBlank { city },
                userLat = s.userLat,
                userLng = s.userLng,
                title = "搜索全国真实地点",
                onDismiss = { showPoiPicker = false },
                onSelect = { poi ->
                    val cleanPoiCity = poi.city.cityName()
                    if (cleanPoiCity.isNotBlank()) {
                        city = cleanPoiCity
                        viewportCity = cleanPoiCity
                    }
                    mapCenter = LatLng(poi.lat, poi.lng)
                    focusCoord = LatLng(poi.lat, poi.lng)
                    focusToken++
                    selected =
                        Entry(
                            title = poi.title,
                            place = poi.title,
                            image = R.drawable.art_xian,
                            author = "实景地点",
                            tag = poi.category.ifBlank { "地点" }.substringBefore(":"),
                            lat = poi.lat,
                            lng = poi.lng,
                            city = cleanPoiCity.ifBlank { city },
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
    autoFitBounds: Boolean = true,
    mapTopPaddingPx: Int = 0,
    mapBottomPaddingPx: Int = 0,
    onCameraSettled: ((LatLng, Float) -> Unit)? = null,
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
    // 并发为所有含远程图片的地图标点预热本地磁盘路径，确保地图卡片直接渲染高清实拍图（零回退默认插图）
    val mapLocalPhotoByUrl = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(items) {
        val remoteUrls =
            items.mapNotNull { it.photos.firstOrNull() }
                .filter { it.startsWith("http://") || it.startsWith("https://") }
                .distinct()
                .filter { mapLocalPhotoByUrl[it].isNullOrBlank() }
        if (remoteUrls.isEmpty()) return@LaunchedEffect
        kotlinx.coroutines.coroutineScope {
            remoteUrls.forEach { url ->
                launch {
                    val localPath = ensureCachedImageFile(context, url)
                    if (!localPath.isNullOrBlank()) {
                        mapLocalPhotoByUrl[url] = localPath
                    }
                }
            }
        }
    }
    val mapLocalPhotoSnapshot = mapLocalPhotoByUrl.toMap()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (enabled) {
            // 260m anti-overlap clustering on explore map + cap to top 6 clusters so photo cards stay readable!
            val groupedPins =
                remember(items, route, pinColors, selected?.id, mapLocalPhotoSnapshot) {
                    if (route) {
                        items.mapIndexed { i, e ->
                            MapPinItem(
                                id = e.id,
                                title = e.place,
                                imageResId = null,
                                authorName = e.author,
                                categoryLabel = tagLabel(e.tag),
                                cardAccentColor = pinColors.getOrNull(i) ?: 0xff1893f6.toInt(),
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
                            val shownTag = tagLabel(top.tag)
                            val label = if (grp.size > 1) "$shownTag·${grp.size}篇" else shownTag
                            val rawPhoto = top.photos.firstOrNull()
                            val resolvedFile =
                                when {
                                    rawPhoto.isNullOrBlank() -> null
                                    rawPhoto.startsWith("http://") || rawPhoto.startsWith("https://") ->
                                        mapLocalPhotoSnapshot[rawPhoto]
                                    else -> rawPhoto
                                }
                            MapPinItem(
                                id = top.id,
                                title = top.place,
                                imageResId = top.image,
                                imageFilePath = resolvedFile,
                                authorName = top.author,
                                categoryLabel = label,
                                cardAccentColor = 0xff1893f6.toInt(),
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
                autoFitBounds = autoFitBounds,
                mapTopPaddingPx = mapTopPaddingPx,
                mapBottomPaddingPx = mapBottomPaddingPx,
                onCameraSettled = onCameraSettled,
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

fun Entry.hearts() =
    if (likes >= 0) likes
    else if (id.startsWith("local") || id.startsWith("post_")) 0
    else (186 - stop().coerceAtLeast(0) * 11)

fun Entry.distance() = "${(stop().coerceAtLeast(0)+1)*260} m"

/** 高赞避坑页签的识别规则：标签或正文包含避坑/排队/预约等干货信息 */
private fun isTipOffEntry(e: Entry): Boolean {
    if (e.tag == "避坑日记") return true
    val keys = listOf("避坑", "避雷", "别买", "别挤", "排队", "预约", "门票", "免票", "免费")
    return keys.any { e.title.contains(it) || e.body.contains(it) }
}

private fun entryFreshLabel(epochMs: Long): String {
    if (epochMs <= 0L) return "近期发布"
    val diff = (System.currentTimeMillis() - epochMs).coerceAtLeast(0L)
    return when {
        diff < 3_600_000L -> "${(diff / 60_000L).coerceAtLeast(1)}分钟前"
        diff < 86_400_000L -> "${diff / 3_600_000L}小时前"
        diff < 172_800_000L -> "昨天"
        else -> "${diff / 86_400_000L}天前"
    }
}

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
private fun LiveRecommendedSpotCard(
    spot: RankedLiveSpot,
    rankIndex: Int,
    city: String,
    prefetchedPhoto: String? = null,
    userLat: Double?,
    userLng: Double?,
    onLocate: (Entry) -> Unit,
    onAddPlan: (Entry) -> Unit,
    onWritePost: (Entry) -> Unit,
) {
    val poi = spot.poi
    val resolvedPhotoUrl by
        produceState<String?>(initialValue = prefetchedPhoto, key1 = poi.title, key2 = poi.city, key3 = prefetchedPhoto) {
            if (!prefetchedPhoto.isNullOrBlank()) {
                value = prefetchedPhoto
            } else {
                value = PlaceRecommender.resolvePhotoUrl(poi.title, poi.city.ifBlank { city })
            }
        }
    val liveEntry =
        remember(poi, resolvedPhotoUrl, spot.highlight) {
            val base = poi.toLiveEntry(city)
            base.copy(
                body = spot.highlight,
                photos = listOfNotNull(resolvedPhotoUrl?.takeIf { it.isNotBlank() }),
            )
        }
    val distLabel =
        if (userLat != null && userLng != null) {
            val m = haversineMeters(userLat, userLng, poi.lat, poi.lng)
            if (m < 80_000) formatDistanceMeters(m) else poi.district.ifBlank { poi.city }
        } else poi.district.ifBlank { poi.city }

    Column(
        Modifier.fillMaxWidth()
            .shadow(4.dp, RoundedCornerShape(18.dp), ambientColor = Pine.copy(.10f), spotColor = Pine.copy(.10f))
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .border(
                width = if (spot.isPersonalized) 1.dp else 0.8.dp,
                color = if (spot.isPersonalized) Color(0xffffc8ae) else Hairline,
                shape = RoundedCornerShape(18.dp),
            )
            .clickable { onLocate(liveEntry) }
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(11.dp),
            verticalAlignment = Alignment.Top,
        ) {
            // 左侧高清实景图（百度百科官方实拍 / Bing 缩略图实时解析 + 磁盘缓存）
            Box(
                Modifier.size(94.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Fog)
            ) {
                Photo(
                    res = liveEntry.image,
                    modifier = Modifier.fillMaxSize(),
                    file = resolvedPhotoUrl,
                )
                if (rankIndex < 3) {
                    Box(
                        Modifier.align(Alignment.TopStart)
                            .padding(5.dp)
                            .clip(CircleShape)
                            .background(
                                when (rankIndex) {
                                    0 -> Color(0xffff6b35)
                                    1 -> Pine
                                    else -> Color(0xff0ea5e9)
                                }
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Label("TOP ${rankIndex + 1}", 9, Color.White, true, lines = 1)
                    }
                }
            }
            // 右侧地标名 + 个性化/知名度标签 + 亮点介绍
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Label(poi.title, 15, Ink, true, Modifier.weight(1f), lines = 1)
                    if (distLabel.isNotBlank()) {
                        Tag(distLabel, Wash, Leaf)
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Tag(
                        spot.reasonBadge,
                        if (spot.isPersonalized) Peach else Mint,
                        if (spot.isPersonalized) Color(0xffc95a2b) else Leaf,
                    )
                    if (poi.category.isNotBlank() && !spot.reasonBadge.contains(poi.category.substringBefore(":"))) {
                        Tag(poi.category.substringBefore(":"), Fog, Gray)
                    }
                }
                Label(spot.highlight, 12, Gray, lines = 2)
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.clip(CircleShape)
                    .background(Wash)
                    .clickable { onLocate(liveEntry) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(Icons.Rounded.Place, null, Modifier.size(13.dp), Pine)
                Label("看位置", 11, Leaf, true)
            }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.clip(CircleShape)
                    .background(Mint)
                    .clickable { onAddPlan(liveEntry) }
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label("＋ 加入行程", 12, Leaf, true)
            }
            Row(
                Modifier.clip(CircleShape)
                    .background(Pine)
                    .clickable { onWritePost(liveEntry) }
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label("写首篇打卡", 12, Color.White, true)
            }
        }
    }
}

@Composable
private fun CardItem(
    s: Studio,
    e: Entry,
    index: Int = 0,
    mine: Boolean = false,
    mode: Int = -1,
    refLat: Double = 34.2190,
    refLng: Double = 108.9640,
) {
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
                        when (index % 4) {
                            0,
                            3 -> .85f
                            1 -> .96f
                            else -> 1.12f
                        }
                    ),
                e.photos.firstOrNull(),
            )
            if (!mine && mode in 0..2) {
                Box(Modifier.align(Alignment.TopStart).padding(7.dp)) {
                    when {
                        mode == 0 && index < 3 ->
                            Tag(
                                "TOP ${index + 1}",
                                if (index == 0) Color(0xffef5b3f) else Color(0xffffd8b8),
                                if (index == 0) Color.White else Color(0xffb54916),
                            )
                        mode == 1 -> {
                            val dm = haversineMeters(refLat, refLng, e.lat, e.lng)
                            Tag(
                                if (dm < 1000) "${dm.toInt()} m" else "%.1f km".format(dm / 1000.0),
                                Pine,
                                Color.White,
                            )
                        }
                        mode == 2 -> Tag("避坑攻略", Color(0xffffefe6), Color(0xffc95a2b))
                    }
                }
            }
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
                    if (mode == 1) {
                        Label(entryFreshLabel(e.createdEpochMs), 11, Pine, true, Modifier.padding(end = 6.dp), lines = 1)
                    }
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

@Composable
fun Wall(
    s: Studio,
    items: List<Entry>,
    mine: Boolean = false,
    modifier: Modifier = Modifier,
    bottomSpace: androidx.compose.ui.unit.Dp = 14.dp,
    mode: Int = -1,
    refLat: Double = 34.2190,
    refLng: Double = 108.9640,
) {
    LazyVerticalStaggeredGrid(
        StaggeredGridCells.Fixed(2),
        modifier.background(Milk),
        contentPadding = PaddingValues(14.dp, 8.dp, 14.dp, bottomSpace),
        verticalItemSpacing = 10.dp,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(items) { i, e ->
            CardItem(s, e, index = i, mine = mine, mode = mode, refLat = refLat, refLng = refLng)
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

@OptIn(ExperimentalMaterial3Api::class)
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
                if (e.tag.isNotBlank()) Label("#" + tagLabel(e.tag), 15, Leaf, true)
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
    if (writing) {
        ModalBottomSheet(
            onDismissRequest = { writing = false },
            containerColor = Color.White,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label("写评论", 17, Ink, true, Modifier.weight(1f))
                    TextButton(onClick = { writing = false }) { Text("取消", color = Gray) }
                }
                OutlinedTextField(
                    value = commentDraft,
                    onValueChange = { commentDraft = it.take(240) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("说说你的真实体验或避坑建议…") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Pine,
                            unfocusedBorderColor = Hairline,
                            focusedContainerColor = Wash,
                            unfocusedContainerColor = Wash,
                        ),
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label("${commentDraft.length}/240", 11, Gray, modifier = Modifier.weight(1f))
                    Box(
                        Modifier.clip(CircleShape)
                            .background(if (commentDraft.isNotBlank()) Pine else Fog)
                            .clickable(enabled = commentDraft.isNotBlank()) {
                                s.addPostComment(e.id, commentDraft.trim())
                                commentDraft = ""
                                writing = false
                            }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        Label("发送评论", 14, if (commentDraft.isNotBlank()) Color.White else Gray, true)
                    }
                }
            }
        }
    }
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
