package com.airoleplay.app.domain

import com.airoleplay.app.data.SkillItem

/**
 * 把技能包拼成真正进提示词的那段文本。
 *
 * 顺序：SKILL.md 正文 → 各附件（按路径排序，references 在前、scripts 在后）。
 * 不做摘要、不截断——附件是用户明确要求「全部带上」的。安装说明（manual）不在这里，
 * 它是给人看的，由 UI 单独展示。
 */
object SkillText {

    fun full(skill: SkillItem): String {
        if (skill.files.isEmpty()) return skill.body.trim()
        val visible = skill.files.filter { it.kind != "manual" && it.text.isNotBlank() }
        if (visible.isEmpty()) return skill.body.trim()
        return buildString {
            append(skill.body.trim())
            visible.forEach { f ->
                appendLine()
                appendLine()
                appendLine("=== 附件：${f.path} ===")
                append(f.text.trim())
            }
        }
    }

    /** 会被塞进提示词的字符数（正文 + 附件，不含安装说明）。 */
    fun chars(skill: SkillItem): Int =
        skill.body.length + skill.files.filter { it.kind != "manual" }.sumOf { it.text.length }

    fun attachmentCount(skill: SkillItem): Int =
        skill.files.count { it.kind != "manual" && it.text.isNotBlank() }
}
