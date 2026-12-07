package com.airoleplay.app.domain

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.Character
import com.airoleplay.app.data.ChatMessage

/**
 * 把「她长什么样 + 此刻什么状态 + 刚才发生了什么」拼成一段生图提示词。
 *
 * 四条原则：
 * 1. 外貌单独成段，放在最前面 —— 生图模型对开头几十个 token 最敏感，脸和衣服必须在那儿定死；
 * 2. 情绪只翻译成「表情 / 姿势 / 距离」，不把 [m][d] 这些代号丢给模型，它不认识；
 * 3. 这一轮到底在做什么，要当**画面内容**写进去，不能降权成「仅作气氛」——
 *    那样等于告诉模型别画，出来的图自然跟对话无关；
 * 4. 明确禁止文字。gpt-image 这类模型很爱在画面里加标题，一旦渲染出中文就是乱码。
 */
object ImagePrompt {

    data class Style(val key: String, val label: String, val tags: String)

    val styles = listOf(
        Style(
            "cinematic", "电影感",
            "cinematic film still, anamorphic lens, 35mm, soft depth of field, " +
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

    /**
     * 本地生图（LocalDream / SD）用的角色锚：纯英文 tag，没有汉字也没有句子。
     *
     * 云端模型（gpt-image）能读中文散文，本地 CLIP 读不了——汉字在它词表里命中率为零，
     * 进去就是占位符。所以两条链路必须用两套外观：云端读 `appearance`，本地读这里。
     */
    fun looksForLocal(character: Character): String {
        val manual = character.appearanceTags.trim()
        return if (manual.isNotBlank()) TagDict.normalizeManual(manual)
        else TagDict.autoTags(character.appearance)
    }

    /**
     * 本地生图（LocalDream / SD）的完整提示词：七个槽位的填空题。
     *
     * 和云端版 [build] 的根本区别是**不写句子**。CLIP 对词序列的注意力随位置衰减，
     * 而且 77 token 之后直接截断，散文体进去只会把后半段喂给虚空。
     *
     * 槽位顺序就是权重顺序：人 → 景 → 衣 → 神态 → 动作 → 景别。
     * 前两个槽位一辈子不许动，它们是「每张图都是同一个人」的唯一保证。
     */
    /**
     * 长提示词版本，给 DiT 模型用（FLUX.2 Klein / Qwen-Image 2.1 / Z-Image）。
     *
     * 这些模型用 Qwen3 文本编码器，能读完整句子，77 token 的限制不存在。所以不再做
     * 词表压缩，而是把「长什么样 / 穿什么 / 在哪 / 在做什么 / 什么神情」写成一段。
     *
     * **一律英文**，包括 Qwen。文本编码器能读中文，但中英混排时英文 tag 的权重更稳，
     * 而且角色名、frame、outfit 这些来自对话的中文字段一旦混进来，画面里就可能冒出汉字。
     * 中文的动作与穿着由 [ImageTranslate] 提前翻好，这里只负责拼装。
     */
    fun buildProse(
        character: Character,
        state: CharState,
        frame: String = "",
        moment: String = "",
        styleKey: String = "anime",
        /** 翻译层产出的动作 / 神态 tag；非空时替换中文 frame。 */
        translated: String = "",
        /** 翻译层产出的穿着 tag；非空时替换中文 outfit。 */
        outfitEn: String = ""
    ): String {
        val look = looksForLocal(character).ifBlank { "a young woman" }
        // 翻译层最懂这一轮换了什么衣服；其次是用户自己填的英文；最后按场景兜底。
        val outfit = englishOnly(outfitEn)
            .ifBlank { englishOnly(state.outfit) }
            .ifBlank { TagDict.outfitFor(state.scene) }
        // 场景优先走词典：它会同时给出地点、时间、光线、天气四个维度，
        // 比一句「深夜的出租屋」信息量大得多。
        val scene = TagDict.sceneTags(state.scene).ifBlank { englishOnly(state.scene) }
        val act = translated.trim().ifBlank { englishOnly(frame.trim()) }.ifBlank { englishOnly(moment) }
        val mood = emotionList(state).joinToString(", ")

        return buildString {
            append("A detailed scene featuring a young woman, $look")
            if (outfit.isNotBlank()) append(", wearing $outfit")
            append(". ")
            if (scene.isNotBlank()) append("Setting: $scene. ")
            if (act.isNotBlank()) append("Action: $act. ")
            if (mood.isNotBlank()) append("Expression: $mood. ")
            append(styleOf(styleKey).tags)
            append(". Clear face, natural composition, coherent lighting, full frame, rich detail.")
        }
    }

    /**
     * 只接受不含汉字的文本。
     *
     * 中文进本地提示词等于占位符，留着还会把后面的英文一起挤掉（CLIP 只数 token 不认字）。
     * 宁可不写，也不要写一段读不懂的。
     */
    private fun englishOnly(text: String): String =
        text.trim().takeIf { it.isNotBlank() && !ImageTranslate.hasChinese(it) }.orEmpty()

    fun buildLocal(
        character: Character,
        state: CharState,
        /** 这一帧的动作，来自状态卡的 frame；为空则退回按数值猜的姿态。 */
        frame: String = "",
        styleKey: String = "anime",
        /**
         * 翻译层产出的动作/神态 tag（见 [ImageTranslate]）。
         *
         * 非空时**替换** frame，而不是追加：frame 是中文的，两个都放会把中文一起带进 CLIP。
         */
        translated: String = "",
        /** 翻译层产出的穿着 tag；非空时替换中文 outfit。 */
        outfitEn: String = ""
    ): String {
        val parts = mutableListOf("best quality", if (styleKey == "photoreal") "realistic" else "anime")
        looksForLocal(character).takeIf { it.isNotBlank() }?.let { parts += it }
        TagDict.sceneTags(state.scene).takeIf { it.isNotBlank() }?.let { parts += it }
        // 穿着是持续状态：模型没换装时沿用上一轮，从没给过就按场景兜底。
        // 中文穿着进 CLIP 等于没写，翻译层给了就用它的英文，没给就退回场景兜底的英文。
        val outfit = englishOnly(outfitEn)
            .ifBlank { englishOnly(state.outfit) }
            .ifBlank { TagDict.outfitFor(state.scene) }
        outfit.takeIf { it.isNotBlank() }?.let { parts += it }
        emotionTags(state).takeIf { it.isNotBlank() }?.let { parts += it }
        // 翻译优先；没开翻译时，含中文的 frame 直接丢掉——汉字在词表里命中率为零，
        // 留着只会占位、把后面的 medium shot 一起挤掉。
        val action = translated.trim().ifBlank { frame.trim() }
        val safeAction = if (ImageTranslate.hasChinese(action)) "" else action
        safeAction.takeIf { it.isNotBlank() }?.let { parts += it.take(160) }
        parts += "medium shot"
        return parts.joinToString(", ")
    }

    /** 本地版的负面词。独立字段传给接口，不占正向的 77 token。 */
    const val LOCAL_NEGATIVE =
        "lowres, worst quality, low quality, bad anatomy, bad hands, extra fingers, " +
            "missing fingers, watermark, text, signature, blurry, jpeg artifacts"

    /**
     * 数值 → 表情 tag。
     *
     * 和云端版 [emotion] 分开写，因为那边是给 gpt-image 读的散文，这边只有几个 token 的额度。
     * 羞耻度排第一：它是最视觉化的维度，也是养成系统里玩家最想「看见」的进度。
     */
    fun emotionTags(state: CharState): String = emotionList(state).joinToString(" ")

    /**
     * 和 [emotionTags] 是同一份数据，只是没拼成字符串。
     *
     * tag 版只有 77 token 的额度，词与词之间用空格最省；长段落版要给 DiT 模型读句子，
     * 空格连缀会变成「faint blush tired eyes arms crossed」这种读不通的串，得用逗号。
     */
    fun emotionList(state: CharState): List<String> {
        val out = mutableListOf<String>()
        when {
            state.shame >= 75 -> out += listOf("heavy blush", "averted eyes")
            state.shame >= 50 -> out += "blush"
            state.shame >= 30 -> out += "faint blush"
        }
        when {
            state.m < 30 -> out += listOf("sad", "head down")
            state.m < 45 -> out += "tired eyes"
            state.m >= 76 -> out += "soft smile"
        }
        when {
            state.d >= 70 -> out += "leaning close"
            state.d < 30 -> out += "arms crossed"
        }
        if (state.de >= 60) out += "relaxed"
        return out.distinct().take(5)
    }

    /**
     * 界面按钮发出去的话，不是剧情。
     *
     * 原来这两条会原样进提示词，所以点一次「继续」，画面里就只剩「继续」两个字可画。
     */
    private val controls = setOf(
        "继续", "继续吧", "继续啊", "继续呀", "继续说",
        "换个话题", "换个话题吧", "换话题", "换一个话题", "换个",
        "你在想什么", "你想什么", "然后呢", "说下去",
        "再来", "再来一次", "重新生成", "重来", "下一句"
    )

    /**
     * 出现这些词，说明这一帧里至少有两个人。
     *
     * 只收明确指向「两个人」的说法：抱膝盖、抱着外套都是单人，不能算。
     */
    private val together = listOf(
        "牵手", "牵住", "牵起", "牵着", "十指相扣", "十指",
        "抱住", "拥抱", "拥进", "搂住", "搂着", "怀里",
        "并肩", "并排", "依偎", "擦肩", "吻"
    )

    /** 夜景要暖光，白天要自然光；两者都不是（室内、说不清）就给中性环境光。 */
    private val nightWords = listOf("夜", "晚", "凌晨", "月光", "星光", "黄昏", "傍晚", "烛")
    private val dayWords = listOf("午后", "清晨", "早晨", "正午", "白天", "阳光", "日出", "晴")

    fun build(
        character: Character,
        state: CharState,
        recent: List<ChatMessage>,
        styleKey: String,
        suffix: String = "",
        /**
         * 这一轮实际发生了什么，来自状态卡的 reason。
         *
         * 只靠最近两条消息是不够的——那两个气泡往往只是一句对白（「……刚才，谢谢你。」），
         * 真正的地点、动作、两个人的关系都写在 reason 里。它才是最贴近画面的一句话。
         */
        moment: String = ""
    ): String {
        val style = styleOf(styleKey)
        // 手填的标签优先：用户既然写了英文，就是想要这个精确描述，不该再被中文外观覆盖。
        val manual = character.appearanceTags.trim()
        val looks = if (manual.isNotBlank()) TagDict.normalizeManual(manual) else character.appearance.trim()
        val fromDesc = looks.isBlank() && character.desc.isNotBlank()
        // scene 没更新过时，至少别退回角色卡的初始地点——那一退，画面就永远停在开场。
        val place = moment.trim().substringBefore('，').substringBefore('。').trim().take(60)
        val setting = state.scene.trim()
            .ifBlank { place }
            .ifBlank { character.scenario.trim() }
            .ifBlank { "a dim room, single practical light" }
        // 按行拆：一句「……刚才，谢谢你。」单独成段，对画面没有任何信息，不该占位置；
        // 同一段里的旁白（「她低着头，声音轻得几乎要被风吹散」）恰恰是最该画的。
        val beat = recent
            .filter { it.image == null && !it.failed }
            .takeLast(2)
            .flatMap { it.text.split('\n') }
            .map { it.trim() }
            .filter { it.isNotEmpty() && !isControl(it) && !dialogueOnly(it) }
            .takeLast(3)
        val thisFrame = listOf(
            moment.trim().take(160),
            beat.joinToString(" / ") { it.take(110) }
        ).filter { it.isNotBlank() }.joinToString(" / ")
        val twoShot = together.any { (moment + " " + beat.joinToString(" ")).contains(it) }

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
            // 双人画面里她还朝着镜头看就很怪，把「向观看者靠近」换成「向对方靠近」
            appendLine("Expression and body language: ${emotion(state).let { if (twoShot) it.replace("the viewer", "her partner") else it }}")
            if (thisFrame.isNotBlank()) {
                // 这一段是「画什么」，不是「什么气氛」。措辞上不能再出现
                // 「仅作氛围」「不要画出来」之类的降权说法。
                appendLine("This frame — the moment to depict: $thisFrame")
            }
            if (suffix.isNotBlank()) appendLine("Extra direction: ${suffix.trim().take(300)}")
            appendLine()
            appendLine(composition(twoShot))
            appendLine("Lighting: ${lighting(setting)}, rim light on her hair.")
            appendLine("Absolutely no text, no letters, no watermark, no logo, no caption, no border, no UI.")
        }.trim()
    }

    /** 点「继续」这类按钮不算剧情，不能当成画面内容。 */
    private fun isControl(text: String): Boolean =
        text.trim().trim('。', '！', '？', '!', '?', '…', '~', ' ').let { it in controls }

    private val quoted = Regex("「[^」]*」|\"[^\"]*\"|“[^”]*”")

    /** 整行只有一句台词，去掉引号就没剩什么——这种行对画面没有信息。 */
    private fun dialogueOnly(line: String): Boolean =
        quoted.replace(line, "").trim(' ', '，', '。', '…', '—', '、', '：', ':').length < 3

    /**
     * 构图跟着剧情走。
     *
     * 原来写死 medium close-up + one person only，双人牵手永远画不出来。
     * 现在只在真的出现双人动作时才用 two-shot，其余仍是单人——但没有硬性人数限制，
     * 免得模型为了守规矩把旁边的人删掉。
     *
     * 镜头也放宽到 medium-wide：medium shot 在多数模型里等于特写，
     * 背景一糊就看不出「在超市」还是「在车站」。
     */
    private fun composition(twoShot: Boolean): String =
        if (twoShot) {
            "Composition: medium-wide shot, two figures in frame sharing the same space, eye level, " +
                "both visible from the waist up, environment clearly readable behind them, soft depth of field."
        } else {
            "Composition: medium-wide shot, single subject, eye level, slightly off-centre, " +
                "environment clearly readable behind her, soft depth of field."
        }

    /**
     * 光跟场景走：夜景暖灯、白天自然光、其余（室内、说不清）给中性环境光。
     *
     * 原来只有「夜 / 不是夜」两档，于是「超市收银台」这种室内场景被当成白天户外，
     * 打了一层 directional daylight，和环境完全对不上。
     */
    private fun lighting(setting: String): String = when {
        nightWords.any { setting.contains(it) } -> "warm tungsten key light, deep falloff"
        dayWords.any { setting.contains(it) } -> "soft directional daylight, gentle falloff"
        else -> "soft ambient light, mixed indoor sources, gentle falloff"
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
