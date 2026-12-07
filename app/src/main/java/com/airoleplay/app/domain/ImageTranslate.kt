package com.airoleplay.app.domain

/**
 * 本地出图的「翻译层」。
 *
 * 背景：SD1.5 / SDXL 的 CLIP 词表里没有汉字。中文提示词进去不会报错，只会被当成
 * 一堆未知 token——表现为「出图跟没写一样」，或者画面里出现文字乱码。而状态卡里的
 * `frame`（这一帧的动作）和 `reason` 都是模型用中文写的，直接把中文塞进去等于没写。
 *
 * 做法：出图前拿最后一条消息当输入，让对话模型按 LocalDream 的 tag 习惯翻一遍，
 * 只保留动作 / 神态 / 姿势 / 互动，外貌与场景仍由 [ImagePrompt] + [TagDict] 出英文。
 *
 * 三条边界：
 * 1. 只翻「这一帧」——外貌、画风、画质、镜头由本地那套固定输出，不让模型改；
 * 2. 输出必须能被 CLIP 读——清洗掉解释、编号、代码块和中英混排的残句；
 * 3. 失败不阻塞出图——翻不出来就退回原始提示词，最坏结果跟没开这个开关一样。
 */
object ImageTranslate {

    private val han = Regex("[\\u4e00-\\u9fff]")

    /** 含汉字就认为 CLIP 读不了。标点、数字、英文都不算。 */
    fun hasChinese(text: String): Boolean = han.containsMatchIn(text)

    /**
     * 翻译用的 system prompt。
     *
     * 刻意用中文写指令（对话模型对中文指令的遵循度更好），但要求它只输出英文。
     * 「不要写外貌」这一条很关键：外貌由角色卡的 tag 固定，让模型重写会把「同一个人」毁掉。
     */
    fun system(): String = """
        你是 Stable Diffusion 的提示词翻译器。把给你的中文剧情，翻译成 LocalDream 能读的标准英文 tag。

        规则：
        1. 只输出英文 tag，用英文逗号分隔。不要句子、不要编号、不要解释、不要代码块、不要引号。
        2. 只写主角的动作、神态、姿势、与对方的互动。不写外貌、不写穿着、不写场景、不写画风、不写画质、不写镜头。
        3. 用 SD 常见词，每个 tag 2-5 个单词。例如：sitting on the edge of the bed, knees drawn up, looking away, faint smile, hands resting on his chest。
        4. 最多 12 个 tag，按对画面的重要性排序。
        5. 绝对不能出现中文、日文或任何汉字。
    """.trimIndent()

    /**
     * 翻译用的 user prompt。
     *
     * 「上面这段对话」就是对话框里的最后一条消息；frame / outfit / scene 是补充上下文，
     * 因为最后一条常常只有一句「……嗯」，单靠它翻不出动作。
     */
    fun user(lastMessage: String, frame: String, outfit: String, scene: String): String = buildString {
        appendLine("最后一条消息：")
        appendLine(lastMessage.trim().ifBlank { "（无）" })
        if (frame.isNotBlank() && !frame.trim().equals(lastMessage.trim(), ignoreCase = true)) {
            appendLine()
            appendLine("当前动作：${frame.trim()}")
        }
        if (outfit.isNotBlank()) {
            appendLine("当前穿着：${outfit.trim()}")
        }
        if (scene.isNotBlank()) {
            appendLine("当前场景：${scene.trim()}")
        }
        appendLine()
        append("请按 LocalDream 的标准 token 形式，把上面这段对话里主角的动作、神态、姿势翻译成英文 tag，按标准格式输出。")
    }

    /**
     * 清洗模型输出。
     *
     * 对话模型不会老实只吐 tag：常见的有 ``` 代码块、「Tags:」前缀、编号列表、
     * 中英对照（「sitting on bed（坐在床上）」）。这里按逗号切开逐段过滤：
     * 带汉字的整段丢掉，不是 1-8 个英文词的整段丢掉，最多留 12 段。
     */
    fun clean(raw: String): String {
        var s = raw.trim()
        if (s.isBlank()) return ""
        // 代码块围栏
        s = s.replace(Regex("```[a-zA-Z]*"), " ").replace("```", " ")
        // 「Tags:」「提示词：」这类前缀只留冒号后面的内容
        s = s.replace(
            Regex("(?im)^\\s*(tags?|prompt|positive prompt|提示词|英文\\s*tags?)\\s*[:：]\\s*"),
            ""
        )
        val parts = s
            .split(',', '，', '\n', ';', '；', '、')
            .asSequence()
            .map { it.trim().trim('-', '*', '•', '"', '\'', '`', '.', ' ') }
            .map { it.replace(Regex("^\\d+\\s*[.)、]\\s*"), "") }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .filter { !hasChinese(it) }
            .filter { it.length in 2..60 }
            .filter { it.split(' ').size in 1..8 }
            .filter { it.any { c -> c.isLetter() } }
            .take(12)
            .toList()
        return parts.joinToString(", ")
    }
}
