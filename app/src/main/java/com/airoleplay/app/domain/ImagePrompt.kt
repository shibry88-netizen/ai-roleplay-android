package com.airoleplay.app.domain

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.ChatMessage

/**
 * 把「她长什么样 + 此刻什么状态 + 刚才发生了什么」拼成一段生图提示词。
 *
 * 三条原则：
 * 1. 外貌单独成段，放在最前面 —— 生图模型对开头几十个 token 最敏感，脸和衣服必须在那儿定死；
 * 2. 情绪只翻译成「表情 / 姿势 / 距离」，不把 [m][d] 这些代号丢给模型，它不认识；
 * 3. 明确禁止文字。gpt-image 这类模型很爱在画面里加标题，一旦渲染出中文就是乱码。
 */
object ImagePrompt {

    data class Style(val key: String, val label: String, val tags: String)

    val styles = listOf(
        Style(
            "cinematic", "电影感",
            "cinematic film still, anamorphic lens, 35mm, shallow depth of field, " +
                "muted teal and amber palette, subtle film grain"
        ),
        Style(
            "photoreal", "写实",
            "photorealistic, natural skin texture, 85mm portrait lens, soft window light, fine detail"
        ),
        Style(
            "anime", "动画",
            "high quality anime illustration, clean lineart, soft cel shading, expressive eyes"
        ),
        Style(
            "ink", "水墨",
            "traditional Chinese ink painting, rice paper texture, restrained brush strokes, muted wash"
        ),
        Style(
            "film", "胶片",
            "analog film photograph, Kodak Portra 400, warm highlights, gentle contrast, visible grain"
        )
    )

    fun styleOf(key: String): Style = styles.firstOrNull { it.key == key } ?: styles.first()

    fun build(
        character: Character,
        state: CharState,
        recent: List<ChatMessage>,
        styleKey: String,
        suffix: String = ""
    ): String {
        val style = styleOf(styleKey)
        val looks = character.appearance.trim()
        val fromDesc = looks.isBlank() && character.desc.isNotBlank()
        val setting = state.scene.trim()
            .ifBlank { character.scenario.trim() }
            .ifBlank { "a dim room, single practical light" }
        val beat = recent
            .filter { it.image == null && !it.failed }
            .map { it.text.replace("\n", " ").trim() }
            .filter { it.isNotEmpty() }
            .takeLast(2)

        return buildString {
            appendLine(style.tags + ", single frame, 35mm photography.")
            appendLine()
            appendLine("Subject: ${character.name}${if (character.tagline.isNotBlank()) ", ${character.tagline.trim()}" else ""}")
            if (looks.isNotBlank()) {
                appendLine("Appearance (must match exactly): ${looks.take(600)}")
            } else if (fromDesc) {
                // 没单独填外貌时，描述里通常也写着长相，先拿来用，但别声称「必须一致」
                appendLine("Appearance (from the character description): ${character.desc.trim().take(400)}")
            } else {
                appendLine("Appearance: a young adult, modern casual clothing, natural looks")
            }
            appendLine("Setting: ${setting.take(300)}")
            appendLine("Expression and body language: ${emotion(state)}")
            if (beat.isNotEmpty()) {
                appendLine("Story mood (for atmosphere only, never render as text): ${beat.joinToString(" / ") { it.take(90) }}")
            }
            if (suffix.isNotBlank()) appendLine("Extra direction: ${suffix.trim().take(300)}")
            appendLine()
            appendLine("Composition: medium close-up, eye level, subject slightly off-centre, room for shadow around her.")
            appendLine("Lighting: warm tungsten key light, deep falloff, night interior, rim light on the hair.")
            appendLine("Absolutely no text, no letters, no watermark, no logo, no caption, no border, no UI. One person only.")
        }.trim()
    }

    /** 数值 → 可被画出来的表情与肢体。代号本身对生图模型没有意义。 */
    fun emotion(state: CharState): String {
        val parts = mutableListOf<String>()
        when {
            state.m < 30 -> parts += "cold, guarded expression, mouth set, gaze slightly averted"
            state.m < 45 -> parts += "quiet, subdued expression, faint fatigue around the eyes"
            state.m >= 76 -> parts += "soft, unguarded expression, the corner of her mouth just lifting"
            else -> parts += "composed expression, attentive eyes"
        }
        when {
            state.d < 30 -> parts += "shoulders angled slightly away, arms loosely folded"
            state.d >= 70 -> parts += "leaning toward the viewer, close and attentive"
        }
        if (state.shame >= 60) parts += "faint flush across the cheeks, chin lowered, lips pressed together"
        if (state.de >= 60) parts += "relaxed posture, comfortable at intimate distance"
        return parts.joinToString("; ")
    }
}
