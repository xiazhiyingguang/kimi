package com.wanderpop.app.core.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tencent.tencentmap.mapsdk.maps.TencentMap
import com.tencent.tencentmap.mapsdk.maps.TencentMapInitializer
import com.tencent.tencentmap.mapsdk.maps.CameraUpdateFactory
import com.tencent.tencentmap.mapsdk.maps.MapView
import com.tencent.tencentmap.mapsdk.maps.TextureMapView
import com.tencent.tencentmap.mapsdk.maps.model.BitmapDescriptor
import com.tencent.tencentmap.mapsdk.maps.model.BitmapDescriptorFactory
import com.tencent.tencentmap.mapsdk.maps.model.CameraPosition
import com.tencent.tencentmap.mapsdk.maps.model.LatLng
import com.tencent.tencentmap.mapsdk.maps.model.LatLngBounds
import com.tencent.tencentmap.mapsdk.maps.model.MarkerOptions
import com.tencent.tencentmap.mapsdk.maps.model.PolylineOptions
import com.wanderpop.app.core.location.LocationHelper
import com.wanderpop.app.data.model.SpotBucket
import java.io.File
import com.wanderpop.app.BuildConfig
import com.wanderpop.app.R
import com.wanderpop.app.ui.theme.CoralPrimary
import com.wanderpop.app.ui.theme.HairlineBorder
import com.wanderpop.app.ui.theme.InkPrimary
import com.wanderpop.app.ui.theme.SurfaceWhite

data class MapPinItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val categoryLabel: String = "",
    val authorName: String = "",
    val cardBgColor: Int = 0xFFFFFFFF.toInt(),
    val cardAccentColor: Int = 0xFF1893F6.toInt(),
    @DrawableRes val imageResId: Int? = null,
    val imageFilePath: String? = null,
    val lat: Double,
    val lng: Double,
    val badgeNumber: Int? = null
)

data class MapRouteSegment(
    val points: List<LatLng>,
    val color: Int,
    val width: Float = 12f,
)

data class MapDayBadge(
    val dayNumber: Int,
    val title: String,
    val subtitle: String,
    val color: Int,
    val lat: Double,
    val lng: Double,
)

@DrawableRes
fun coverDrawableForName(name: String): Int = when {
    name.contains("spot_dayanta") || name.contains("大雁塔") -> R.drawable.spot_dayanta
    name.contains("spot_datang") || name.contains("不夜城") || name.contains("密盒") -> R.drawable.spot_datang
    name.contains("spot_changan12") || name.contains("十二时辰") -> R.drawable.spot_changan12
    name.contains("spot_furong") || name.contains("芙蓉园") || name.contains("紫云楼") -> R.drawable.spot_furong
    name.contains("spot_coffee") || name.contains("咖啡") -> R.drawable.spot_coffee
    name.contains("spot_rooftop") || name.contains("大悦城") || name.contains("悟空") -> R.drawable.spot_rooftop
    name.contains("spot_roujiamo") || name.contains("肉夹馍") || name.contains("翠华") -> R.drawable.spot_roujiamo
    name.contains("altay") || name.contains("阿勒泰") -> R.drawable.cover_altay
    name.contains("chengdu") || name.contains("成都") -> R.drawable.cover_chengdu
    name.contains("xiamen") || name.contains("厦门") -> R.drawable.cover_xiamen
    name.contains("kyoto") || name.contains("京都") -> R.drawable.cover_kyoto
    name.contains("wanning") || name.contains("万宁") || name.contains("三亚") -> R.drawable.cover_wanning
    else -> R.drawable.cover_dali
}

private val tencentMapInitLock = Any()

private fun ensureTencentMapInitialized(context: Context) {
    val appContext = context.applicationContext
    synchronized(tencentMapInitLock) {
        if (!TencentMapInitializer.getAgreePrivacy()) {
            TencentMapInitializer.setAgreePrivacy(appContext, true)
            TencentMapInitializer.start(appContext)
        }
    }
}

@Composable
fun TencentMapComposeView(
    pins: List<MapPinItem>,
    selectedPinId: String?,
    onPinSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    onMapClick: () -> Unit = {},
    cameraResetToken: Int = 0,
    cameraTarget: Pair<LatLng, Float>? = null,
    cameraMoveToken: Int = 0,
    showMyLocationDot: Boolean = false,
    onMyLocationChanged: ((LatLng) -> Unit)? = null,
    drawRoutePolyline: Boolean = false,
    routePolyline: List<LatLng> = emptyList(),
    routeSegments: List<MapRouteSegment> = emptyList(),
    dayBadges: List<MapDayBadge> = emptyList(),
    onDayBadgeClick: (Int) -> Unit = {},
    autoFitBounds: Boolean = true,
    mapTopPaddingPx: Int = 0,
    mapBottomPaddingPx: Int = 0,
    defaultCenter: LatLng = LatLng(34.2175, 108.9665),
    defaultZoom: Float = 14.5f,
    interactive: Boolean = true,
    onCameraSettled: ((LatLng, Float) -> Unit)? = null,
    onReady: () -> Unit = {},
    onUnavailable: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnSelect by rememberUpdatedState(onPinSelected)
    val latestOnMapClick by rememberUpdatedState(onMapClick)
    val latestOnMyLoc by rememberUpdatedState(onMyLocationChanged)
    val latestOnDayBadgeClick by rememberUpdatedState(onDayBadgeClick)
    val latestOnCameraSettled by rememberUpdatedState(onCameraSettled)

    var loaded by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val ready by rememberUpdatedState(onReady)
    val unavailable by rememberUpdatedState(onUnavailable)
    fun guard(action: () -> Unit) {
        try {
            action()
        } catch (error: Exception) {
            android.util.Log.e("TravelMap", "Tencent map operation failed", error)
            failed = true
        } catch (error: LinkageError) {
            android.util.Log.e("TravelMap", "Tencent map runtime unavailable", error)
            failed = true
        }
    }

    val mapView = remember(context) {
        var view: MapView? = null
        guard {
            ensureTencentMapInitialized(context)
            val mv = TextureMapView(context)
            val aMap = mv.map ?: error("TencentMap instance is null after initialization")
            aMap.mapType = TencentMap.MAP_TYPE_NORMAL
            aMap.uiSettings.apply {
                isZoomControlsEnabled = false
                isCompassEnabled = false
                isScaleViewEnabled = true
                isMyLocationButtonEnabled = false
                isScrollGesturesEnabled = interactive
                isZoomGesturesEnabled = interactive
                isRotateGesturesEnabled = interactive
                isTiltGesturesEnabled = interactive
            }
            aMap.setOnMarkerClickListener { marker ->
                val tag = marker.tag as? String
                if (tag != null) {
                    if (tag.startsWith("day_badge_")) {
                        tag.removePrefix("day_badge_").toIntOrNull()?.let { latestOnDayBadgeClick(it) }
                    } else {
                        latestOnSelect(tag)
                    }
                }
                true
            }
            aMap.setOnMapClickListener {
                latestOnMapClick()
            }
            aMap.setOnCameraChangeListener(object : TencentMap.OnCameraChangeListener {
                override fun onCameraChange(position: CameraPosition?) = Unit
                override fun onCameraChangeFinished(position: CameraPosition?) {
                    if (position != null) {
                        latestOnCameraSettled?.invoke(position.target, position.zoom)
                    }
                }
            })
            aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(defaultCenter, defaultZoom))
            aMap.addOnMapLoadedCallback {
                mv.post { loaded = true }
            }
            view = mv
        }
        view
    }
    LaunchedEffect(failed, loaded, mapView) {
        when {
            failed || mapView == null -> unavailable()
            loaded -> ready()
            else -> {
                kotlinx.coroutines.delay(15000)
                if (!loaded) unavailable()
            }
        }
    }
    if (mapView == null) return
    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            guard {
                when (event) {
                    Lifecycle.Event.ON_START -> mapView.onStart()
                    Lifecycle.Event.ON_RESUME -> mapView.onResume()
                    Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                    Lifecycle.Event.ON_STOP -> mapView.onStop()
                    else -> Unit
                }
            }
        }
        if (!failed) lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            val state = lifecycleOwner.lifecycle.currentState
            if (!failed && state.isAtLeast(Lifecycle.State.RESUMED)) guard { mapView.onPause() }
            if (!failed && state.isAtLeast(Lifecycle.State.STARTED)) guard { mapView.onStop() }
            guard { mapView.onDestroy() }
        }
    }
    if (failed) return
    if (loaded) {
        LaunchedEffect(mapView, pins, selectedPinId, drawRoutePolyline, routePolyline, routeSegments, dayBadges) {
            guard {
                val aMap = mapView.map ?: return@guard
                aMap.clear()

                if (routeSegments.isNotEmpty()) {
                    routeSegments.forEach { seg ->
                        if (seg.points.size >= 2) {
                            aMap.addPolyline(
                                PolylineOptions()
                                    .addAll(seg.points)
                                    .width(seg.width)
                                    .color(seg.color)
                            )
                        }
                    }
                } else if (drawRoutePolyline && (routePolyline.size >= 2 || pins.size >= 2)) {
                    val latLngs =
                        if (routePolyline.size >= 2) routePolyline
                        else pins.map { LatLng(it.lat, it.lng) }
                    val lineColor =
                        pins.firstOrNull()?.cardAccentColor?.takeIf {
                            pins.all { p -> p.cardAccentColor == it }
                        } ?: 0xFF1893F6.toInt()
                    aMap.addPolyline(
                        PolylineOptions()
                            .addAll(latLngs)
                            .width(12f)
                            .color(lineColor)
                    )
                }

                pins.forEach { pin ->
                    val pos = LatLng(pin.lat, pin.lng)

                    val isSelected = pin.id == selectedPinId
                    val (icon, anchorY) = when {
                        pin.imageResId != null || !pin.imageFilePath.isNullOrBlank() -> createSpotCardMarkerIcon(context, pin, isSelected) to 1.0f
                        pin.badgeNumber != null -> createNumberMarkerIcon(context, pin.badgeNumber, isSelected, pin.cardAccentColor) to 0.5f
                        else -> createPillMarkerIcon(context, pin.title, isSelected) to 0.5f
                    }
                    val marker = aMap.addMarker(
                        MarkerOptions()
                            .position(pos)
                            .icon(icon)
                            .anchor(0.5f, anchorY)
                            .zIndex(if (isSelected) 20f else 2f)
                    )
                    marker?.tag = pin.id
                }

                // Floating DAY overview km bubbles (exact 圆周旅迹 Screenshots 1 & 2!)
                dayBadges.forEach { badge ->
                    val marker = aMap.addMarker(
                        MarkerOptions()
                            .position(LatLng(badge.lat, badge.lng))
                            .icon(createDayOverviewBadgeIcon(context, badge))
                            .anchor(0.5f, 1.0f)
                            .zIndex(16f)
                    )
                    marker?.tag = "day_badge_${badge.dayNumber}"
                }
            }
        }
        LaunchedEffect(mapView, mapTopPaddingPx, mapBottomPaddingPx) {
            guard {
                val aMap = mapView.map ?: return@guard
                if (mapView.height > 0) {
                    val safeTop = mapTopPaddingPx.coerceIn(0, (mapView.height * 0.22f).toInt())
                    val safeBottom = mapBottomPaddingPx.coerceIn(0, (mapView.height * 0.62f).toInt())
                    aMap.setPadding(0, safeTop, 0, safeBottom)
                }
            }
        }
        val pinGeoSignature =
            remember(pins) {
                pins.map { "${it.id}@${"%.4f".format(it.lat)},${"%.4f".format(it.lng)}" }
            }
        LaunchedEffect(mapView, pinGeoSignature, autoFitBounds, drawRoutePolyline, mapBottomPaddingPx) {
            guard {
                val aMap = mapView.map ?: return@guard
                val safeTop = if (mapView.height > 0) mapTopPaddingPx.coerceIn(0, (mapView.height * 0.22f).toInt()) else 0
                val safeBottom = if (mapView.height > 0) mapBottomPaddingPx.coerceIn(0, (mapView.height * 0.62f).toInt()) else 0
                if (mapView.height > 0) {
                    aMap.setPadding(0, safeTop, 0, safeBottom)
                }
                val boundsBuilder = LatLngBounds.Builder()
                pins.forEach { boundsBuilder.include(LatLng(it.lat, it.lng)) }
                if (pins.isEmpty()) {
                    aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(defaultCenter, defaultZoom))
                } else if (drawRoutePolyline || autoFitBounds) {
                    val visibleH = (mapView.height - safeTop - safeBottom).coerceAtLeast(120)
                    if (pins.distinctBy { it.lat to it.lng }.size == 1) {
                        val only = pins.first()
                        aMap.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(only.lat, only.lng), 13.8f))
                    } else if (mapView.width > 0 && mapView.height > 0) {
                        val pad = minOf((48 * context.resources.displayMetrics.density).toInt(), visibleH / 4, mapView.width / 4)
                        aMap.animateCamera(CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), pad))
                    } else {
                        val bounds = boundsBuilder.build()
                        val center = LatLng(
                            (bounds.southwest.latitude + bounds.northeast.latitude) / 2.0,
                            (bounds.southwest.longitude + bounds.northeast.longitude) / 2.0
                        )
                        aMap.animateCamera(CameraUpdateFactory.newLatLngZoom(center, 13f))
                    }
                }
            }
        }
        LaunchedEffect(mapView, cameraResetToken) {
            if (cameraResetToken > 0) guard {
                mapView.map?.animateCamera(CameraUpdateFactory.newLatLngZoom(defaultCenter, defaultZoom))
            }
        }
        LaunchedEffect(mapView, cameraMoveToken) {
            if (cameraMoveToken != 0 && cameraTarget != null) guard {
                mapView.map?.animateCamera(CameraUpdateFactory.newLatLngZoom(cameraTarget.first, cameraTarget.second))
            }
        }
        LaunchedEffect(mapView, showMyLocationDot) {
            val aMap = mapView.map ?: return@LaunchedEffect
            if (showMyLocationDot && LocationHelper.hasLocationPermission(context)) guard {
                aMap.setOnMyLocationChangeListener { loc ->
                    if (loc != null) latestOnMyLoc?.invoke(LatLng(loc.latitude, loc.longitude))
                }
                aMap.isMyLocationEnabled = true
            } else if (aMap.isMyLocationEnabled) guard {
                aMap.isMyLocationEnabled = false
            }
        }
    }
    Box(modifier=modifier.fillMaxSize()) {
        AndroidView(factory={mapView},modifier=Modifier.fillMaxSize())

        if (!BuildConfig.HAS_MAP_KEY) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp),
                shape = RoundedCornerShape(16.dp),
                color = SurfaceWhite.copy(alpha = 0.96f),
                shadowElevation = 6.dp,
                border = BorderStroke(0.8.dp, HairlineBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = CoralPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "请先在 local.properties 配置 tencent.map.key",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkPrimary
                    )
                }
            }
        }
    }
}

/**
 * 精致多彩街区打卡卡片标点（清爽无红心，每类小店/景点拥有专属柔和配色）：
 * - 柔和莫兰迪彩色卡片底 + 同色系描边与环境投影
 * - 圆角实拍小图 + 左上角彩色分类微标签
 * - 干净的地点标题 + 彩色圆点与作者名（绝无杂乱点赞红心）
 */
private fun createSpotCardMarkerIcon(
    context: Context,
    pin: MapPinItem,
    selected: Boolean
): BitmapDescriptor {
    val d = context.resources.displayMetrics.density
    val cardW = 84f * d
    val pad = 4f * d
    val imgH = 46f * d
    val footerH = 29f * d
    val cardH = pad + imgH + footerH
    val pointerH = 6f * d
    val margin = 5f * d
    val totalW = (cardW + margin * 2).toInt()
    val totalH = (cardH + pointerH + margin * 2).toInt()
    val corner = 12f * d

    val bmp = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val cardRect = RectF(margin, margin, margin + cardW, margin + cardH)

    // 1. 柔和投影 + 专属柔和底色
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = pin.cardBgColor
        setShadowLayer(4.5f * d, 0f, 2f * d, AndroidColor.argb(68, 28, 32, 48))
    }
    canvas.drawRoundRect(cardRect, corner, corner, bgPaint)

    // 2. 底部指向小三角（与卡片同色，选中态高亮主题色）
    val pointerPath = Path().apply {
        val cx = totalW / 2f
        val topY = cardRect.bottom - 1.5f * d
        moveTo(cx - 6f * d, topY)
        lineTo(cx, topY + pointerH)
        lineTo(cx + 6f * d, topY)
        close()
    }
    val pointerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (selected) pin.cardAccentColor else pin.cardBgColor
    }
    canvas.drawPath(pointerPath, pointerPaint)
    val tipY = cardRect.bottom + pointerH
    canvas.drawCircle(cardRect.centerX(), tipY, 5f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE })
    canvas.drawCircle(cardRect.centerX(), tipY, 3.5f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pin.cardAccentColor })

    // 3. 顶部圆角实拍封面图
    val photoRect = RectF(
        cardRect.left + pad,
        cardRect.top + pad,
        cardRect.right - pad,
        cardRect.top + pad + imgH
    )
    val clipPath = Path().apply {
        addRoundRect(photoRect, 10f * d, 10f * d, Path.Direction.CW)
    }
    canvas.save()
    canvas.clipPath(clipPath)
    val rawBmp = run {
        val fp = pin.imageFilePath
        if (!fp.isNullOrBlank() && File(fp).exists()) {
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            BitmapFactory.decodeFile(fp, opts)
        } else {
            pin.imageResId?.let { resId ->
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeResource(context.resources, resId, opts)
            }
        }
    }
    if (rawBmp != null) {
        val srcRatio = rawBmp.width.toFloat() / rawBmp.height.toFloat()
        val dstRatio = photoRect.width() / photoRect.height()
        val srcRect = if (srcRatio > dstRatio) {
            val cropW = (rawBmp.height * dstRatio).toInt()
            val left = (rawBmp.width - cropW) / 2
            Rect(left, 0, left + cropW, rawBmp.height)
        } else {
            val cropH = (rawBmp.width / dstRatio).toInt()
            val top = (rawBmp.height - cropH) / 2
            Rect(0, top, rawBmp.width, top + cropH)
        }
        canvas.drawBitmap(rawBmp, srcRect, photoRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        rawBmp.recycle()
    } else {
        canvas.drawRect(photoRect, Paint().apply { color = pin.cardAccentColor })
    }

    // 照片左上角彩色分类胶囊（高辨识度，清爽好看）
    if (pin.categoryLabel.isNotBlank()) {
        val tagPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 7.5f * d
            typeface = Typeface.DEFAULT_BOLD
        }
        val tw = tagPaint.measureText(pin.categoryLabel)
        val badgeRect = RectF(
            photoRect.left + 4f * d,
            photoRect.top + 4f * d,
            photoRect.left + 4f * d + tw + 8f * d,
            photoRect.top + 15.5f * d
        )
        canvas.drawRoundRect(badgeRect, 7f * d, 7f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(
                225,
                AndroidColor.red(pin.cardAccentColor),
                AndroidColor.green(pin.cardAccentColor),
                AndroidColor.blue(pin.cardAccentColor)
            )
        })
        val ty = badgeRect.centerY() - (tagPaint.descent() + tagPaint.ascent()) / 2f
        canvas.drawText(pin.categoryLabel, badgeRect.left + 4f * d, ty, tagPaint)
    }
    canvas.restore()

    // 4. 底部地点标题 + 彩色小圆点与作者名（已彻底去掉红心/喜欢图标）
    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1F2333.toInt()
        textSize = 10f * d
        typeface = Typeface.DEFAULT_BOLD
    }
    val ellipsizedTitle = TextUtils.ellipsize(pin.title, titlePaint, cardW - 12f * d, TextUtils.TruncateAt.END).toString()
    canvas.drawText(ellipsizedTitle, cardRect.left + 6f * d, photoRect.bottom + 13f * d, titlePaint)

    val dotCx = cardRect.left + 8.5f * d
    val dotCy = photoRect.bottom + 22.5f * d
    canvas.drawCircle(dotCx, dotCy, 2.5f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = pin.cardAccentColor
    })

    val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF5D6478.toInt()
        textSize = 7.8f * d
    }
    val metaText = if (pin.authorName.isNotBlank()) pin.authorName else pin.subtitle
    val ellipsizedMeta = TextUtils.ellipsize(metaText, metaPaint, cardW - 18f * d, TextUtils.TruncateAt.END).toString()
    canvas.drawText(ellipsizedMeta, cardRect.left + 13.5f * d, photoRect.bottom + 25f * d, metaPaint)

    // 5. 同色系精致细边框
    val borderAlpha = if (selected) 255 else 115
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(
            borderAlpha,
            AndroidColor.red(pin.cardAccentColor),
            AndroidColor.green(pin.cardAccentColor),
            AndroidColor.blue(pin.cardAccentColor)
        )
        style = Paint.Style.STROKE
        strokeWidth = if (selected) 2.2f * d else 1.1f * d
    }
    canvas.drawRoundRect(cardRect, corner, corner, borderPaint)

    return BitmapDescriptorFactory.fromBitmap(bmp)
}

private fun createNumberMarkerIcon(
    context: Context,
    number: Int,
    selected: Boolean,
    accentColor: Int = 0xFF1893F6.toInt(),
): BitmapDescriptor {
    val d = context.resources.displayMetrics.density
    val size = (if (selected) 36 else 30) * d
    val bmp = Bitmap.createBitmap(size.toInt(), size.toInt(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val cx = size / 2f
    val cy = size / 2f
    val radius = size / 2f - 2.5f * d

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (selected) accentColor else 0xFFFFFFFF.toInt()
        style = Paint.Style.FILL
    }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (selected) 0xFFFFFFFF.toInt() else accentColor
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * d
    }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (selected) 0xFFFFFFFF.toInt() else accentColor
        textSize = 13f * d
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }

    canvas.drawCircle(cx, cy, radius, fillPaint)
    canvas.drawCircle(cx, cy, radius, strokePaint)
    val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText("$number", cx, textY, textPaint)
    return BitmapDescriptorFactory.fromBitmap(bmp)
}

private fun createDayOverviewBadgeIcon(context: Context, badge: MapDayBadge): BitmapDescriptor {
    val d = context.resources.displayMetrics.density
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textSize = 11.5f * d
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xF2FFFFFF.toInt()
        textSize = 9.5f * d
        typeface = Typeface.DEFAULT
        textAlign = Paint.Align.CENTER
    }
    val textW = maxOf(titlePaint.measureText(badge.title), subPaint.measureText(badge.subtitle))
    val w = (textW + 22f * d).toInt().coerceAtLeast((64f * d).toInt())
    val h = (38f * d).toInt()
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val rect = RectF(2f * d, 2f * d, w - 2f * d, h - 2f * d)
    val corner = 12f * d

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = badge.color
        style = Paint.Style.FILL
    }
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.8f * d
    }
    canvas.drawRoundRect(rect, corner, corner, fillPaint)
    canvas.drawRoundRect(rect, corner, corner, borderPaint)
    canvas.drawText(badge.title, w / 2f, 15.5f * d, titlePaint)
    canvas.drawText(badge.subtitle, w / 2f, 28.5f * d, subPaint)
    return BitmapDescriptorFactory.fromBitmap(bmp)
}

private fun createPillMarkerIcon(context: Context, label: String, selected: Boolean): BitmapDescriptor {
    val d = context.resources.displayMetrics.density
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (selected) 0xFFFFFFFF.toInt() else 0xFF222536.toInt()
        textSize = 12f * d
        typeface = Typeface.DEFAULT_BOLD
    }
    val textWidth = textPaint.measureText(label)
    val padH = 12f * d
    val dotSize = 7f * d
    val w = (padH * 2 + dotSize + 5f * d + textWidth + 4f * d).toInt().coerceAtLeast((56 * d).toInt())
    val h = (30f * d).toInt()
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    val rect = RectF(2f * d, 2f * d, w - 2f * d, h - 2f * d)
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (selected) 0xFF222536.toInt() else 0xFFFFFFFF.toInt()
    }
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (selected) 0xFF1893F6.toInt() else 0xFFD4E9F7.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * d
    }
    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (selected) 0xFF1893F6.toInt() else 0xFF38BDF8.toInt()
    }

    canvas.drawRoundRect(rect, h / 2f, h / 2f, bgPaint)
    canvas.drawRoundRect(rect, h / 2f, h / 2f, borderPaint)
    canvas.drawCircle(padH + dotSize / 2f, h / 2f, dotSize / 2f, dotPaint)

    val textY = h / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
    canvas.drawText(label, padH + dotSize + 5f * d, textY, textPaint)
    return BitmapDescriptorFactory.fromBitmap(bmp)
}

/**
 * 旗舰级空间探索地图组件（四层空间引擎驱动）：
 * - 实时监听腾讯地图相机缩放与平移（onCameraChangeFinish）
 * - 使用真实 aMap.projection.toScreenLocation 执行屏幕空间 AABB 碰撞避让
 * - 自动渲染 4 种精致层级标点：
 *   1. CityBubble（zoom < 8.5）：全国城市热力气泡，点击丝滑飞入该城
 *   2. DistrictCluster（8.5 ~ 13.5）：同城商圈层叠卡片，点击飞入街区
 *   3. SpotCard（zoom >= 13.5）：无重叠彩色卡片；同地多帖自动绘制 3D 层叠卡片 +「N篇」角标
 *   4. MiniDot（zoom >= 13.5 拥挤点位）：彩色发光微圆点，不遮挡不杂乱，点击直开或双指放大自动展开！
 */
@Composable
fun SpatialExploreMapView(
    spots: List<SpotBucket>,
    followedAuthors: Set<String>,
    selectedSpotId: String?,
    onSpotSelected: (SpotBucket) -> Unit,
    onViewportChanged: (SpatialLayoutResult, Float) -> Unit,
    modifier: Modifier = Modifier,
    onMapClick: () -> Unit = {},
    cameraTarget: Pair<LatLng, Float>? = null,
    cameraMoveToken: Int = 0,
    showMyLocationDot: Boolean = false,
    onMyLocationChanged: ((LatLng) -> Unit)? = null,
    defaultCenter: LatLng = LatLng(34.2155, 108.9648),
    defaultZoom: Float = 14.5f
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnSpotSelected by rememberUpdatedState(onSpotSelected)
    val latestOnViewportChanged by rememberUpdatedState(onViewportChanged)
    val latestOnMapClick by rememberUpdatedState(onMapClick)
    val latestOnMyLoc by rememberUpdatedState(onMyLocationChanged)
    val latestSpots by rememberUpdatedState(spots)
    val latestFollowed by rememberUpdatedState(followedAuthors)
    val latestSelectedId by rememberUpdatedState(selectedSpotId)

    val mapView = remember {
        ensureTencentMapInitialized(context)
        TextureMapView(context)
    }
    var aMapRef by remember { mutableStateOf<TencentMap?>(null) }
    var cameraRevision by remember { mutableStateOf(0) }
    var currentZoom by remember { mutableStateOf(defaultZoom) }

    // 标点绑定对象，用于点击分发
    val markerActions = remember { mutableMapOf<String, () -> Unit>() }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            val state = lifecycleOwner.lifecycle.currentState
            if (state.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (state.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(aMapRef, cameraMoveToken) {
        if (cameraMoveToken != 0 && cameraTarget != null) {
            aMapRef?.animateCamera(CameraUpdateFactory.newLatLngZoom(cameraTarget.first, cameraTarget.second))
        }
    }

    LaunchedEffect(aMapRef, showMyLocationDot) {
        val aMap = aMapRef ?: return@LaunchedEffect
        if (showMyLocationDot) {
            aMap.isMyLocationEnabled = true
            aMap.setOnMyLocationChangeListener { loc ->
                if (loc != null && (loc.latitude != 0.0 || loc.longitude != 0.0)) {
                    latestOnMyLoc?.invoke(LatLng(loc.latitude, loc.longitude))
                }
            }
        } else {
            aMap.isMyLocationEnabled = false
        }
    }

    // 相机停止或数据/筛选变化时，执行四层空间引擎布局并刷新腾讯标点
    LaunchedEffect(aMapRef, spots, followedAuthors, selectedSpotId, cameraRevision) {
        val aMap = aMapRef ?: return@LaunchedEffect
        val zoom = aMap.cameraPosition?.zoom ?: currentZoom
        val density = context.resources.displayMetrics.density
        val visibleBounds = runCatching {
            aMap.projection?.visibleRegion?.latLngBounds?.let { b ->
                GeoBounds(
                    minLat = b.southwest.latitude,
                    maxLat = b.northeast.latitude,
                    minLng = b.southwest.longitude,
                    maxLng = b.northeast.longitude
                )
            }
        }.getOrNull()

        val layout = SpatialMapEngine.computeLayout(
            spots = spots,
            zoom = zoom,
            bounds = visibleBounds,
            density = density,
            screenWidthPx = mapView.width,
            screenHeightPx = mapView.height,
            followedAuthors = followedAuthors,
            selectedSpotId = selectedSpotId,
            projectToScreen = { lat, lng ->
                runCatching {
                    aMap.projection?.toScreenLocation(LatLng(lat, lng))?.let { p ->
                        ScreenPoint(p.x.toFloat(), p.y.toFloat())
                    }
                }.getOrNull()
            }
        )

        aMap.clear()
        markerActions.clear()

        layout.markers.forEach { item ->
            when (item) {
                is SpatialMarker.CityBubble -> {
                    val icon = createCityBubbleMarkerIcon(context, item)
                    val marker = aMap.addMarker(
                        MarkerOptions()
                            .position(LatLng(item.lat, item.lng))
                            .icon(icon)
                            .anchor(0.5f, 1.0f)
                            .zIndex(12f)
                    )
                    marker?.tag = item.id
                    markerActions[item.id] = {
                        aMap.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(item.lat, item.lng), item.targetZoom))
                    }
                }
                is SpatialMarker.DistrictCluster -> {
                    val icon = createDistrictClusterMarkerIcon(context, item)
                    val marker = aMap.addMarker(
                        MarkerOptions()
                            .position(LatLng(item.lat, item.lng))
                            .icon(icon)
                            .anchor(0.5f, 1.0f)
                            .zIndex(14f)
                    )
                    marker?.tag = item.id
                    markerActions[item.id] = {
                        aMap.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(item.lat, item.lng), item.targetZoom))
                    }
                }
                is SpatialMarker.MiniDot -> {
                    val icon = createMiniDotMarkerIcon(context, item.spot)
                    val marker = aMap.addMarker(
                        MarkerOptions()
                            .position(LatLng(item.lat, item.lng))
                            .icon(icon)
                            .anchor(0.5f, 0.5f)
                            .zIndex(5f)
                    )
                    marker?.tag = item.id
                    markerActions[item.id] = {
                        latestOnSpotSelected(item.spot)
                    }
                }
                is SpatialMarker.SpotCard -> {
                    val isSelected = item.spot.id == selectedSpotId
                    val icon = createStackedSpotCardMarkerIcon(
                        context = context,
                        spot = item.spot,
                        selected = isSelected,
                        hasFriendPost = item.hasFriendPost
                    )
                    val marker = aMap.addMarker(
                        MarkerOptions()
                            .position(LatLng(item.lat, item.lng))
                            .icon(icon)
                            .anchor(0.5f, 1.0f)
                            .zIndex(if (isSelected) 28f else if (item.isStacked) 16f else 10f)
                    )
                    marker?.tag = item.id
                    markerActions[item.id] = {
                        latestOnSpotSelected(item.spot)
                    }
                }
            }
        }

        latestOnViewportChanged(layout, zoom)
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = {
                mapView.also { mv ->
                    val aMap = mv.map ?: return@also
                    aMap.mapType = TencentMap.MAP_TYPE_NORMAL
                    aMap.uiSettings.apply {
                        isZoomControlsEnabled = false
                        isCompassEnabled = false
                        isScaleViewEnabled = true
                        isMyLocationButtonEnabled = false
                        isScrollGesturesEnabled = true
                        isZoomGesturesEnabled = true
                        isRotateGesturesEnabled = true
                        isTiltGesturesEnabled = true
                    }
                    aMap.setOnMarkerClickListener { marker ->
                        val id = marker.tag as? String
                        if (id != null) markerActions[id]?.invoke()
                        true
                    }
                    aMap.setOnMapClickListener {
                        latestOnMapClick()
                    }
                    aMap.setOnCameraChangeListener(object : TencentMap.OnCameraChangeListener {
                        override fun onCameraChange(position: CameraPosition?) = Unit
                        override fun onCameraChangeFinished(position: CameraPosition?) {
                            if (position != null) {
                                currentZoom = position.zoom
                            }
                            cameraRevision++
                        }
                    })
                    aMap.setOnMapLoadedCallback {
                        cameraRevision++
                    }
                    aMap.moveCamera(CameraUpdateFactory.newLatLngZoom(defaultCenter, defaultZoom))
                    aMapRef = aMap
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

private fun decodeSpotBitmap(context: Context, keyOrPath: String): Bitmap? {
    val clean = keyOrPath.removePrefix("res:")
    val isFile = clean.startsWith("/") || clean.startsWith("file:")
    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
    return if (isFile) {
        val f = File(clean.removePrefix("file:"))
        if (f.exists()) BitmapFactory.decodeFile(f.absolutePath, opts) else null
    } else {
        BitmapFactory.decodeResource(context.resources, coverDrawableForName(clean), opts)
    }
}

private fun drawCenterCroppedBitmap(canvas: Canvas, bmp: Bitmap, dst: RectF) {
    val srcRatio = bmp.width.toFloat() / bmp.height.toFloat()
    val dstRatio = dst.width() / dst.height()
    val src = if (srcRatio > dstRatio) {
        val cropW = (bmp.height * dstRatio).toInt()
        val left = (bmp.width - cropW) / 2
        Rect(left, 0, left + cropW, bmp.height)
    } else {
        val cropH = (bmp.width / dstRatio).toInt()
        val top = (bmp.height - cropH) / 2
        Rect(0, top, bmp.width, top + cropH)
    }
    canvas.drawBitmap(bmp, src, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
}

/**
 * Tier 1 标点：全国城市热力气泡（圆形城市微图 + 城市名 + 珊瑚帖数胶囊）
 */
private fun createCityBubbleMarkerIcon(context: Context, item: SpatialMarker.CityBubble): BitmapDescriptor {
    val d = context.resources.displayMetrics.density
    val cityPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1F2333.toInt()
        textSize = 12.5f * d
        typeface = Typeface.DEFAULT_BOLD
    }
    val countText = "${item.postCount}篇"
    val countPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = 9.5f * d
        typeface = Typeface.DEFAULT_BOLD
    }
    val cityW = cityPaint.measureText(item.cityName)
    val countW = countPaint.measureText(countText) + 12f * d
    val thumbSize = 26f * d
    val pillH = 34f * d
    val pillW = 6f * d + thumbSize + 7f * d + cityW + 7f * d + countW + 7f * d
    val pointerH = 7f * d
    val margin = 5f * d
    val totalW = (pillW + margin * 2).toInt()
    val totalH = (pillH + pointerH + margin * 2).toInt()

    val bmp = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val pillRect = RectF(margin, margin, margin + pillW, margin + pillH)

    canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        setShadowLayer(4.5f * d, 0f, 2f * d, AndroidColor.argb(72, 24, 30, 46))
    })

    // 底部指向三角
    val pointer = Path().apply {
        val cx = totalW / 2f
        moveTo(cx - 5.5f * d, pillRect.bottom - 1.5f * d)
        lineTo(cx, pillRect.bottom + pointerH)
        lineTo(cx + 5.5f * d, pillRect.bottom - 1.5f * d)
        close()
    }
    canvas.drawPath(pointer, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE })

    // 圆形城市缩略图
    val thumbRect = RectF(
        pillRect.left + 4f * d,
        pillRect.centerY() - thumbSize / 2f,
        pillRect.left + 4f * d + thumbSize,
        pillRect.centerY() + thumbSize / 2f
    )
    canvas.save()
    canvas.clipPath(Path().apply { addOval(thumbRect, Path.Direction.CW) })
    val raw = decodeSpotBitmap(context, item.coverKey)
    if (raw != null) {
        drawCenterCroppedBitmap(canvas, raw, thumbRect)
        raw.recycle()
    } else {
        canvas.drawRect(thumbRect, Paint().apply { color = item.accentColor })
    }
    canvas.restore()

    // 城市名
    val textY = pillRect.centerY() - (cityPaint.descent() + cityPaint.ascent()) / 2f
    canvas.drawText(item.cityName, thumbRect.right + 7f * d, textY, cityPaint)

    // 帖子数主题色胶囊
    val badgeLeft = thumbRect.right + 7f * d + cityW + 6f * d
    val badgeRect = RectF(badgeLeft, pillRect.centerY() - 9.5f * d, badgeLeft + countW, pillRect.centerY() + 9.5f * d)
    canvas.drawRoundRect(badgeRect, 10f * d, 10f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = item.accentColor
    })
    val cy = badgeRect.centerY() - (countPaint.descent() + countPaint.ascent()) / 2f
    canvas.drawText(countText, badgeRect.left + 6f * d, cy, countPaint)

    // 精致细描边
    canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(120, AndroidColor.red(item.accentColor), AndroidColor.green(item.accentColor), AndroidColor.blue(item.accentColor))
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * d
    })
    return BitmapDescriptorFactory.fromBitmap(bmp)
}

/**
 * Tier 2 标点：同城商圈 3D 双层聚合卡片（如「大唐不夜城 · 21篇打卡」）
 */
private fun createDistrictClusterMarkerIcon(context: Context, item: SpatialMarker.DistrictCluster): BitmapDescriptor {
    val d = context.resources.displayMetrics.density
    val cardW = 104f * d
    val cardH = 82f * d
    val stackOffset = 4.5f * d
    val pointerH = 7f * d
    val margin = 5f * d
    val totalW = (cardW + stackOffset + margin * 2).toInt()
    val totalH = (cardH + stackOffset + pointerH + margin * 2).toInt()
    val corner = 14f * d

    val bmp = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    // 底层错位叠片（强化“商圈合集”视觉层次）
    val backRect = RectF(margin + stackOffset, margin, margin + stackOffset + cardW, margin + cardH)
    canvas.drawRoundRect(backRect, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = item.cardBgColor
        setShadowLayer(4f * d, 0f, 2f * d, AndroidColor.argb(55, 24, 30, 48))
    })
    canvas.drawRoundRect(backRect, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(90, AndroidColor.red(item.accentColor), AndroidColor.green(item.accentColor), AndroidColor.blue(item.accentColor))
        style = Paint.Style.STROKE
        strokeWidth = 1f * d
    })

    // 顶层主卡片
    val cardRect = RectF(margin, margin + stackOffset, margin + cardW, margin + stackOffset + cardH)
    canvas.drawRoundRect(cardRect, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        setShadowLayer(4.5f * d, 0f, 2f * d, AndroidColor.argb(65, 24, 30, 48))
    })

    val pointer = Path().apply {
        val cx = cardRect.centerX()
        moveTo(cx - 6f * d, cardRect.bottom - 1.5f * d)
        lineTo(cx, cardRect.bottom + pointerH)
        lineTo(cx + 6f * d, cardRect.bottom - 1.5f * d)
        close()
    }
    canvas.drawPath(pointer, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE })

    // 顶部实景图
    val pad = 4f * d
    val imgRect = RectF(cardRect.left + pad, cardRect.top + pad, cardRect.right - pad, cardRect.top + 48f * d)
    canvas.save()
    canvas.clipPath(Path().apply { addRoundRect(imgRect, 10f * d, 10f * d, Path.Direction.CW) })
    val raw = decodeSpotBitmap(context, item.coverKey)
    if (raw != null) {
        drawCenterCroppedBitmap(canvas, raw, imgRect)
        raw.recycle()
    } else {
        canvas.drawRect(imgRect, Paint().apply { color = item.accentColor })
    }
    // 右上角高亮数量角标
    val badgeText = "${item.postCount}篇"
    val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = 8.5f * d
        typeface = Typeface.DEFAULT_BOLD
    }
    val bw = badgePaint.measureText(badgeText) + 10f * d
    val bRect = RectF(imgRect.right - bw - 4f * d, imgRect.top + 4f * d, imgRect.right - 4f * d, imgRect.top + 17f * d)
    canvas.drawRoundRect(bRect, 8f * d, 8f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = item.accentColor })
    val by = bRect.centerY() - (badgePaint.descent() + badgePaint.ascent()) / 2f
    canvas.drawText(badgeText, bRect.left + 5f * d, by, badgePaint)
    canvas.restore()

    // 底部商圈名称 + 地点数
    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1F2333.toInt()
        textSize = 10.5f * d
        typeface = Typeface.DEFAULT_BOLD
    }
    val titleEllip = TextUtils.ellipsize(item.districtName, titlePaint, cardW - 12f * d, TextUtils.TruncateAt.END).toString()
    canvas.drawText(titleEllip, cardRect.left + 6f * d, imgRect.bottom + 14f * d, titlePaint)

    val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = item.accentColor
        textSize = 8f * d
        typeface = Typeface.DEFAULT_BOLD
    }
    canvas.drawText("${item.spotCount} 处宝藏打卡点", cardRect.left + 6f * d, imgRect.bottom + 25.5f * d, subPaint)

    canvas.drawRoundRect(cardRect, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(140, AndroidColor.red(item.accentColor), AndroidColor.green(item.accentColor), AndroidColor.blue(item.accentColor))
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * d
    })
    return BitmapDescriptorFactory.fromBitmap(bmp)
}

/**
 * Tier 3 主标点：街区多彩卡片（同地多帖自动呈现 3D 层叠卡片 + 右上角「N篇」角标，清爽无红心）
 */
private fun createStackedSpotCardMarkerIcon(
    context: Context,
    spot: SpotBucket,
    selected: Boolean,
    hasFriendPost: Boolean
): BitmapDescriptor {
    val d = context.resources.displayMetrics.density
    val isStacked = spot.postCount > 1
    val stackDx = if (isStacked) 4.5f * d else 0f
    val stackDy = if (isStacked) 4.5f * d else 0f
    val cardW = 92f * d
    val pad = 4f * d
    val imgH = 52f * d
    val footerH = 30f * d
    val cardH = pad + imgH + footerH
    val pointerH = 7f * d
    val margin = 5f * d
    val totalW = (cardW + stackDx + margin * 2).toInt()
    val totalH = (cardH + stackDy + pointerH + margin * 2).toInt()
    val corner = 13f * d
    val bgColor = spot.cardBgHex.toInt()
    val accentColor = spot.cardAccentHex.toInt()

    val bmp = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    // 0. 同地多帖时，在背后绘制 3D 层叠卡片边缘，一眼辨识“这里有多位旅友的打卡帖”
    if (isStacked) {
        val backRect = RectF(margin + stackDx, margin, margin + stackDx + cardW, margin + cardH)
        canvas.drawRoundRect(backRect, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            setShadowLayer(3.5f * d, 0f, 1.5f * d, AndroidColor.argb(55, 28, 32, 48))
        })
        canvas.drawRoundRect(backRect, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(120, AndroidColor.red(accentColor), AndroidColor.green(accentColor), AndroidColor.blue(accentColor))
            style = Paint.Style.STROKE
            strokeWidth = 1f * d
        })
    }

    val cardRect = RectF(margin, margin + stackDy, margin + cardW, margin + stackDy + cardH)

    // 1. 柔和投影 + 专属莫兰迪彩色底
    canvas.drawRoundRect(cardRect, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = bgColor
        setShadowLayer(4.5f * d, 0f, 2f * d, AndroidColor.argb(72, 28, 32, 48))
    })

    // 2. 底部小三角
    val pointerPath = Path().apply {
        val cx = cardRect.centerX()
        val topY = cardRect.bottom - 1.5f * d
        moveTo(cx - 6f * d, topY)
        lineTo(cx, topY + pointerH)
        lineTo(cx + 6f * d, topY)
        close()
    }
    canvas.drawPath(pointerPath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (selected) accentColor else bgColor
    })

    // 3. 顶部实拍圆角图
    val photoRect = RectF(cardRect.left + pad, cardRect.top + pad, cardRect.right - pad, cardRect.top + pad + imgH)
    canvas.save()
    canvas.clipPath(Path().apply { addRoundRect(photoRect, 10f * d, 10f * d, Path.Direction.CW) })
    val firstImg = spot.topPost?.imageSources?.firstOrNull() ?: spot.coverKey
    val rawBmp = decodeSpotBitmap(context, firstImg)
    if (rawBmp != null) {
        drawCenterCroppedBitmap(canvas, rawBmp, photoRect)
        rawBmp.recycle()
    } else {
        canvas.drawRect(photoRect, Paint().apply { color = accentColor })
    }

    // 左上角分类胶囊
    val catPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        textSize = 7.2f * d
        typeface = Typeface.DEFAULT_BOLD
    }
    val cw = catPaint.measureText(spot.category)
    val catRect = RectF(photoRect.left + 4f * d, photoRect.top + 4f * d, photoRect.left + 4f * d + cw + 7f * d, photoRect.top + 14.5f * d)
    canvas.drawRoundRect(catRect, 7f * d, 7f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(220, AndroidColor.red(accentColor), AndroidColor.green(accentColor), AndroidColor.blue(accentColor))
    })
    canvas.drawText(spot.category, catRect.left + 3.5f * d, catRect.centerY() - (catPaint.descent() + catPaint.ascent()) / 2f, catPaint)

    // 右上角同地多帖「N篇」精致角标（仅 postCount > 1 显示）
    if (isStacked) {
        val cntText = "${spot.postCount}篇"
        val cntPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 7.5f * d
            typeface = Typeface.DEFAULT_BOLD
        }
        val tw = cntPaint.measureText(cntText) + 8f * d
        val cntRect = RectF(photoRect.right - tw - 4f * d, photoRect.top + 4f * d, photoRect.right - 4f * d, photoRect.top + 15f * d)
        canvas.drawRoundRect(cntRect, 7.5f * d, 7.5f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(215, 26, 30, 46)
        })
        canvas.drawText(cntText, cntRect.left + 4f * d, cntRect.centerY() - (cntPaint.descent() + cntPaint.ascent()) / 2f, cntPaint)
    }
    canvas.restore()

    // 4. 地点名称 + 作者/搭子信息（严格无红心）
    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1F2333.toInt()
        textSize = 9.8f * d
        typeface = Typeface.DEFAULT_BOLD
    }
    val ellipTitle = TextUtils.ellipsize(spot.shortName, titlePaint, cardW - 12f * d, TextUtils.TruncateAt.END).toString()
    canvas.drawText(ellipTitle, cardRect.left + 6f * d, photoRect.bottom + 13f * d, titlePaint)

    canvas.drawCircle(cardRect.left + 8.5f * d, photoRect.bottom + 22.5f * d, 2.5f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (hasFriendPost) 0xFF0EA5E9.toInt() else accentColor
    })
    val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF5D6478.toInt()
        textSize = 7.6f * d
    }
    val topAuthor = spot.topPost?.authorName ?: "旅友"
    val metaText = if (spot.postCount > 1) "$topAuthor 等${spot.postCount}篇" else topAuthor
    val ellipMeta = TextUtils.ellipsize(metaText, metaPaint, cardW - 18f * d, TextUtils.TruncateAt.END).toString()
    canvas.drawText(ellipMeta, cardRect.left + 13.5f * d, photoRect.bottom + 25f * d, metaPaint)

    // 5. 细边框
    canvas.drawRoundRect(cardRect, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(
            if (selected) 255 else 120,
            AndroidColor.red(accentColor),
            AndroidColor.green(accentColor),
            AndroidColor.blue(accentColor)
        )
        style = Paint.Style.STROKE
        strokeWidth = if (selected) 2.2f * d else 1.1f * d
    })
    return BitmapDescriptorFactory.fromBitmap(bmp)
}

/**
 * Tier 3 碰撞降级微圆点：高密度区域自动退让为 20dp 彩色发光圆点，
 * 既完全消除卡片重叠，又保留全部可点击入口（双指放大时自动展开成完整卡片）
 */
private fun createMiniDotMarkerIcon(context: Context, spot: SpotBucket): BitmapDescriptor {
    val d = context.resources.displayMetrics.density
    val size = (24f * d).toInt()
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val cx = size / 2f
    val cy = size / 2f
    val accent = spot.cardAccentHex.toInt()

    // 白色光环 + 柔和阴影
    canvas.drawCircle(cx, cy, 8.8f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        setShadowLayer(3f * d, 0f, 1.5f * d, AndroidColor.argb(85, 22, 26, 40))
    })
    // 主题彩色实心圆点
    canvas.drawCircle(cx, cy, 6.6f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = accent
    })
    if (spot.postCount > 1) {
        val numPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
            textSize = 7.5f * d
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val ty = cy - (numPaint.descent() + numPaint.ascent()) / 2f
        canvas.drawText("${spot.postCount}", cx, ty, numPaint)
    } else {
        canvas.drawCircle(cx, cy, 2.2f * d, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.WHITE
        })
    }
    return BitmapDescriptorFactory.fromBitmap(bmp)
}
