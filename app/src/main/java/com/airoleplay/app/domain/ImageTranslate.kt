package com.airoleplay.app.domain

/**
 * 本地出图的「翻译层」。
 *
 * 背景：不管 SD1.5 的 CLIP 还是 DiT 的 Qwen3 文本编码器，中英混排时英文 tag 的权重
 * 都比中文句子稳。而状态卡里的 `frame`（这一帧的动作）、`reason`（发生了什么）、
 * `outfit`（穿着）全是模型用中文写的，直接塞进去会丢掉一大半语义。
 *
 * 做法：出图前拿最后一条消息当输入，让对话模型按 LocalDream 的 tag 习惯翻成两段：
 * `action:`（动作 / 神态 / 姿势 / 互动）与 `outfit:`（这一身衣服）。外貌、场景、画风
 * 仍由 [ImagePrompt] + [TagDict] 出英文——外貌每轮重写就保不住「同一个人」了。
 *
 * 三条边界：
 * 1. 只翻「这一帧」与「这一身」——外貌、画风、画质、镜头由本地那套固定输出；
 * 2. 输出必须能被文本编码器读——清洗掉解释、编号、代码块和中英混排的残句；
 * 3. 失败不阻塞出图——翻不出来就退回英文兜底，最坏结果跟没开翻译一样。
 */
object ImageTranslate {

    private val han = Regex("[\\u4e00-\\u9fff]")

    /** 含汉字就认为模型读不顺。标点、数字、英文都不算。 */
    fun hasChinese(text: String): Boolean = han.containsMatchIn(text)

    /** 翻译结果：动作段与穿着段分开，分别进提示词的不同槽位。 */
    data class Tags(val action: String, val outfit: String)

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
        2. 输出两行，严格用这两个前缀：
           action: 主角的动作、神态、姿势、与对方的互动
           outfit: 主角这一身穿着的英文 tag（只写衣服本身，不写长相）
        3. 不写外貌、不写发型、不写脸、不写场景、不写画风、不写画质、不写镜头。
        4. 用 SD 常见词，每个 tag 2-5 个单词。例如：action: sitting on the edge of the bed, knees drawn up, looking up, faint smile
        5. action 最多 12 个 tag，outfit 最多 4 个，按对画面的重要性排序。
        6. 绝对不能出现中文、日文或任何汉字。原文没写穿着时，outfit 行留空。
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
        append("请按 LocalDream 的标准 token 形式，把上面这段对话里主角的动作、神态、姿势翻译成英文 tag，")
        append("并单独给出当前穿着的英文 tag。严格按 action: 与 outfit: 两行输出。")
    }

    /**
     * 解析模型输出。
     *
     * 对话模型不会老实只吐 tag：常见的有 ``` 代码块、「Tags:」前缀、编号列表、
     * 中英对照（「sitting on bed（坐在床上）」），也可能干脆忘了写 outfit 行。
     * 所以按行先分槽，再逐段清洗；没有前缀时整段当 action，兼容旧格式。
     */
    fun parse(raw: String): Tags {
        val text = raw.trim()
        if (text.isBlank()) return Tags("", "")
        val action = StringBuilder()
        val outfit = StringBuilder()
        var slot = "action"

        val actionHead = Regex("(?i)^\\s*(action|动作|tags?|prompt|positive prompt|提示词)\\s*[:：]\\s*(.*)$")
        val outfitHead = Regex("(?i)^\\s*(outfit|clothing|clothes|穿着|服装)\\s*[:：]\\s*(.*)$")

        for (line in text.lines()) {
            val l = line.trim()
            val o = outfitHead.find(l)
            val a = actionHead.find(l)
            when {
                o != null -> {
                    slot = "outfit"
                    outfit.append(o.groupValues[2]).append(", ")
                }
                a != null -> {
                    slot = "action"
                    action.append(a.groupValues[2]).append(", ")
                }
                l.isBlank() -> {}
                slot == "outfit" -> outfit.append(l).append(", ")
                else -> action.append(l).append(", ")
            }
        }
        return Tags(clean(action.toString(), 12), clean(outfit.toString(), 4))
    }

    /** 只要动作段时的兼容入口。 */
    fun clean(raw: String): String = parse(raw).action

    /**
     * 清洗一段 tag。
     *
     * 按逗号切开逐段过滤：带汉字的整段丢掉，不是 1-8 个英文词的整段丢掉，
     * 超过 [max] 段的部分丢掉。
     */
    fun clean(raw: String, max: Int): String {
        var s = raw.trim()
        if (s.isBlank()) return ""
        // 代码块围栏
        s = s.replace(Regex("```[a-zA-Z]*"), " ").replace("```", " ")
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
            .take(max.coerceAtLeast(1))
            .toList()
        return parts.joinToString(", ")
    }
}
