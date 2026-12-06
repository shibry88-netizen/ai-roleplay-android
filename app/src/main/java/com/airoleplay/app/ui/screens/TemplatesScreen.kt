package com.airoleplay.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.airoleplay.app.AppViewModel
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.newId
import com.airoleplay.app.net.CloudClient
import com.airoleplay.app.net.TemplateItem
import com.airoleplay.app.ui.components.Backdrop
import com.airoleplay.app.ui.components.EmptyState
import com.airoleplay.app.ui.components.GlassCard
import com.airoleplay.app.ui.components.JingField
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private val tplJson = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * 模板页。
 *
 * 列表是公开的，不需要登录；点开能看到角色卡，一键复制到自己的人物里。
 * 管理员在设置页上传，这里只管展示与取用。
 */
@Composable
fun TemplatesScreen(
    vm: AppViewModel,
    onOpenCharacter: (String) -> Unit,
    preview: List<TemplateItem>? = null
) {
    var items by remember { mutableStateOf(preview.orEmpty()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var q by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf<TemplateItem?>(null) }
    var detailLoading by remember { mutableStateOf(false) }
    var detailErr by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    var toast by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    // 列表接口只给摘要，正文要在点开时单独拉一次；不然 payload 为空，按钮永远是灰的。
    fun openDetail(item: TemplateItem, force: Boolean = false) {
        detail = item
        detailErr = null
        if (!force && item.payload.isNotBlank()) {
            detailLoading = false
            return
        }
        detailLoading = true
        scope.launch {
            vm.cloud.template(item.id)
                .onSuccess { full ->
                    detail = full
                    detailLoading = false
                }
                .onFailure {
                    detailErr = it.message ?: "读取失败"
                    detailLoading = false
                }
        }
    }

    LaunchedEffect(tick) {
        if (preview != null) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        vm.cloud.templates(q).onSuccess {
            items = it
            loading = false
        }.onFailure {
            error = it.message
            loading = false
        }
    }

    Backdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("模板", style = TextStyle(fontFamily = Display, fontSize = 28.sp, color = Ink.Text))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "别人写好的角色，取来即用",
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint),
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        JingField("", q, { q = it }, placeholder = "搜名字、简介或标签", singleLine = true)
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier
                            .height(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Ink.SurfaceMax)
                            .clickable { tick++ }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("搜索", style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Text))
                    }
                }
            }

            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("读取中…", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.TextFaint))
                }
                error != null -> EmptyState(
                    title = "没能连上模板库",
                    desc = error ?: "",
                    action = "重试"
                ) { tick++ }
                items.isEmpty() -> EmptyState(
                    title = "还没有模板",
                    desc = "管理员可以在设置 → 云端里，把角色发布到这里",
                    action = "刷新"
                ) { tick++ }
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp, 4.dp, 20.dp, 100.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(items, key = { it.id }) { t ->
                        TemplateCard(t) { openDetail(t) }
                    }
                }
            }
        }
    }

    detail?.let { t ->
        TemplateDetail(
            t = t,
            loading = detailLoading,
            error = detailErr,
            onRetry = { openDetail(t, force = true) },
            onDismiss = {
                detail = null
                detailErr = null
            },
            onUse = {
                val c = runCatching { tplJson.decodeFromString(Character.serializer(), t.payload) }.getOrNull()
                if (c == null) {
                    toast = "这个模板的内容读不出来"
                } else {
                    val copy = c.copy(id = newId("c"), builtIn = false, createdAt = System.currentTimeMillis())
                    vm.store.upsertCharacter(copy)
                    items = items.map { if (it.id == t.id) it.copy(downloads = it.downloads + 1) else it }
                    detail = null
                    toast = "已加入人物：${copy.name}"
                    // 计数是锦上添花，失败也不该挡着用户用
                    scope.launch { vm.cloud.takeTemplate(t.id) }
                    onOpenCharacter(copy.id)
                }
            }
        )
    }

    if (toast != null) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 88.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Ink.SurfaceMax)
                    .clickable { toast = null }
                    .padding(horizontal = 16.dp, vertical = 11.dp)
            ) {
                Text(toast!!, style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Ink.Text))
            }
        }
    }
}

@Composable
private fun TemplateCard(t: TemplateItem, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(62.dp)
                    .aspectRatio(0.78f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Ink.SurfaceMax)
            ) {
                if (t.cover.isNotBlank()) {
                    AsyncImage(
                        model = CloudClient.BASE + t.cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("角", style = TextStyle(fontFamily = Display, fontSize = 22.sp, color = Ink.GoldDeep))
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    t.title,
                    style = TextStyle(fontFamily = Display, fontSize = 16.5.sp, color = Ink.Text),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (t.summary.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        t.summary,
                        style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.TextDim, lineHeight = 17.sp),
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (t.tag.isNotBlank()) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Ink.SurfaceMax)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(t.tag, style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextDim))
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        "${t.downloads} 次取用 · ${t.author}",
                        style = TextStyle(fontFamily = Body, fontSize = 9.5.sp, color = Ink.TextFaint),
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun TemplateDetail(
    t: TemplateItem,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onUse: () -> Unit
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        TemplateDetailCard(t, loading, error, onRetry, onDismiss, onUse)
    }
}

/** 详情卡本体，和 Dialog 分开，测试里能直接渲染截图。 */
@Composable
internal fun TemplateDetailCard(
    t: TemplateItem,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onUse: () -> Unit
) {
    val c = remember(t.id, t.payload) {
        if (t.payload.isBlank()) null
        else runCatching { tplJson.decodeFromString(Character.serializer(), t.payload) }.getOrNull()
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Ink.Surface)
            .border(1.dp, Ink.Line, RoundedCornerShape(24.dp))
            .padding(22.dp)
    ) {
            Text(t.title, style = TextStyle(fontFamily = Display, fontSize = 21.sp, color = Ink.Text))
            Spacer(Modifier.height(4.dp))
            Text(
                "${t.author} · ${t.downloads} 次取用",
                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
            )
            Spacer(Modifier.height(14.dp))

            when {
                loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "正在取回角色内容…",
                        style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextFaint)
                    )
                }
                error != null -> Column {
                    Text(
                        error,
                        style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.Rose, lineHeight = 19.sp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, Ink.Line, RoundedCornerShape(10.dp))
                            .clickable { onRetry() }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text("重试", style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = Ink.Text))
                    }
                }
                c != null -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.emoji, fontSize = 26.sp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                c.name,
                                style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Ink.Text, fontWeight = FontWeight.Medium)
                            )
                            if (c.tagline.isNotBlank()) {
                                Text(c.tagline, style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint))
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        c.desc.ifBlank { c.persona }.ifBlank { t.summary },
                        style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextDim, lineHeight = 20.sp),
                        maxLines = 6, overflow = TextOverflow.Ellipsis
                    )
                }
                else -> {
                    Text(t.summary, style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, color = Ink.TextDim, lineHeight = 20.sp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "这个模板的内容读不出来，可能发布时出了错。",
                        style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.Rose)
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    com.airoleplay.app.ui.components.GhostButton("关闭") { onDismiss() }
                }
                Box(Modifier.weight(1.3f)) {
                    com.airoleplay.app.ui.components.PrimaryButton(
                        "取用这个角色",
                        enabled = c != null && !loading
                    ) { onUse() }
                }
            }
    }
}
