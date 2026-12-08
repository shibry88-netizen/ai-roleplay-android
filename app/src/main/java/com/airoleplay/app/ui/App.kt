package com.airoleplay.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.ui.components.JingBottomBar
import com.airoleplay.app.ui.components.NavKind
import com.airoleplay.app.ui.screens.CharacterEditScreen
import com.airoleplay.app.ui.screens.CharacterScreen
import com.airoleplay.app.ui.screens.ChatScreen
import com.airoleplay.app.ui.screens.ChatsScreen
import com.airoleplay.app.ui.screens.GroupEditScreen
import com.airoleplay.app.ui.screens.GroupScreen
import com.airoleplay.app.ui.screens.HistoryScreen
import com.airoleplay.app.ui.screens.HomeScreen
import com.airoleplay.app.ui.screens.MemoryScreen
import com.airoleplay.app.ui.screens.AuthScreen
import com.airoleplay.app.ui.screens.SettingsScreen
import com.airoleplay.app.ui.screens.TemplatesScreen
import com.airoleplay.app.ui.screens.ThemeScreen
import com.airoleplay.app.ui.screens.WorldEditScreen
import com.airoleplay.app.ui.screens.WorldsScreen
import com.airoleplay.app.ui.screens.AnnounceDialog
import com.airoleplay.app.ui.screens.UpdateDialog
import com.airoleplay.app.ui.theme.Ink

sealed interface Route {
    data object Home : Route
    data object Chats : Route
    data object Worlds : Route
    data object Template : Route
    data class Settings(val tab: Int = 0) : Route
    data object Auth : Route
    data object Theme : Route
    data class Character(val id: String) : Route
    data class CharacterEdit(val id: String, val templateId: String? = null) : Route
    data class Chat(val chatId: String) : Route
    data class WorldEdit(val id: String) : Route
    data class Group(val id: String) : Route
    data class GroupEdit(val id: String?) : Route
    data class Memory(val ownerId: String, val ownerName: String) : Route
    data class History(val ownerId: String, val ownerName: String) : Route
}

@Composable
fun JingApp(vm: AppViewModel = viewModel()) {
    var stack by remember { mutableStateOf<List<Route>>(listOf(Route.Home)) }
    val current = stack.lastOrNull() ?: Route.Home

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.banner) {
        vm.banner?.let {
            snackbar.showSnackbar(it)
            vm.clearBanner()
        }
    }

    // 公告先弹（它是「必须知道的事」），关掉之后再弹更新提示。
    // 两者同时出现会互相抢注意力。
    val announce = vm.announcements
    val update = vm.update
    if (announce.isNotEmpty()) {
        AnnounceDialog(announce) { vm.dismissAnnouncements() }
    } else if (update != null) {
        UpdateDialog(vm, update)
    }

    fun push(route: Route) { stack = stack + route }
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) }
    fun root(route: Route) { stack = listOf(route) }

    BackHandler(enabled = stack.size > 1) { stack = stack.dropLast(1) }

    val isRoot = current is Route.Home || current is Route.Chats || current is Route.Worlds ||
        current is Route.Template || current is Route.Settings
    val navKind = when (current) {
        is Route.Home -> NavKind.Home
        is Route.Chats -> NavKind.Chat
        is Route.Worlds -> NavKind.World
        is Route.Template -> NavKind.Template
        is Route.Settings -> NavKind.Settings
        else -> NavKind.Home
    }

    Scaffold(
        containerColor = Ink.Bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            AnimatedVisibility(
                visible = isRoot,
                enter = fadeIn(tween(240, delayMillis = 60)) +
                    slideInVertically(tween(280, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))) { it / 4 },
                exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 5 }
            ) {
                Box(Modifier.navigationBarsPadding()) {
                    JingBottomBar(navKind, onSelect = { kind ->
                        root(
                            when (kind) {
                                NavKind.Home -> Route.Home
                                NavKind.Chat -> Route.Chats
                                NavKind.World -> Route.Worlds
                                NavKind.Template -> Route.Template
                                NavKind.Settings -> Route.Settings()
                            }
                        )
                    })
                }
            }
        }
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Transparent)
                .padding(padding)
        ) {
            AnimatedContent(
                targetState = current,
                transitionSpec = {
                    // 收尾很长、起手很快：像镜头对焦，而不是平移
                    val focusEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                    val dropEase = CubicBezierEasing(0.4f, 0f, 0.6f, 1f)
                    (
                        fadeIn(tween(300, delayMillis = 40, easing = focusEase)) +
                            scaleIn(tween(420, easing = focusEase), initialScale = 0.962f)
                        ).togetherWith(
                        fadeOut(tween(300, easing = dropEase)) +
                            scaleOut(tween(420, easing = focusEase), targetScale = 1.038f)
                    )
                },
                label = "route"
            ) { route ->
                // 模糊按过渡进度驱动：新页从虚化里浮现，旧页虚化后散掉
                val blurState = transition.animateFloat(
                    transitionSpec = { tween(420, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)) },
                    label = "route-blur"
                ) { state ->
                    when (state) {
                        EnterExitState.PreEnter -> 20f
                        EnterExitState.Visible -> 0f
                        EnterExitState.PostExit -> 24f
                    }
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .blur(blurState.value.dp)
                ) {
                    when (route) {
                    is Route.Home -> HomeScreen(
                        vm = vm,
                        onOpenCharacter = { push(Route.Character(it)) },
                        onOpenGroup = { push(Route.Group(it)) },
                        onOpenChat = { push(Route.Chat(it)) },
                        onOpenWorlds = { root(Route.Worlds) },
                        onOpenSettings = { root(Route.Settings()) },
                        onOpenCloud = {
                            // 已登录就直接看用量，没登录直接进登录页——少点两层
                            if (vm.cloud.loggedIn) root(Route.Settings(2)) else push(Route.Auth)
                        },
                        onNewCharacter = { push(Route.CharacterEdit("new")) },
                        onNewGroup = { push(Route.GroupEdit(null)) }
                    )

                    is Route.Chats -> ChatsScreen(
                        vm = vm,
                        onOpenChat = { push(Route.Chat(it)) },
                        onOpenOwner = { ownerId, isGroup ->
                            if (isGroup) push(Route.Group(ownerId)) else push(Route.Character(ownerId))
                        }
                    )

                    is Route.Worlds -> WorldsScreen(
                        vm = vm,
                        onOpenWorld = { push(Route.WorldEdit(it)) },
                        onNewWorld = { push(Route.WorldEdit("new")) }
                    )

                    is Route.Template -> TemplatesScreen(
                        vm = vm,
                        onOpenCharacter = { push(Route.Character(it)) }
                    )

                    is Route.Settings -> SettingsScreen(
                        vm = vm,
                        initialTab = route.tab,
                        onOpenAuth = { push(Route.Auth) },
                        onOpenTheme = { push(Route.Theme) }
                    )

                    is Route.Auth -> AuthScreen(
                        vm = vm,
                        onBack = { pop() },
                        onDone = { pop() }
                    )

                    is Route.Theme -> ThemeScreen(onBack = { pop() })

                    is Route.Character -> CharacterScreen(
                        vm = vm,
                        id = route.id,
                        onBack = { pop() },
                        onChat = { chatId -> push(Route.Chat(chatId)) },
                        onEdit = { push(Route.CharacterEdit(route.id)) },
                        onMemory = { push(Route.Memory(route.id, vm.store.character(route.id)?.name ?: "角色")) },
                        onHistory = { push(Route.History(route.id, vm.store.character(route.id)?.name ?: "角色")) }
                    )

                    is Route.CharacterEdit -> CharacterEditScreen(
                        vm = vm,
                        id = route.id,
                        templateId = route.templateId,
                        onBack = { pop() },
                        onSaved = { pop() }
                    )

                    is Route.Chat -> ChatScreen(
                        vm = vm,
                        chatId = route.chatId,
                        onBack = { pop() },
                        // 分叉后原地换成新会话：退回去还是原来那段对话，栈不会越按越深
                        onSwitchChat = { id -> stack = stack.dropLast(1) + Route.Chat(id) },
                        onMemory = {
                            val chat = vm.store.chat(route.chatId)
                            if (chat != null) {
                                val name = vm.store.character(chat.ownerId)?.name ?: chat.ownerName
                                push(Route.Memory(chat.ownerId, name))
                            }
                        }
                    )

                    is Route.WorldEdit -> WorldEditScreen(
                        vm = vm,
                        id = route.id,
                        onBack = { pop() }
                    )

                    is Route.Group -> GroupScreen(
                        vm = vm,
                        id = route.id,
                        onBack = { pop() },
                        onChat = { push(Route.Chat(it)) },
                        onEdit = { push(Route.GroupEdit(route.id)) },
                        onMemory = { push(Route.Memory(route.id, vm.store.group(route.id)?.name ?: "多人")) },
                        onHistory = { push(Route.History(route.id, vm.store.group(route.id)?.name ?: "多人")) }
                    )

                    is Route.GroupEdit -> GroupEditScreen(
                        vm = vm,
                        id = route.id,
                        onBack = { pop() },
                        onSaved = { pop() }
                    )

                    is Route.Memory -> MemoryScreen(
                        vm = vm,
                        ownerId = route.ownerId,
                        ownerName = route.ownerName,
                        onBack = { pop() }
                    )

                    is Route.History -> HistoryScreen(
                        vm = vm,
                        ownerId = route.ownerId,
                        ownerName = route.ownerName,
                        onBack = { pop() },
                        onOpenChat = { push(Route.Chat(it)) }
                    )
                    }
                }
            }
        }
    }
}
