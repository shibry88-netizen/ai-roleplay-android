package com.airoleplay.app.data

/**
 * 上下文长度的来源。展示时用不同前缀区分可信度：
 * - API      网关直接返回，最可信
 * - CATALOG  OpenRouter 公开模型库，权威但可能有版本偏差
 * - BUILTIN  内置表，随 App 发布，会过期
 * - GUESS    从名字里的 32k / 128k 猜出来
 * - NONE     未知
 */
enum class CtxSource { API, CATALOG, BUILTIN, GUESS, NONE }

data class ModelMeta(
    val contextTokens: Int? = null,
    val ctxSource: CtxSource = CtxSource.NONE,
    val reasoning: Boolean = false,
    val supportsEffort: Boolean = false,
    val efforts: List<String> = emptyList(),
    val defaultEffort: String? = null
)

object ModelCatalog {

    /** 把 token 数格式化成 "1M" / "200K" / "8K"。 */
    fun fmt(tokens: Int?): String {
        if (tokens == null || tokens <= 0) return "—"
        return when {
            tokens >= 1_000_000 -> "${pick(tokens, 1_048_576.0, 1_000_000.0)}M"
            tokens >= 1000 -> "${pick(tokens, 1024.0, 1000.0)}K"
            else -> "$tokens"
        }
    }

    /**
     * 128000 既是 128×1000 也是 125×1024，两个进制都能整除；
     * 这时取标称值（1000 进制）更符合厂商说法。其余情况取误差更小的那个。
     */
    private fun pick(tokens: Int, binary: Double, decimal: Double): Long {
        val a = tokens / binary
        val b = tokens / decimal
        val ea = Math.abs(a - Math.round(a)) / a
        val eb = Math.abs(b - Math.round(b)) / b
        return if (eb <= ea) Math.round(b) else Math.round(a)
    }

    /** 展示用文本：推测值加 ≈ 前缀。 */
    fun label(tokens: Int?, source: CtxSource): String {
        if (tokens == null) return "—"
        val s = fmt(tokens)
        return if (source == CtxSource.GUESS) "≈$s" else s
    }

    fun sourceLabel(source: CtxSource): String = when (source) {
        CtxSource.API -> "接口返回"
        CtxSource.CATALOG -> "模型库"
        CtxSource.BUILTIN -> "内置表"
        CtxSource.GUESS -> "按名字推测"
        CtxSource.NONE -> "未知"
    }

    // ---------------- 归一化 ----------------

    private val VENDOR_PREFIXES = listOf(
        "openai/", "anthropic/", "google/", "deepseek/", "qwen/", "meta-llama/",
        "meta/", "mistralai/", "x-ai/", "xai/", "moonshotai/", "moonshot/",
        "z-ai/", "zhipu/", "thudm/", "01-ai/", "baidu/", "bytedance/",
        "alibaba/", "minimax/", "tencent/", "inflection/", "cohere/",
        "nvidia/", "microsoft/", "amazon/", "ai21/", "perplexity/"
    )

    /** 去掉 vendor 前缀、日期后缀、:free 之类，用于跨库匹配。 */
    fun normalize(id: String): String {
        var s = id.lowercase().trim()
        s = s.substringAfterLast('/').ifEmpty { s }
        s = s.substringBefore(':')
        s = Regex("-\\d{8}$").replace(s, "")
        s = Regex("-\\d{4}-\\d{2}-\\d{2}$").replace(s, "")
        s = s.removeSuffix("-latest")
        s = s.replace('.', '-').replace('_', '-')
        return s
    }

    // ---------------- 内置表 ----------------

    private data class Rule(
        val match: String,
        val tokens: Int,
        val reasoning: Boolean = false,
        val effort: Boolean = false,
        val word: Boolean = false
    )

    /**
     * 顺序敏感：先具体后宽泛。只收高置信度条目，拿不准的宁可不写，
     * 让 [lookup] 返回 NONE，也不要给用户一个错误数字。
     */
    private val RULES = listOf(
        Rule("gpt-5", 400_000, reasoning = true, effort = true),
        Rule("gpt-4.1", 1_047_576),
        Rule("gpt-4o", 128_000),
        Rule("gpt-4-turbo", 128_000),
        Rule("gpt-4-32k", 32_768),
        Rule("gpt-3.5-turbo", 16_385),
        Rule("o4-mini", 200_000, reasoning = true, effort = true),
        Rule("o3", 200_000, reasoning = true, effort = true, word = true),
        Rule("o1", 200_000, reasoning = true, effort = true, word = true),
        Rule("claude-3-7", 200_000, reasoning = true, effort = true),
        Rule("claude-3.7", 200_000, reasoning = true, effort = true),
        // Sonnet 4.5 的 1M 需要 beta header，普通请求仍是 200K，按保守值标
        Rule("claude-sonnet-4", 200_000, reasoning = true, effort = true),
        Rule("claude-opus-4", 200_000, reasoning = true, effort = true),
        Rule("claude-haiku-4", 200_000, reasoning = true, effort = true),
        Rule("claude", 200_000),
        Rule("gemini-2.5", 1_048_576, reasoning = true),
        Rule("gemini-2.0", 1_048_576),
        Rule("gemini-1.5-pro", 2_097_152),
        Rule("gemini-1.5", 1_048_576),
        Rule("gemini", 1_048_576),
        Rule("deepseek-r1", 65_536, reasoning = true),
        Rule("deepseek-v3", 131_072),
        Rule("deepseek-chat", 131_072),
        Rule("deepseek", 131_072),
        Rule("qwen3", 131_072),
        Rule("qwen2.5", 131_072),
        Rule("qwq", 131_072, reasoning = true),
        Rule("kimi-k2", 262_144),
        Rule("glm-4.6", 204_800),
        Rule("glm-4.5", 131_072),
        Rule("llama-4-scout", 10_485_760),
        Rule("llama-4", 1_048_576),
        Rule("llama-3", 131_072),
        Rule("mistral-large", 131_072),
        Rule("grok-4", 262_144, reasoning = true),
        Rule("grok-3", 131_072),
        Rule("doubao", 262_144)
    )

    /** 整词匹配，避免 "o3" 命中 "audio3"、"o1" 命中 "mol1"。 */
    private fun hasWord(s: String, w: String): Boolean {
        var i = s.indexOf(w)
        while (i >= 0) {
            val before = if (i == 0) ' ' else s[i - 1]
            val afterIdx = i + w.length
            val after = if (afterIdx >= s.length) ' ' else s[afterIdx]
            if (!before.isLetterOrDigit() && !after.isLetterOrDigit()) return true
            i = s.indexOf(w, i + 1)
        }
        return false
    }

    private fun guessFromName(id: String): ModelMeta {
        val s = id.lowercase()
        val tokens = when {
            Regex("(^|[^0-9])(\\d{3})k([^0-9]|$)").containsMatchIn(s) ->
                Regex("(\\d{3})k").find(s)?.groupValues?.get(1)?.toIntOrNull()?.times(1000)
            Regex("(^|[^0-9])1m([^0-9]|$)").containsMatchIn(s) -> 1_000_000
            else -> null
        }
        if (tokens == null) return ModelMeta()
        return ModelMeta(contextTokens = tokens, ctxSource = CtxSource.GUESS)
    }

    /**
     * 离线查询：内置表 → 名字里的 k 数 → 未知。
     * 不联网，供 [com.airoleplay.app.AppViewModel.inferModel] 使用。
     */
    fun lookup(id: String): ModelMeta {
        val s = id.lowercase()
        for (r in RULES) {
            val hit = if (r.word) hasWord(s, r.match) else s.contains(r.match)
            if (hit) {
                return ModelMeta(
                    contextTokens = r.tokens,
                    ctxSource = CtxSource.BUILTIN,
                    reasoning = r.reasoning,
                    supportsEffort = r.effort,
                    efforts = if (r.effort) defaultEfforts() else emptyList(),
                    defaultEffort = if (r.effort) "auto" else null
                )
            }
        }
        return guessFromName(id)
    }

    /** 没有更精确信息时给的最小档位集合。 */
    fun defaultEfforts(): List<String> = listOf("low", "medium", "high")

    fun effortLabel(e: String): String = when (e) {
        "auto" -> "自动"
        "minimal" -> "极低"
        "low" -> "低"
        "medium" -> "中"
        "high" -> "高"
        "xhigh" -> "极高"
        else -> e
    }
}
