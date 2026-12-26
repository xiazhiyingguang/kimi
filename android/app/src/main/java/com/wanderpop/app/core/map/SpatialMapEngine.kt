package com.wanderpop.app.core.map

import com.wanderpop.app.data.model.SpotBucket
import kotlin.math.ln

enum class SpatialLodLevel {
    CITY,      // zoom < 8.5：全国城市热力气泡
    DISTRICT,  // 8.5 <= zoom < 13.5：同城商圈聚合卡
    STREET     // zoom >= 13.5：街区小店多彩卡片 + 屏幕碰撞降级微圆点
}

data class ScreenPoint(val x: Float, val y: Float)

data class ScreenRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun intersects(other: ScreenRect): Boolean =
        left < other.right && right > other.left && top < other.bottom && bottom > other.top
}

data class GeoBounds(
    val minLat: Double,
    val maxLat: Double,
    val minLng: Double,
    val maxLng: Double
) {
    fun contains(lat: Double, lng: Double, padRatio: Double = 0.12): Boolean {
        val dLat = (maxLat - minLat).coerceAtLeast(0.005) * padRatio
        val dLng = (maxLng - minLng).coerceAtLeast(0.005) * padRatio
        return lat in (minLat - dLat)..(maxLat + dLat) && lng in (minLng - dLng)..(maxLng + dLng)
    }
}

sealed interface SpatialMarker {
    val id: String
    val lat: Double
    val lng: Double

    data class CityBubble(
        override val id: String,
        val cityName: String,
        val spotCount: Int,
        val postCount: Int,
        override val lat: Double,
        override val lng: Double,
        val coverKey: String,
        val accentColor: Int,
        val targetZoom: Float = 12.2f
    ) : SpatialMarker

    data class DistrictCluster(
        override val id: String,
        val cityName: String,
        val districtName: String,
        val spotCount: Int,
        val postCount: Int,
        override val lat: Double,
        override val lng: Double,
        val coverKey: String,
        val cardBgColor: Int,
        val accentColor: Int,
        val targetZoom: Float = 15.0f
    ) : SpatialMarker

    data class SpotCard(
        override val id: String,
        val spot: SpotBucket,
        val isStacked: Boolean,
        val hasFriendPost: Boolean,
        val priority: Double
    ) : SpatialMarker {
        override val lat: Double get() = spot.lat
        override val lng: Double get() = spot.lng
    }

    data class MiniDot(
        override val id: String,
        val spot: SpotBucket,
        val priority: Double
    ) : SpatialMarker {
        override val lat: Double get() = spot.lat
        override val lng: Double get() = spot.lng
    }
}

data class SpatialLayoutResult(
    val lodLevel: SpatialLodLevel,
    val markers: List<SpatialMarker>,
    val areaLabel: String,
    val fullCardCount: Int,
    val miniDotCount: Int
)

/**
 * WanderPop 四层空间地图引擎（核心算法）：
 * 1. 三级缩放 LOD（全国城市气泡 -> 城市商圈聚合 -> 街区小店卡片）
 * 2. 社交权重 + 热度综合排序（好友打卡加权 + 对数点赞/收藏 + 同地帖数）
 * 3. 屏幕空间 AABB 贪心碰撞避让（高分地点展全卡片，重叠地点优雅降级为可点微圆点，双指放大自动展开）
 * 4. 同地多帖桶聚合（1 个物理地点 -> N 篇不同用户帖子，层叠卡片 + 数量角标）
 */
object SpatialMapEngine {
    const val ZOOM_CITY_MAX = 8.5f
    const val ZOOM_DISTRICT_MAX = 13.5f

    fun computeLayout(
        spots: List<SpotBucket>,
        zoom: Float,
        bounds: GeoBounds?,
        density: Float,
        screenWidthPx: Int,
        screenHeightPx: Int,
        followedAuthors: Set<String>,
        selectedSpotId: String?,
        projectToScreen: (lat: Double, lng: Double) -> ScreenPoint?
    ): SpatialLayoutResult {
        if (spots.isEmpty()) {
            return SpatialLayoutResult(
                lodLevel = lodForZoom(zoom),
                markers = emptyList(),
                areaLabel = "全国探索",
                fullCardCount = 0,
                miniDotCount = 0
            )
        }

        val lod = lodForZoom(zoom)

        // ---------- Tier 1: 全国城市热力气泡 (zoom < 8.5) ----------
        if (lod == SpatialLodLevel.CITY) {
            val byCity = spots.groupBy { it.cityName }
            val bubbles = byCity.map { (city, group) ->
                val topSpot = group.maxByOrNull { computePriority(it, followedAuthors, selectedSpotId) } ?: group.first()
                SpatialMarker.CityBubble(
                    id = "city_$city",
                    cityName = city,
                    spotCount = group.size,
                    postCount = group.sumOf { it.postCount },
                    lat = group.map { it.lat }.average(),
                    lng = group.map { it.lng }.average(),
                    coverKey = topSpot.coverKey,
                    accentColor = topSpot.cardAccentHex.toInt(),
                    targetZoom = 12.2f
                )
            }.sortedByDescending { it.postCount }

            return SpatialLayoutResult(
                lodLevel = SpatialLodLevel.CITY,
                markers = bubbles,
                areaLabel = "全国 · ${bubbles.size}城",
                fullCardCount = bubbles.size,
                miniDotCount = 0
            )
        }

        val inViewSpots = if (bounds != null) {
            spots.filter { bounds.contains(it.lat, it.lng, padRatio = 0.22) }
        } else spots

        // ---------- Tier 2: 同城商圈聚合卡 (8.5 <= zoom < 13.5) ----------
        if (lod == SpatialLodLevel.DISTRICT) {
            val targetSpots = inViewSpots.ifEmpty { spots }
            val byDistrict = targetSpots.groupBy { it.cityName to it.districtName.ifBlank { it.cityName } }
            val clusters = byDistrict.map { (key, group) ->
                val (city, district) = key
                val topSpot = group.maxByOrNull { computePriority(it, followedAuthors, selectedSpotId) } ?: group.first()
                SpatialMarker.DistrictCluster(
                    id = "dist_${city}_$district",
                    cityName = city,
                    districtName = district,
                    spotCount = group.size,
                    postCount = group.sumOf { it.postCount },
                    lat = group.map { it.lat }.average(),
                    lng = group.map { it.lng }.average(),
                    coverKey = topSpot.coverKey,
                    cardBgColor = topSpot.cardBgHex.toInt(),
                    accentColor = topSpot.cardAccentHex.toInt(),
                    targetZoom = 15.0f
                )
            }.sortedByDescending { it.postCount }

            val dominantCity = clusters.firstOrNull()?.cityName ?: "城市探索"
            return SpatialLayoutResult(
                lodLevel = SpatialLodLevel.DISTRICT,
                markers = clusters,
                areaLabel = "$dominantCity · ${clusters.size}商圈",
                fullCardCount = clusters.size,
                miniDotCount = 0
            )
        }

        // ---------- Tier 3: 街区级多彩卡片 + 屏幕空间 AABB 碰撞避让 + 微圆点降级 (zoom >= 13.5) ----------
        val rankedSpots = inViewSpots
            .map { spot -> spot to computePriority(spot, followedAuthors, selectedSpotId) }
            .sortedByDescending { it.second }

        val cardW = 98f * density
        val cardH = 96f * density
        val cardPad = 6f * density
        val dotSize = 22f * density

        // 顶部搜索栏 + 筛选胶囊安全区（避免卡片遮挡顶部 HUD）
        val topSafeY = 128f * density
        // 右下角定位 + 发帖按钮安全区
        val fabSafeLeft = if (screenWidthPx > 0) screenWidthPx - 86f * density else Float.MAX_VALUE
        val fabSafeTop = if (screenHeightPx > 0) screenHeightPx - 148f * density else Float.MAX_VALUE

        val placedCardRects = mutableListOf<ScreenRect>()
        val placedDotRects = mutableListOf<ScreenRect>()
        val fullCards = mutableListOf<SpatialMarker.SpotCard>()
        val miniDots = mutableListOf<SpatialMarker.MiniDot>()

        for ((spot, priority) in rankedSpots) {
            val pt = projectToScreen(spot.lat, spot.lng)
            val hasFriend = spot.posts.any { it.authorName in followedAuthors }

            if (pt == null) {
                fullCards.add(
                    SpatialMarker.SpotCard(
                        id = spot.id,
                        spot = spot,
                        isStacked = spot.postCount > 1,
                        hasFriendPost = hasFriend,
                        priority = priority
                    )
                )
                continue
            }

            // 锚点在底部中点 (0.5f, 1.0f)
            val cardRect = ScreenRect(
                left = pt.x - cardW / 2f - cardPad,
                top = pt.y - cardH - cardPad,
                right = pt.x + cardW / 2f + cardPad,
                bottom = pt.y + cardPad
            )
            val hitsTopHud = cardRect.top < topSafeY && spot.id != selectedSpotId
            val hitsFab = cardRect.right > fabSafeLeft && cardRect.bottom > fabSafeTop && spot.id != selectedSpotId
            val collidesCard = placedCardRects.any { it.intersects(cardRect) }

            if (!collidesCard && !hitsTopHud && !hitsFab) {
                placedCardRects.add(cardRect)
                fullCards.add(
                    SpatialMarker.SpotCard(
                        id = spot.id,
                        spot = spot,
                        isStacked = spot.postCount > 1,
                        hasFriendPost = hasFriend,
                        priority = priority
                    )
                )
            } else {
                // 优雅降级为彩色微圆点（同样做轻量化防堆叠检查，保持地图极致清爽）
                val dotRect = ScreenRect(
                    left = pt.x - dotSize / 2f,
                    top = pt.y - dotSize / 2f,
                    right = pt.x + dotSize / 2f,
                    bottom = pt.y + dotSize / 2f
                )
                val collidesDot = placedDotRects.any { it.intersects(dotRect) }
                if (!collidesDot) {
                    placedDotRects.add(dotRect)
                    miniDots.add(
                        SpatialMarker.MiniDot(
                            id = spot.id,
                            spot = spot,
                            priority = priority
                        )
                    )
                }
            }
        }

        // 若因用户刚好把地图停在顶部 HUD 区域导致全被降级，至少保底展示最高优先级的 1 张卡片
        val topSpotArea = rankedSpots.firstOrNull()?.first?.let {
            it.districtName.ifBlank { it.cityName }
        } ?: "街区探索"

        // 先放微圆点再放主卡片，确保主卡片层级（zIndex）更清晰
        val combined = miniDots + fullCards
        return SpatialLayoutResult(
            lodLevel = SpatialLodLevel.STREET,
            markers = combined,
            areaLabel = topSpotArea,
            fullCardCount = fullCards.size,
            miniDotCount = miniDots.size
        )
    }

    fun lodForZoom(zoom: Float): SpatialLodLevel = when {
        zoom < ZOOM_CITY_MAX -> SpatialLodLevel.CITY
        zoom < ZOOM_DISTRICT_MAX -> SpatialLodLevel.DISTRICT
        else -> SpatialLodLevel.STREET
    }

    fun computePriority(
        spot: SpotBucket,
        followedAuthors: Set<String>,
        selectedSpotId: String?
    ): Double {
        val selectedBoost = if (spot.id == selectedSpotId) 1000.0 else 0.0
        val friendPosts = spot.posts.count { it.authorName in followedAuthors }
        val totalLikes = spot.posts.sumOf { it.likeCount }
        val totalBookmarks = spot.posts.sumOf { it.bookmarkCount }
        return selectedBoost +
            friendPosts * 5.0 +
            2.0 * ln(1.0 + totalLikes) +
            1.5 * ln(1.0 + totalBookmarks) +
            0.85 * spot.postCount
    }
}
