package com.airoleplay.app.domain

/**
 * 中文外观 → CLIP 英文 tag。
 *
 * 为什么必须翻译：CLIP 词表里 91 个常用汉字命中 0 个，中文进提示词会被替换成
 * `<|endoftext|>` 占位符——它照样吃满 77 token 的预算，还把真正的英文挤到窗口外面。
 * 实测一段 47 token 的中文外貌描写，其中 41 个是这种垃圾。
 *
 * 所以出图链路只能全英文。用户不会写英文，就由这张表兜底；会写的直接手填，
 * 走 [normalizeManual] 原样透传，只做小写化和中文段翻译。
 */
object TagDict {

    private const val HAIR_COLOR = 1
    private const val HAIR_STYLE = 2
    private const val EYES = 3
    private const val BODY = 4
    private const val OUTFIT = 5
    private const val FEATURE = 6

    private data class Entry(val cn: String, val tag: String, val cat: Int)

    /**
     * 词表。不必按长度排，构造时会按中文长度倒序——
     * 必须让「黑色长发」先于「黑色」命中，否则会翻成 `black hair` 丢掉长度。
     */
    private val entries: List<Entry> = listOf(
        // ── 发色 ──────────────────────────────────────────
        Entry("银灰色", "silver hair", HAIR_COLOR),
        Entry("银灰", "silver hair", HAIR_COLOR),
        Entry("乌黑", "black hair", HAIR_COLOR),
        Entry("黑色", "black hair", HAIR_COLOR),
        Entry("黑发", "black hair", HAIR_COLOR),
        Entry("金色", "blonde hair", HAIR_COLOR),
        Entry("金发", "blonde hair", HAIR_COLOR),
        Entry("栗色", "brown hair", HAIR_COLOR),
        Entry("棕色", "brown hair", HAIR_COLOR),
        Entry("褐色", "brown hair", HAIR_COLOR),
        Entry("亚麻色", "ash blonde hair", HAIR_COLOR),
        Entry("银色", "silver hair", HAIR_COLOR),
        Entry("白发", "white hair", HAIR_COLOR),
        Entry("红色", "red hair", HAIR_COLOR),
        Entry("粉色", "pink hair", HAIR_COLOR),
        Entry("蓝色", "blue hair", HAIR_COLOR),
        Entry("紫色", "purple hair", HAIR_COLOR),
        Entry("绿色", "green hair", HAIR_COLOR),

        // ── 发型（长度类，可与发色合并成 long black hair）──────
        Entry("及腰长发", "long hair", HAIR_STYLE),
        Entry("黑长直发", "long black hair", HAIR_STYLE),
        Entry("黑长直", "long black hair", HAIR_STYLE),
        Entry("长直发", "long straight hair", HAIR_STYLE),
        Entry("长卷发", "long wavy hair", HAIR_STYLE),
        Entry("长发", "long hair", HAIR_STYLE),
        Entry("中长发", "medium hair", HAIR_STYLE),
        Entry("半长", "medium hair", HAIR_STYLE),
        Entry("短发", "short hair", HAIR_STYLE),
        Entry("齐肩", "shoulder length hair", HAIR_STYLE),
        // ── 发型（造型类，单独成 tag）──────────────────────────
        Entry("双马尾", "twintails", HAIR_STYLE),
        Entry("马尾", "ponytail", HAIR_STYLE),
        Entry("丸子头", "bun", HAIR_STYLE),
        Entry("盘成", "updo", HAIR_STYLE),
        Entry("盘发", "updo", HAIR_STYLE),
        Entry("刘海", "bangs", HAIR_STYLE),
        Entry("卷发", "wavy hair", HAIR_STYLE),

        // ── 瞳色 ──────────────────────────────────────────
        Entry("灰绿色", "grey green eyes", EYES),
        Entry("灰绿", "grey green eyes", EYES),
        Entry("琥珀色", "amber eyes", EYES),
        Entry("琥珀", "amber eyes", EYES),
        Entry("深红色", "dark red eyes", EYES),
        Entry("红瞳", "red eyes", EYES),
        Entry("红眼", "red eyes", EYES),
        Entry("蓝瞳", "blue eyes", EYES),
        Entry("蓝眼", "blue eyes", EYES),
        Entry("绿瞳", "green eyes", EYES),
        Entry("灰瞳", "grey eyes", EYES),
        Entry("金瞳", "gold eyes", EYES),
        Entry("异色瞳", "heterochromia", EYES),

        // ── 体型 ──────────────────────────────────────────
        Entry("纤细", "slim", BODY),
        Entry("清瘦", "slim", BODY),
        Entry("偏瘦", "slim", BODY),
        Entry("高挑", "tall", BODY),
        Entry("娇小", "petite", BODY),
        Entry("丰满", "curvy", BODY),
        Entry("结实", "athletic", BODY),
        Entry("皮肤很白", "pale skin", BODY),
        Entry("皮肤白", "pale skin", BODY),

        // ── 服装 ──────────────────────────────────────────
        Entry("深蓝色引航员长风衣", "navy trench coat", OUTFIT),
        Entry("深蓝色", "navy", OUTFIT),
        Entry("长风衣", "trench coat", OUTFIT),
        Entry("风衣", "trench coat", OUTFIT),
        Entry("黑色高领", "black turtleneck", OUTFIT),
        Entry("高领", "turtleneck", OUTFIT),
        Entry("灰色粗针织毛衣", "grey knit sweater", OUTFIT),
        Entry("粗针织毛衣", "grey knit sweater", OUTFIT),
        Entry("毛衣", "sweater", OUTFIT),
        Entry("工装背心", "work vest", OUTFIT),
        Entry("背心", "vest", OUTFIT),
        Entry("月白色中衣", "white inner robe", OUTFIT),
        Entry("中衣", "inner robe", OUTFIT),
        Entry("披风", "cloak", OUTFIT),
        Entry("深色长裤", "dark pants", OUTFIT),
        Entry("长裤", "pants", OUTFIT),
        Entry("牛仔裤", "jeans", OUTFIT),
        Entry("白衬衫", "white shirt", OUTFIT),
        Entry("衬衫", "shirt", OUTFIT),
        Entry("连衣裙", "dress", OUTFIT),
        Entry("短裙", "skirt", OUTFIT),
        Entry("裙子", "skirt", OUTFIT),
        Entry("裤子", "pants", OUTFIT),
        Entry("西装", "suit", OUTFIT),
        Entry("旗袍", "qipao", OUTFIT),
        Entry("卫衣", "hoodie", OUTFIT),
        Entry("T恤", "t-shirt", OUTFIT),
        Entry("t恤", "t-shirt", OUTFIT),
        Entry("校服", "school uniform", OUTFIT),
        Entry("制服", "uniform", OUTFIT),
        Entry("围裙", "apron", OUTFIT),
        Entry("睡衣", "pajamas", OUTFIT),
        Entry("浴巾", "towel", OUTFIT),
        Entry("浴袍", "bathrobe", OUTFIT),
        Entry("外套", "coat", OUTFIT),
        Entry("大衣", "coat", OUTFIT),
        Entry("泳装", "swimsuit", OUTFIT),
        Entry("内衣", "underwear", OUTFIT),

        // ── 特征 ──────────────────────────────────────────
        Entry("浅疤", "scar", FEATURE),
        Entry("伤疤", "scar", FEATURE),
        Entry("疤", "scar", FEATURE),
        Entry("小痣", "mole", FEATURE),
        Entry("痣", "mole", FEATURE),
        Entry("虎牙", "fang", FEATURE),
        Entry("护目镜", "goggles", FEATURE),
        Entry("厚茧", "calloused hands", FEATURE),
        Entry("薄茧", "calloused hands", FEATURE),
        Entry("旧茧", "calloused hands", FEATURE),
        Entry("烫伤", "burn scar", FEATURE)
    ).sortedByDescending { it.cn.length }

    private val stops = setOf(
        "a", "an", "the", "with", "wearing", "wear", "she", "her",
        "is", "and", "of", "in", "on", "at", "to", "girl", "boy"
    )

    private val asciiWord = Regex("[A-Za-z][A-Za-z0-9 \\-]{1,40}")

    /**
     * 从中文外貌里抽 tag。没人填英文时的默认路径。
     *
     * 输出按「人 → 头发 → 眼睛 → 体型 → 衣服 → 特征」排列，
     * 因为 CLIP 的注意力随位置衰减，越靠前越像本人。
     */
    fun autoTags(appearance: String): String {
        if (appearance.isBlank()) return "1girl"
        val s = collect(appearance)
        fun slot(cat: Int): List<String> = s[cat] ?: emptyList()

        val hair = mutableListOf<String>()
        var color = slot(HAIR_COLOR).firstOrNull().orEmpty()
        val styles = slot(HAIR_STYLE).toMutableList()
        // 黑长直这类词自带发色，不能再拼一次 black hair
        if (styles.remove("long black hair")) {
            hair += "long black hair"
            color = ""
        }
        val length = styles.firstOrNull {
            it.endsWith("hair") && it.substringBefore(' ') in setOf("long", "medium", "short", "shoulder")
        }
        val shape = styles.firstOrNull { it != length }
        when {
            length != null && color.isNotEmpty() -> {
                hair += length.removeSuffix("hair").trim() + " " + color
            }
            length != null -> hair += length
            else -> if (color.isNotEmpty()) hair += color
        }
        if (shape != null) hair += shape

        val parts = mutableListOf("1girl")
        if (hair.isNotEmpty()) parts += hair.joinToString(" ")
        slot(EYES).firstOrNull()?.let { parts += it }
        if (slot(BODY).isNotEmpty()) parts += slot(BODY).take(2).joinToString(" ")
        if (slot(OUTFIT).isNotEmpty()) parts += slot(OUTFIT).take(2).joinToString(" ")
        if (slot(FEATURE).isNotEmpty()) parts += slot(FEATURE).take(2).joinToString(" ")
        return parts.joinToString(", ")
    }

    /**
     * 手填标签的清理：英文原样保留顺序，中文段就地翻译。
     *
     * 顺序不能重排——位置就是权重，用户把 `long black hair` 写在第一个，
     * 说明他要这个特征压过一切，不能按类别给他挪到后面去。
     */
    fun normalizeManual(text: String): String {
        if (text.isBlank()) return ""
        val out = mutableListOf<String>()
        for (raw in text.split(',', '，', '\n')) {
            val seg = raw.trim()
            if (seg.isEmpty()) continue
            if (seg.any { it in '\u4e00'..'\u9fff' }) {
                val auto = autoTags(seg)
                if (auto.length > 5) {
                    out += auto.removePrefix("1girl, ").split(", ").filter { it.isNotBlank() }
                }
            } else {
                val en = cleanEn(seg)
                if (en.isNotEmpty()) out += en
            }
        }
        if (out.none { it.startsWith("1girl") || it.startsWith("1boy") }) out.add(0, "1girl")
        return out.distinct().joinToString(", ")
    }

    /**
     * 场景 → 默认穿着。模型没给 outfit 时的兜底，能盖住八成情况。
     *
     * 顺序有意义：浴室必须排在「卧室」前面，否则「卧室里的浴室」会先命中睡衣。
     */
    fun outfitFor(scene: String): String = when {
        scene.contains("浴室") || scene.contains("浴缸") || scene.contains("淋浴") -> "towel bare shoulders"
        scene.contains("泳池") || scene.contains("海边") || scene.contains("沙滩") -> "swimsuit"
        scene.contains("床") || scene.contains("卧室") || scene.contains("被窝") -> "pajamas"
        scene.contains("厨房") -> "apron over shirt"
        scene.contains("病") || scene.contains("医院") -> "hospital gown"
        scene.contains("教室") || scene.contains("学校") -> "school uniform"
        scene.contains("办公") || scene.contains("公司") -> "blouse"
        scene.contains("雨") || scene.contains("雪") -> "coat"
        scene.contains("街") || scene.contains("外面") || scene.contains("公园") -> "jacket"
        else -> ""
    }

    /**
     * 中文场景 → 英文 tag。
     *
     * `state.scene` 是给人和对话模型看的短句（「卧室，夜里，只开了床头灯」），
     * 直接进 CLIP 等于没写。这里只抽三类：在哪、什么时候、什么光——再多也没有预算。
     */
    fun sceneTags(scene: String): String {
        if (scene.isBlank()) return ""
        val place = places.entries.firstOrNull { scene.contains(it.key) }?.value
        val time = times.entries.firstOrNull { scene.contains(it.key) }?.value
        val light = lights.entries.firstOrNull { scene.contains(it.key) }?.value
        val weather = weathers.entries.firstOrNull { scene.contains(it.key) }?.value
        return listOfNotNull(place, time, light, weather).joinToString(" ")
    }

    private val places = linkedMapOf(
        // 搬家这类剧情会把场景长期停在「新家」，翻不出来等于出图没有背景。
        "新家" to "new home interior", "旧公寓" to "old apartment", "出租屋" to "old apartment",
        "玄关" to "entryway", "走廊" to "hallway", "楼道" to "stairwell", "楼梯间" to "stairwell",
        "阳台" to "balcony", "书房" to "study room", "商场" to "shopping mall", "机场" to "airport",
        "浴室" to "bathroom", "淋浴" to "bathroom", "浴缸" to "bathroom",
        "卧室" to "bedroom", "床" to "bedroom",
        "客厅" to "living room", "沙发" to "living room",
        "厨房" to "kitchen",
        "教室" to "classroom", "学校" to "classroom",
        "办公室" to "office", "公司" to "office",
        "图书馆" to "library", "书店" to "bookstore",
        "餐厅" to "restaurant", "咖啡馆" to "cafe", "咖啡店" to "cafe",
        "酒吧" to "bar", "酒店" to "hotel room", "旅馆" to "hotel room",
        "医院" to "hospital", "病房" to "hospital",
        "超市" to "supermarket", "便利店" to "convenience store",
        "地铁" to "subway", "车站" to "train station", "站台" to "train station",
        "车内" to "car interior", "车里" to "car interior",
        "公园" to "park", "海边" to "beach", "沙滩" to "beach",
        "天台" to "rooftop", "楼顶" to "rooftop",
        "街" to "street", "巷" to "alley", "路上" to "street"
    )

    /** 天气单独一类：它和地点可以同时成立（雨夜街头 = street + night + rain）。 */
    private val weathers = linkedMapOf(
        "雨" to "rainy", "雪" to "snowy", "雾" to "foggy", "雷" to "stormy"
    )

    /** 顺序有意义：「深夜」必须排在「夜」前面，否则只剩一个夜。 */
    private val times = linkedMapOf(
        "深夜" to "late night", "凌晨" to "late night",
        "清晨" to "morning", "早晨" to "morning", "早上" to "morning",
        "午后" to "afternoon", "下午" to "afternoon", "中午" to "noon",
        "黄昏" to "sunset", "傍晚" to "sunset", "日落" to "sunset",
        "夜" to "night", "晚" to "night", "月光" to "night",
        "白天" to "day", "阳光" to "day"
    )

    private val lights = linkedMapOf(
        "台灯" to "warm lamp light", "床头灯" to "warm lamp light",
        "暖灯" to "warm lamp light", "烛" to "candlelight",
        "霓虹" to "neon light", "月光" to "moonlight",
        "阳光" to "sunlight", "日光" to "sunlight",
        "昏暗" to "dim light", "黑" to "dark room"
    )

    /**
     * 粗略估算 CLIP token。
     *
     * 不内置 BPE 词表（1.5MB 只为了显示一个数字不值），按「一个词 + 一个逗号各算一个」
     * 再乘 1.15 留余量。用于界面提示，不用于硬截断。
     */
    fun estimateTokens(s: String): Int {
        if (s.isBlank()) return 0
        val words = s.split(' ', ',', '\n').count { it.isNotBlank() }
        val commas = s.count { it == ',' }
        return ((words + commas) * 1.15).toInt() + 2
    }

    // ── 内部 ──────────────────────────────────────────────

    /** 「红色眼睛」里的红是瞳色，不是发色。必须先按后接名词定类，再查通用表。 */
    private val eyePhrase = Regex(
        "(深红|银灰|灰绿|琥珀|黑|白|红|蓝|绿|灰|金|银|棕|褐|紫|粉)色?(?:的)?" +
            "(眼睛|眼珠|眼眸|瞳孔|瞳|眼)"
    )

    /** 「黑色高领」里的黑是衣服颜色。同一套逻辑，否则会被当成黑发。 */
    private val clothPhrase = Regex(
        "(深蓝|浅蓝|藏青|酒红|墨绿|黑|白|红|蓝|绿|灰|金|银|棕|褐|紫|粉|米)色?(?:的)?" +
            "(连衣裙|衬衫|毛衣|外套|风衣|大衣|短裙|长裤|牛仔裤|制服|校服|睡衣|围裙|" +
            "背心|浴袍|浴巾|内衣|泳装|披风|中衣|T恤|卫衣|西装|旗袍|高领|裙子|裤子)"
    )

    private val colorEn = mapOf(
        "深蓝" to "navy", "浅蓝" to "light blue", "藏青" to "navy", "酒红" to "wine red",
        "墨绿" to "dark green", "银灰" to "silver grey", "灰绿" to "grey green",
        "深红" to "dark red", "琥珀" to "amber",
        "黑" to "black", "白" to "white", "红" to "red", "蓝" to "blue", "绿" to "green",
        "灰" to "grey", "金" to "gold", "银" to "silver", "棕" to "brown", "褐" to "brown",
        "紫" to "purple", "粉" to "pink", "米" to "beige"
    )

    /** 按类别收集命中的 tag，同时吃掉已匹配的中文，避免「黑」和「黑色」重复命中。 */
    private fun collect(text: String): Map<Int, List<String>> {
        var rest = text
        val out = HashMap<Int, MutableList<String>>()

        fun put(cat: Int, tag: String) {
            if (tag.isEmpty()) return
            val list = out.getOrPut(cat) { mutableListOf() }
            if (tag !in list) list += tag
        }

        // 1) 先吃掉完整的服装长词（「深蓝色引航员长风衣」），否则会被拆成 navy + 风衣
        for (e in entries) {
            if (e.cat != OUTFIT || e.cn.length < 4 || !rest.contains(e.cn)) continue
            rest = rest.replace(e.cn, "  ")
            put(OUTFIT, e.tag)
        }

        // 2) 颜色 + 服装名词
        rest = clothPhrase.replace(rest) { m ->
            val c = colorEn[m.groupValues[1]]
            val cloth = entries.firstOrNull { it.cn == m.groupValues[2] && it.cat == OUTFIT }?.tag
            if (c != null && cloth != null) {
                put(OUTFIT, "$c $cloth")
                "  "
            } else m.value
        }

        // 3) 颜色 + 眼/瞳
        rest = eyePhrase.replace(rest) { m ->
            val c = colorEn[m.groupValues[1]]
            if (c != null) {
                put(EYES, "$c eyes")
                "  "
            } else m.value
        }

        // 4) 剩下的走通用表（发色、发型、体型、特征、单件服装）
        for (e in entries) {
            if (!rest.contains(e.cn)) continue
            rest = rest.replace(e.cn, "  ")
            put(e.cat, e.tag)
        }

        // 原文里本来就写着的英文，当成服装补充（用户可能中英混着写）
        for (m in asciiWord.findAll(rest)) {
            val en = cleanEn(m.value)
            if (en.isNotEmpty()) put(OUTFIT, en)
        }
        // 子串去重：已经有 burn scar 就不要 scar，省 token
        for (cat in listOf(FEATURE, OUTFIT, BODY)) {
            val cur = out[cat] ?: continue
            out[cat] = cur.filter { x -> cur.none { y -> y != x && x in y } }.toMutableList()
        }
        return out
    }

    private fun cleanEn(seg: String): String =
        seg.split(' ', ',', '，', '\n')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && it !in stops }
            .joinToString(" ")
}
