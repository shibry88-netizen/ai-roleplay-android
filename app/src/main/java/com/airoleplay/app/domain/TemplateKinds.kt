package com.airoleplay.app.domain

import com.airoleplay.app.data.Character
import com.airoleplay.app.data.Gameplay
import com.airoleplay.app.net.TemplateItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** 双人模板的 payload：正好两个角色，导入后建成群聊。 */
@Serializable
data class DuoPayload(
    val duo: List<Character> = emptyList(),
    /** 两人之间的关系，导入后写进群聊简介，每轮都注入提示词。 */
    val relation: String = ""
)

/**
 * 玩法模板的 payload：一个主角角色 + 可选的其他登场角色 + 一段任务玩法。
 *
 * [character] 是主角（第一位）；[cast] 是循序渐进的玩法里后续登场的配角，
 * 老玩法与单角色玩法为空。角色总数 = 1 + cast.size，阶段里的 cast 按角色名引用。
 */
@Serializable
data class GameplayPayload(
    val character: Character? = null,
    val gameplay: Gameplay = Gameplay(),
    val cast: List<Character> = emptyList()
) {
    /** 完整的角色表（主角在前，配角在后），保持顺序。 */
    fun roster(): List<Character> = (listOfNotNull(character) + cast).filter { it.name.isNotBlank() }
}

/** 群聊模板的 payload：三个及以上角色 + 群聊简介。 */
@Serializable
data class GroupPayload(
    val members: List<Character> = emptyList(),
    val desc: String = ""
)

/**
 * 模板四种类型的唯一口径。
 *
 * 以前只有 single / duo，模板列表不分类，双人卡和单人卡混在一起，看起来像
 * 「双人模板多出好几个单人模板」。这里把 four kinds 固定下来，界面 tab、搜索结果、
 * 服务端过滤和上传表单都走同一套常量，避免各处字符串拼错。
 */
object TemplateKinds {
    const val SINGLE = "single"
    const val DUO = "duo"
    const val GAMEPLAY = "gameplay"
    const val GROUP = "group"

    val ALL = listOf(SINGLE, DUO, GAMEPLAY, GROUP)

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun normalize(raw: String): String {
        val k = raw.trim().lowercase()
        return if (k in ALL) k else SINGLE
    }

    fun label(kind: String): String = when (normalize(kind)) {
        DUO -> "双人"
        GAMEPLAY -> "玩法"
        GROUP -> "群聊"
        else -> "单人"
    }

    /**
     * 取模板的真实类型：优先信服务端 kind，但老数据可能把双人存成 single。
     * 列表接口不带 payload，所以服务端启动时也会按 payload 迁移一次；
     * 这里再兜一层，保证客户端拿到旧响应时也不会把双人混进单人。
     */
    fun kindOf(item: TemplateItem): String = kindOf(item.kind, item.payload)

    fun kindOf(rawKind: String, payload: String): String {
        val declared = rawKind.trim().lowercase()
        if (declared == DUO || declared == GAMEPLAY || declared == GROUP) return declared
        return inferFromPayload(payload) ?: SINGLE
    }

    /** 按 payload 形状判断类型；payload 为空或不像已知形状时返回 null。 */
    fun inferFromPayload(payload: String): String? {
        if (payload.isBlank()) return null
        val obj = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return null
        val duo = obj["duo"]
        if (duo is JsonArray && duo.size == 2) return DUO
        val members = obj["members"]
        if (members is JsonArray && members.size >= 3) return GROUP
        if (obj["character"] is JsonObject && obj["gameplay"] is JsonObject) return GAMEPLAY
        return null
    }
}
