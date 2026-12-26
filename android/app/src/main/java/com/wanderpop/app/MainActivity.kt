package com.wanderpop.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.wanderpop.app.data.repo.WanderPopRepository
import com.wanderpop.app.feature.ai.AiCompanionScreen
import com.wanderpop.app.feature.plaza.PlazaScreen
import com.wanderpop.app.feature.profile.ProfileScreen
import com.wanderpop.app.feature.social.ChatRoomScreen
import com.wanderpop.app.feature.social.SocialScreen
import com.wanderpop.app.feature.social.UserProfileDetailScreen
import com.wanderpop.app.feature.trip.TripListScreen
import com.wanderpop.app.feature.trip.TripRoomScreen
import com.wanderpop.app.ui.components.CleanBottomNavBar
import com.wanderpop.app.ui.theme.CanvasPorcelain
import com.wanderpop.app.ui.theme.WanderPopTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.WHITE,
                android.graphics.Color.WHITE
            )
        )
        val repo = (application as WanderPopApp).repository
        setContent {
            WanderPopTheme {
                WanderPopRoot(repo = repo)
            }
        }
    }
}

@Composable
private fun WanderPopRoot(repo: WanderPopRepository) {
    LaunchedEffect(Unit) {
        repo.ensureSeeded()
        repo.syncWithBackend()
    }

    val chatRooms by repo.chatRooms.collectAsState()
    val mutedIds by repo.mutedRoomIds.collectAsState()
    val unreadSocial = chatRooms.filterNot { it.id in mutedIds }.sumOf { it.unreadCount }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var activeTripRoomId by rememberSaveable { mutableStateOf<String?>(null) }
    var activeChatRoomId by rememberSaveable { mutableStateOf<String?>(null) }
    var viewingProfileUserId by rememberSaveable { mutableStateOf<String?>(null) }

    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // 连续单调底部留白：底栏始终常驻底层不被卸载，内容底部取 max(底栏总高, 软键盘高度)
    // 软键盘升降完全线性跟手，零跳变、零回弹、底栏绝对不会消失！
    val navBottomDp = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    val imeBottomDp = with(density) { WindowInsets.ime.getBottom(density).toDp() }
    val bottomBarTotalDp = 62.dp + navBottomDp
    val contentBottomDp = maxOf(bottomBarTotalDp, imeBottomDp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasPorcelain)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    }
                )
            }
    ) {
        when {
            viewingProfileUserId != null -> {
                UserProfileDetailScreen(
                    userIdOrName = viewingProfileUserId!!,
                    repo = repo,
                    onBack = { viewingProfileUserId = null },
                    onOpenChatRoom = { roomId ->
                        viewingProfileUserId = null
                        selectedTab = 2
                        activeChatRoomId = roomId
                    }
                )
            }

            activeTripRoomId != null -> {
                TripRoomScreen(
                    tripId = activeTripRoomId!!,
                    repo = repo,
                    onBack = { activeTripRoomId = null }
                )
            }

            activeChatRoomId != null -> {
                ChatRoomScreen(
                    roomId = activeChatRoomId!!,
                    repo = repo,
                    onBack = { activeChatRoomId = null },
                    onOpenUserProfile = { uid -> viewingProfileUserId = uid },
                    onOpenTripRoom = { tripId ->
                        activeChatRoomId = null
                        selectedTab = 1
                        activeTripRoomId = tripId
                    },
                    onSwitchChatRoom = { newRoomId -> activeChatRoomId = newRoomId }
                )
            }

            else -> {
                Box(modifier = Modifier.fillMaxSize().background(CanvasPorcelain)) {
                    // 底栏常驻底部（系统导航栏之上），绝不会因键盘状态切换而闪现或消失
                    CleanBottomNavBar(
                        selectedIndex = selectedTab,
                        onSelect = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            selectedTab = it
                        },
                        unreadSocialCount = unreadSocial,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                    )

                    // 主内容区底部严格跟随 max(底栏高, 键盘高)，键盘弹出平滑上推、收起平稳停在底栏上沿
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = contentBottomDp)
                    ) {
                        when (selectedTab) {
                            0 -> PlazaScreen(
                                repo = repo,
                                onForkedOpenTrip = { newTripId ->
                                    selectedTab = 1
                                    activeTripRoomId = newTripId
                                },
                                onOpenUserProfile = { uid -> viewingProfileUserId = uid }
                            )

                            1 -> TripListScreen(
                                repo = repo,
                                onOpenTrip = { id -> activeTripRoomId = id }
                            )

                            2 -> SocialScreen(
                                repo = repo,
                                onOpenChatRoom = { roomId -> activeChatRoomId = roomId },
                                onOpenUserProfile = { uid -> viewingProfileUserId = uid }
                            )

                            3 -> AiCompanionScreen(
                                repo = repo,
                                onOpenTrip = { id ->
                                    selectedTab = 1
                                    activeTripRoomId = id
                                }
                            )

                            else -> ProfileScreen(
                                repo = repo,
                                onOpenUserProfile = { uid -> viewingProfileUserId = uid }
                            )
                        }
                    }
                }
            }
        }
    }
}
