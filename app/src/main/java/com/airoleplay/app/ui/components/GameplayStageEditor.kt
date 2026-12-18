package com.airoleplay.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airoleplay.app.data.GameplayStage
import com.airoleplay.app.ui.theme.Body
import com.airoleplay.app.ui.theme.Display
import com.airoleplay.app.ui.theme.Ink

/**
 * 新建/上传玩法模板时的阶段草稿。
 *
 * [cast] 存的是角色 key（本机角色 id、刚选中的模板 key 或新建页的角色序号），
 * 发布时再由调用方映射成角色名——避免改昵称后阶段里还留着旧名字。
 */
data class StageDraft(
    val title: String = "",
    val goal: String = "",
    val rules: String = "",
    val intro: String = "",
    val cast: List<String> = emptyList(),
    val rounds: Int = GameplayStage.DEFAULT_ROUNDS
) {
    fun toStage(namesByKey: Map<String, String>): GameplayStage = GameplayStage(
        title = title.trim(),
        goal = goal.trim(),
        rules = rules.trim(),
        intro = intro.trim(),
        cast = cast.mapNotNull { namesByKey[it] }.distinct(),
        rounds = rounds
    )
}

fun stageDraftsValid(stages: List<StageDraft>): Boolean =
    stages.isEmpty() || stages.all { it.goal.isNotBlank() }

/**
 * 玩法模板的「循序渐进」阶段编辑区。
 *
 * 参考分幕/渐进解锁玩法：每个阶段写清这一幕的目标、最多聊几轮，以及这一幕新登场的人。
 * 未登场的人整张卡不会进提示词；阶段按顺序推进，不会跳过。
 */
@Composable
fun GameplayStageEditor(
    stages: List<StageDraft>,
    onChange: (List<StageDraft>) -> Unit,
    /** key 到展示名的映射；例如新建页的 "0"→主角昵称、上传页的本机/模板 key→角色名。 */
    castChoices: List<Pair<String, String>>
) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("循序渐进（分阶段登场）")
            Spacer(Modifier.weight(1f))
            StageActionPill("＋ 添加阶段") {
                onChange(stages + StageDraft())
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "每个阶段有独立目标与登场角色：先认识 A，聊满本阶段轮数或达成目标后进入下一幕，才解锁 B、C、D。未登场的角色不会提前出现在剧情里。",
            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint, lineHeight = 16.sp)
        )
        if (stages.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "不添加阶段就是原来的单任务玩法。",
                style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
            )
        }
        stages.forEachIndexed { idx, st ->
            Spacer(Modifier.height(12.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Ink.Surface)
                    .border(1.dp, Ink.LineSoft, RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "第 ${idx + 1} 阶段",
                        style = TextStyle(
                            fontFamily = Display, fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium, color = Ink.Text
                        )
                    )
                    Spacer(Modifier.weight(1f))
                    StageActionPill("移除") {
                        onChange(stages.filterIndexed { i, _ -> i != idx })
                    }
                }
                Spacer(Modifier.height(10.dp))
                JingField(
                    "阶段标题",
                    st.title,
                    { onChange(stages.mapIndexed { i, s -> if (i == idx) s.copy(title = it) else s }) },
                    singleLine = true,
                    placeholder = "例如：初遇 / 雨夜来客",
                    hint = "可留空"
                )
                Spacer(Modifier.height(10.dp))
                JingField(
                    "阶段目标",
                    st.goal,
                    { onChange(stages.mapIndexed { i, s -> if (i == idx) s.copy(goal = it) else s }) },
                    minHeight = 64,
                    placeholder = "这一阶段要达成什么？例如：认识阿澄并取得她的信任",
                    hint = "必填"
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "本阶段新登场 / 新认识的角色",
                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
                )
                Spacer(Modifier.height(6.dp))
                if (castChoices.isEmpty()) {
                    Text(
                        "先填写角色昵称，再回来勾选本阶段登场的人。",
                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextFaint)
                    )
                } else {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        castChoices.forEach { (key, name) ->
                            val on = key in st.cast
                            StageChoicePill(name, on) {
                                val next = if (on) st.cast - key else st.cast + key
                                onChange(stages.mapIndexed { i, s -> if (i == idx) s.copy(cast = next) else s })
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "本阶段最多轮数",
                    style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = Ink.TextFaint)
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    val options = listOf(1, 2, 3, 5).let { if (st.rounds in it) it else (it + st.rounds).sorted() }
                    options.forEach { n ->
                        StageChoicePill("$n 轮", st.rounds == n) {
                            onChange(stages.mapIndexed { i, s -> if (i == idx) s.copy(rounds = n) else s })
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                JingField(
                    "阶段规则",
                    st.rules,
                    { onChange(stages.mapIndexed { i, s -> if (i == idx) s.copy(rules = it) else s }) },
                    minHeight = 52,
                    placeholder = "只属于这一幕的限制或失败条件",
                    hint = "可留空"
                )
                Spacer(Modifier.height(10.dp))
                JingField(
                    "阶段入场提示",
                    st.intro,
                    { onChange(stages.mapIndexed { i, s -> if (i == idx) s.copy(intro = it) else s }) },
                    minHeight = 52,
                    placeholder = "进入这一幕时给模型的引导，例如：门铃响了，来了一个陌生人",
                    hint = "可留空"
                )
            }
        }
    }
}

@Composable
private fun StageChoicePill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) Ink.Gold else Ink.SurfaceHi)
            .border(1.dp, if (selected) Ink.Gold else Ink.Line, RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Body, fontSize = 11.sp,
                color = if (selected) Ink.OnGold else Ink.TextDim,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun StageActionPill(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, Ink.Line, RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(text, style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = Ink.TextDim))
    }
}
