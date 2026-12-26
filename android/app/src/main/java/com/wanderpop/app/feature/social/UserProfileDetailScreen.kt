package com.wanderpop.app.feature.social

import android.graphics.BitmapFactory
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tencent.tencentmap.mapsdk.maps.model.LatLng
import com.wanderpop.app.core.map.TencentMapComposeView
import com.wanderpop.app.core.map.MapPinItem
import com.wanderpop.app.core.map.coverDrawableForName
import com.wanderpop.app.data.model.UserPublicProfile
import com.wanderpop.app.data.repo.WanderPopRepository
import com.wanderpop.app.ui.components.SoftAvatar
import com.wanderpop.app.ui.components.SoftCard
import com.wanderpop.app.ui.components.SoftPillButton
import com.wanderpop.app.ui.components.SoftSegmentedControl
import com.wanderpop.app.ui.components.TonalBadge
import com.wanderpop.app.ui.components.memberAvatarTint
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
import kotlinx.coroutines.launch
import java.io.File

/**
 * 真实用户个人主页（点击聊天头像、通讯录、帖子作者头像均可进入）：
 * - 展示 TA 的真实资料、IP 属地、个性签名、旅行偏好标签
 * - 支持一键关注 / 取关、直接发私聊消息
 * - 两个板块：TA 发布的动态帖子 + TA 的腾讯足迹地图（高亮显示“你和 TA 共同去过的城市”）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UserProfileDetailScreen(
    userIdOrName: String,
    repo: WanderPopRepository,
    onBack: () -> Unit,
    onOpenChatRoom: (String) -> Unit
) {
    val myProfile by repo.userProfile.collectAsState()
    val myFootprints by repo.footprints.collectAsState()
    val followedAuthors by repo.followedAuthors.collectAsState()
    val allPosts by repo.plazaPins.collectAsState()
    val scope = rememberCoroutineScope()

    // 0ms 首屏瞬开：直接读取内存预热缓存，不出现“加载中”卡顿；后台静默按需刷新
    var publicProfile by remember(userIdOrName) {
        mutableStateOf(repo.getCachedUserProfile(userIdOrName))
    }
    var activeTab by remember { mutableIntStateOf(0) } // 0 = TA的动态, 1 = TA的足迹地图

    LaunchedEffect(userIdOrName) {
        repo.refreshUserPublicProfileIfStale(userIdOrName)?.let { fresh ->
            publicProfile = fresh
        }
    }

    val targetUser = publicProfile.user
    val userPosts = remember(allPosts, targetUser) {
        allPosts.filter { it.authorName == targetUser.nickname }
    }
    val userFootprints = publicProfile.footprints
    val myCityNames = remember(myFootprints) { myFootprints.map { it.cityName }.toSet() }
    val sharedCities = remember(userFootprints, myCityNames) {
        userFootprints.filter { it.cityName in myCityNames }
    }
    val isMe = targetUser.id == myProfile.userId || targetUser.nickname == myProfile.nickname
    val isFollowing = targetUser.nickname in followedAuthors

    val headerTint = memberAvatarTint(targetUser.colorIndex)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasPorcelain)
            .navigationBarsPadding()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 顶部渐变资料卡
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(headerTint.copy(alpha = 0.55f), CanvasPorcelain)
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // 返回键
                        Surface(
                            shape = CircleShape,
                            color = SurfaceWhite.copy(alpha = 0.92f),
                            shadowElevation = 2.dp
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clickable(onClick = onBack),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = InkPrimary)
                            }
                        }

                        Spacer(Modifier.height(16.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SoftAvatar(
                                name = targetUser.nickname,
                                tintColor = headerTint,
                                size = 70.dp,
                                online = true
                            )
                            Spacer(Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = targetUser.nickname,
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = InkPrimary
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = "@${targetUser.username}  ·  IP 属地：${targetUser.homeCity}",
                                    fontSize = 12.sp,
                                    color = InkSecondary
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = targetUser.bio.ifBlank { "热爱探索城市街区与小众宝藏地" },
                                    fontSize = 13.sp,
                                    color = InkPrimary.copy(alpha = 0.85f),
                                    lineHeight = 19.sp
                                )
                            }
                        }

                        if (targetUser.tasteTags.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                targetUser.tasteTags.forEach { tag ->
                                    TonalBadge(tag, SurfaceWhite, InkSecondary)
                                }
                            }
                        }

                        Spacer(Modifier.height(16.dp))

                        // 3 列数据统计
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceAround
                        ) {
                            ProfileMetric("${userPosts.size}", "分享动态")
                            ProfileMetric("${userFootprints.size}", "足迹城市")
                            ProfileMetric("${sharedCities.size}", "共同去过")
                        }

                        if (!isMe) {
                            Spacer(Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                SoftPillButton(
                                    text = if (isFollowing) "已关注" else "关注 TA",
                                    icon = if (isFollowing) Icons.Rounded.Check else Icons.Rounded.PersonAdd,
                                    containerColor = if (isFollowing) SurfaceWhite else CoralSoft,
                                    contentColor = if (isFollowing) InkSecondary else CoralPrimary,
                                    height = 42.dp,
                                    onClick = { repo.toggleFollowAuthor(targetUser.nickname) },
                                    modifier = Modifier.weight(1f)
                                )
                                SoftPillButton(
                                    text = "发消息",
                                    icon = Icons.Rounded.ChatBubbleOutline,
                                    containerColor = CoralPrimary,
                                    contentColor = SurfaceWhite,
                                    height = 42.dp,
                                    onClick = {
                                        scope.launch {
                                            val room = repo.openOrCreateDirectChat(targetUser)
                                            onOpenChatRoom(room.id)
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // 分段切换：TA 的动态 / TA 的足迹地图
            item {
                SoftSegmentedControl(
                    tabs = listOf("TA 的动态 (${userPosts.size})", "足迹地图 (${userFootprints.size}城)"),
                    selectedIndex = activeTab,
                    onSelect = { activeTab = it },
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
            }

            if (activeTab == 0) {
                if (userPosts.isEmpty()) {
                    item {
                        SoftCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp),
                            elevation = 1.dp
                        ) {
                            Text(
                                text = "${targetUser?.nickname ?: "TA"} 还没有在地图广场发布公开动态～",
                                fontSize = 13.sp,
                                color = InkSecondary
                            )
                        }
                    }
                } else {
                    items(userPosts, key = { it.id }) { post ->
                        val firstImg = post.imageSources.firstOrNull() ?: "res:${post.coverDrawableName}"
                        SoftCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp),
                            backgroundColor = Color(post.cardBgHex),
                            borderColor = Color(post.cardAccentHex).copy(alpha = 0.28f),
                            cornerRadius = 20.dp,
                            elevation = 2.dp,
                            contentPadding = PaddingValues(12.dp)
                        ) {
                            Column {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(155.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                ) {
                                    ProfilePostThumbnail(firstImg, Modifier.fillMaxSize())
                                    TonalBadge(
                                        text = post.spotCategory,
                                        backgroundColor = Color(post.cardAccentHex),
                                        textColor = SurfaceWhite,
                                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                                    )
                                    if (post.imageSources.size > 1) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = Color.Black.copy(alpha = 0.55f),
                                            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                                        ) {
                                            Text(
                                                text = "${post.imageSources.size}图",
                                                color = Color.White,
                                                fontSize = 10.5.sp,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(post.tripTitle, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = post.highlightNote,
                                    fontSize = 12.5.sp,
                                    color = InkSecondary,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }
                }
            } else {
                // TA 的腾讯足迹地图 + 共同去过城市共鸣列表
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp)
                            .padding(horizontal = 18.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .border(0.8.dp, HairlineBorder, RoundedCornerShape(22.dp))
                    ) {
                        val fpPins = remember(userFootprints) {
                            userFootprints.map {
                                MapPinItem(
                                    id = it.cityName,
                                    title = "${it.cityName} (${it.visitCount}次)",
                                    lat = it.lat,
                                    lng = it.lng
                                )
                            }
                        }
                        TencentMapComposeView(
                            pins = fpPins,
                            selectedPinId = null,
                            onPinSelected = {},
                            drawRoutePolyline = true,
                            defaultCenter = LatLng(32.0, 107.0),
                            defaultZoom = 3.8f
                        )
                    }
                }

                items(userFootprints, key = { it.cityName }) { city ->
                    val isShared = city.cityName in myCityNames
                    SoftCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                        cornerRadius = 16.dp,
                        elevation = 1.dp,
                        contentPadding = PaddingValues(13.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isShared) MintSoft else CoralSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.Place,
                                        contentDescription = null,
                                        tint = if (isShared) MintAccent else CoralPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("${city.cityName} · 到访 ${city.visitCount} 次", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
                                    Text(if (isShared) "你和 TA 都去过这座城市" else "TA 的旅行足迹", fontSize = 11.5.sp, color = InkSecondary)
                                }
                            }
                            if (isShared) {
                                TonalBadge("共同足迹", MintSoft, MintAccent)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileMetric(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 11.5.sp, color = InkSecondary)
    }
}

@Composable
private fun ProfilePostThumbnail(source: String, modifier: Modifier = Modifier) {
    val isFile = source.startsWith("/") || source.startsWith("file:")
    if (isFile) {
        val path = source.removePrefix("file:")
        val bmp = remember(path) {
            runCatching {
                val f = File(path)
                if (!f.exists()) null
                else BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap()
            }.getOrNull()
        }
        if (bmp != null) {
            Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
            return
        }
    }
    Image(
        painter = painterResource(id = coverDrawableForName(source.removePrefix("res:"))),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}
