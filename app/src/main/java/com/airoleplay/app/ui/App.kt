package com.airoleplay.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.ui.components.JingBottomBar
import com.airoleplay.app.ui.screens.AnnounceDialog
import com.airoleplay.app.ui.screens.AuthScreen
import com.airoleplay.app.ui.screens.CharacterEditScreen
import com.airoleplay.app.ui.screens.CharacterScreen
import com.airoleplay.app.ui.screens.ChatScreen
import com.airoleplay.app.ui.screens.ChatsScreen
import com.airoleplay.app.ui.screens.GroupEditScreen
import com.airoleplay.app.ui.screens.GroupScreen
import com.airoleplay.app.ui.screens.HistoryScreen
import com.airoleplay.app.ui.screens.HomeScreen
import com.airoleplay.app.ui.screens.MemoryScreen
import com.airoleplay.app.ui.screens.SettingsScreen
import com.airoleplay.app.ui.screens.TemplateCreateScreen
import com.airoleplay.app.ui.screens.TemplatesScreen
import com.airoleplay.app.ui.screens.ThemeScreen
import com.airoleplay.app.ui.screens.UpdateDialog
import com.airoleplay.app.ui.screens.WorldEditScreen
import com.airoleplay.app.ui.screens.WorldsScreen
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Ink
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.imePadding

sealed interface Route {
    data object Home : Route
    data object Chats : Route
    data object Worlds : Route
    data class Template(val kind: String = "") : Route
    /** 新建模板：先选 单人 / 双人 / 玩法，再写设定发布。 */
    data class TemplateCreate(val kind: String = "") : Route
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
    val nav = rememberAppNavigator(vm)
    val snackbar = remember { SnackbarHostState() }

    // 后台生成的主动消息在回到前台时补进会话
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.consumePendingProactive()
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(vm.banner) {
        vm.banner?.let {
            snackbar.showSnackbar(it)
            vm.clearBanner()
        }
    }

    // 公告优先于更新弹窗，避免两个系统级弹窗同时争抢注意力
    val announce = vm.announcements
    val update = vm.update
    if (announce.isNotEmpty()) {
        AnnounceDialog(announce) { vm.dismissAnnouncements() }
    } else if (update != null) {
        UpdateDialog(vm, update)
    }

    LaunchedEffect(nav.current) {
        if (nav.gestureSettled) {
            delay(360)
            nav.gestureSettled = false
        }
    }

    PredictiveBackLayer(
        enabled = nav.canGoBack,
        title = nav.peekTitle(),
        onBack = { nav.goBack(viaGesture = true) }
    ) {
        Scaffold(
            containerColor = Ink.Bg,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(snackbar, modifier = Modifier.navigationBarsPadding().imePadding()) { data ->
                    Row(
                        Modifier
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Ink.SurfaceHi)
                            .border(1.dp, Ink.Gold.copy(alpha = 0.42f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(Ink.Gold))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            data.visuals.message,
                            style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text)
                        )
                    }
                }
            },
            bottomBar = {
                AnimatedVisibility(
                    visible = nav.isRoot,
                    enter = fadeIn(tween(240, delayMillis = 60)) +
                        slideInVertically(tween(280, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))) { it / 4 },
                    exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 5 }
                ) {
                    Box(Modifier.navigationBarsPadding()) {
                        JingBottomBar(nav.navKind, onSelect = { nav.selectTab(it) })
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
                    targetState = nav.current,
                    transitionSpec = {
                        val focusEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                        val dropEase = CubicBezierEasing(0.4f, 0f, 0.6f, 1f)
                        if (nav.forward) {
                            (
                                fadeIn(tween(300, delayMillis = 40, easing = focusEase)) +
                                    scaleIn(tween(420, easing = focusEase), initialScale = 0.962f)
                                ).togetherWith(
                                fadeOut(tween(300, easing = dropEase)) +
                                    scaleOut(tween(420, easing = focusEase), targetScale = 1.038f)
                            )
                        } else {
                            val exit = if (nav.gestureSettled) {
                                ExitTransition.None
                            } else {
                                fadeOut(tween(220, easing = dropEase)) +
                                    slideOutHorizontally(tween(280, easing = dropEase)) { it / 6 }
                            }
                            val enter = if (nav.gestureSettled) {
                                fadeIn(tween(170, easing = dropEase))
                            } else {
                                fadeIn(tween(280, delayMillis = 60, easing = focusEase)) +
                                    scaleIn(tween(340, easing = focusEase), initialScale = 0.978f)
                            }
                            enter.togetherWith(exit)
                        }
                    },
                    label = "route"
                ) { route ->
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
                        RouteHost(route = route, vm = vm, nav = nav)
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteHost(route: Route, vm: AppViewModel, nav: AppNavigator) {
    when (route) {
        is Route.Home -> HomeScreen(
            vm = vm,
            onOpenCharacter = { nav.push(Route.Character(it)) },
            onOpenGroup = { nav.push(Route.Group(it)) },
            onOpenChat = { nav.push(Route.Chat(it)) },
            onOpenWorlds = { nav.root(Route.Worlds) },
            onOpenSettings = { nav.root(Route.Settings()) },
            onOpenCloud = {
                if (vm.cloud.loggedIn) nav.root(Route.Settings(2)) else nav.push(Route.Auth)
            },
            onNewCharacter = { nav.push(Route.CharacterEdit("new")) },
            onNewGroup = { nav.push(Route.GroupEdit(null)) },
            onOpenTemplates = { kind -> nav.root(Route.Template(kind)) }
        )

        is Route.Chats -> ChatsScreen(
            vm = vm,
            onOpenChat = { nav.push(Route.Chat(it)) },
            onOpenOwner = { ownerId, isGroup ->
                if (isGroup) nav.push(Route.Group(ownerId)) else nav.push(Route.Character(ownerId))
            }
        )

        is Route.Worlds -> WorldsScreen(
            vm = vm,
            onOpenWorld = { nav.push(Route.WorldEdit(it)) },
            onNewWorld = { nav.push(Route.WorldEdit("new")) }
        )

        is Route.Template -> TemplatesScreen(
            vm = vm,
            onOpenCharacter = { nav.push(Route.Character(it)) },
            onOpenAuth = { nav.push(Route.Auth) },
            onOpenGroup = { nav.push(Route.Group(it)) },
            initialKind = route.kind,
            onCreateTemplate = { kind -> nav.push(Route.TemplateCreate(kind)) }
        )

        is Route.TemplateCreate -> TemplateCreateScreen(
            vm = vm,
            initialKind = route.kind,
            onBack = { nav.goBack() },
            onPublished = { nav.goBack() }
        )

        is Route.Settings -> SettingsScreen(
            vm = vm,
            initialTab = route.tab,
            onOpenAuth = { nav.push(Route.Auth) },
            onOpenTheme = { nav.push(Route.Theme) },
            onCreateTemplate = { nav.push(Route.TemplateCreate()) }
        )

        is Route.Auth -> AuthScreen(
            vm = vm,
            onBack = { nav.goBack() },
            onDone = { nav.goBack() }
        )

        is Route.Theme -> ThemeScreen(onBack = { nav.goBack() })

        is Route.Character -> CharacterScreen(
            vm = vm,
            id = route.id,
            onBack = { nav.goBack() },
            onChat = { chatId -> nav.push(Route.Chat(chatId)) },
            onEdit = { nav.push(Route.CharacterEdit(route.id)) },
            onMemory = { nav.push(Route.Memory(route.id, vm.store.character(route.id)?.name ?: "角色")) },
            onHistory = { nav.push(Route.History(route.id, vm.store.character(route.id)?.name ?: "角色")) }
        )

        is Route.CharacterEdit -> CharacterEditScreen(
            vm = vm,
            id = route.id,
            templateId = route.templateId,
            onBack = { nav.goBack() },
            onSaved = { nav.goBack() }
        )

        is Route.Chat -> ChatScreen(
            vm = vm,
            chatId = route.chatId,
            onBack = { nav.goBack() },
            onSwitchChat = { nav.switchChat(it) },
            onMemory = {
                val chat = vm.store.chat(route.chatId)
                if (chat != null) {
                    val name = vm.store.character(chat.ownerId)?.name ?: chat.ownerName
                    nav.push(Route.Memory(chat.ownerId, name))
                }
            }
        )

        is Route.WorldEdit -> WorldEditScreen(
            vm = vm,
            id = route.id,
            onBack = { nav.goBack() }
        )

        is Route.Group -> GroupScreen(
            vm = vm,
            id = route.id,
            onBack = { nav.goBack() },
            onChat = { nav.push(Route.Chat(it)) },
            onEdit = { nav.push(Route.GroupEdit(route.id)) },
            onMemory = { nav.push(Route.Memory(route.id, vm.store.group(route.id)?.name ?: "多人")) },
            onHistory = { nav.push(Route.History(route.id, vm.store.group(route.id)?.name ?: "多人")) }
        )

        is Route.GroupEdit -> GroupEditScreen(
            vm = vm,
            id = route.id,
            onBack = { nav.goBack() },
            onSaved = { nav.goBack() }
        )

        is Route.Memory -> MemoryScreen(
            vm = vm,
            ownerId = route.ownerId,
            ownerName = route.ownerName,
            onBack = { nav.goBack() }
        )

        is Route.History -> HistoryScreen(
            vm = vm,
            ownerId = route.ownerId,
            ownerName = route.ownerName,
            onBack = { nav.goBack() },
            onOpenChat = { nav.push(Route.Chat(it)) }
        )
    }
}
