package com.airoleplay.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.ui.components.NavKind

/**
 * 集中管理全应用的页面栈、转场方向与手势回退状态。
 * 从 JingApp 抽离后，路由切换、离开聊天页自动停生成、上一页标题预览都在一处维护。
 */
@Stable
class AppNavigator(private val vm: AppViewModel) {
    var stack by mutableStateOf<List<Route>>(listOf(Route.Home))
        private set

    /** 前进（true）或返回（false），用于对齐系统返回手势的动效方向。 */
    var forward by mutableStateOf(true)
        private set

    /** 本次返回是否已由预测性返回手势滑出屏幕，避免重复播放退场动画。 */
    var gestureSettled by mutableStateOf(false)

    val current: Route
        get() = stack.lastOrNull() ?: Route.Home

    val canGoBack: Boolean
        get() = stack.size > 1

    val previous: Route?
        get() = stack.dropLast(1).lastOrNull()

    val isRoot: Boolean
        get() = current is Route.Home ||
            current is Route.Chats ||
            current is Route.Worlds ||
            current is Route.Template ||
            current is Route.Settings

    val navKind: NavKind
        get() = when (current) {
            is Route.Home -> NavKind.Home
            is Route.Chats -> NavKind.Chat
            is Route.Worlds -> NavKind.World
            is Route.Template -> NavKind.Template
            is Route.Settings -> NavKind.Settings
            else -> NavKind.Home
        }

    fun push(route: Route) {
        forward = true
        stack = stack + route
    }

    fun root(route: Route) {
        forward = true
        stack = listOf(route)
    }

    fun selectTab(kind: NavKind) {
        root(
            when (kind) {
                NavKind.Home -> Route.Home
                NavKind.Chat -> Route.Chats
                NavKind.World -> Route.Worlds
                NavKind.Template -> Route.Template()
                NavKind.Settings -> Route.Settings()
            }
        )
    }

    fun switchChat(chatId: String) {
        forward = true
        stack = stack.dropLast(1) + Route.Chat(chatId)
    }

    fun goBack(viaGesture: Boolean = false) {
        if (stack.size <= 1) return
        if (stack.lastOrNull() is Route.Chat) {
            vm.stopGenerating()
            vm.stopImaging()
        }
        if (viaGesture) {
            gestureSettled = true
        }
        forward = false
        stack = stack.dropLast(1)
    }

    fun peekTitle(route: Route? = previous): String = when (route) {
        null, is Route.Home -> "境"
        is Route.Chats -> "会话"
        is Route.Worlds -> "世界书"
        is Route.Template -> "角色卡"
        is Route.TemplateCreate -> "新建模板"
        is Route.Settings -> "设置"
        is Route.Auth -> "账号"
        is Route.Theme -> "外观"
        is Route.Character -> vm.store.character(route.id)?.name ?: "角色"
        is Route.CharacterEdit -> if (route.id == "new") "新的角色" else "角色设定"
        is Route.Chat -> vm.store.chat(route.chatId)?.let { chat ->
            vm.store.character(chat.ownerId)?.name ?: chat.ownerName
        } ?: "对话"
        is Route.WorldEdit -> vm.store.world(route.id)?.name ?: "世界书"
        is Route.Group -> vm.store.group(route.id)?.name ?: "多人对话"
        is Route.GroupEdit -> "多人对话"
        is Route.Memory -> "${route.ownerName} · 记忆"
        is Route.History -> "${route.ownerName} · 往事"
    }
}

@Composable
fun rememberAppNavigator(vm: AppViewModel): AppNavigator = remember(vm) { AppNavigator(vm) }
