package com.airoleplay.app.data

import android.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 全量备份：把「境」在这台手机上的全部数据打成一个 JSON。
 *
 * 用户不敢在软件里投入长期剧情，最大的原因是「带不走」——换手机、清数据、卸载，
 * 几十轮对话就没了。导出/导入是唯一能真正解决这件事的功能。
 *
 * 三个刻意的取舍：
 *  - 头像内嵌成 base64（每个上限 2 MB）。不内嵌的话导入后所有头像都会变成空白，
 *    而头像往往是用户对角色的第一印象；
 *  - 生成的画面不带。那是几十张 1440px 的 JPEG，塞进 JSON 会到几十 MB，
 *    备份就不再是「随手能存」的东西了。带不走的画面消息降级成一行文字说明；
 *  - 密钥默认不含。备份文件会被用户随手丢进网盘或聊天窗口，
 *    默认带上 API Key 等于替用户泄漏。
 */
@Serializable
data class BackupFile(
    /**
     * 固定写死，导入时用它判断这是不是「境」的备份。
     *
     * 刻意不给默认值：别的 JSON（哪怕只有一个 `{}`）缺少这个字段就解析失败，
     * 不会被当成「一份空备份」导进来把本机数据清空。
     */
    val app: String,
    /** 备份格式版本。以后加字段时递增，老备份照样能读。 */
    val format: Int,
    val exportedAt: Long = 0L,
    val appVersion: String = "",
    /** 备份里是否带着密钥。导入方据此决定要不要提示用户。 */
    val withSecrets: Boolean = false,
    /** 同样必填：没有数据的「备份」不该被当成合法的空档。 */
    val data: AppData,
    val config: ApiConfig = ApiConfig(),
    val imageConfig: ImageConfig = ImageConfig(),
    val summaryConfig: SummaryConfig = SummaryConfig(),
    val profile: PlayerProfile = PlayerProfile(),
    /** 前置文档正文与文件名。它存在独立文件里，不在 [AppData] 里。 */
    val preDoc: String = "",
    val preDocName: String = "",
    val skills: List<SkillItem> = emptyList(),
    /** 角色 id → 头像的 base64。 */
    val avatars: Map<String, String> = emptyMap()
)

/** 导入后给用户看的一句话：「恢复了多少东西」。 */
data class BackupReport(
    val characters: Int,
    val saves: Int,
    val chats: Int,
    val messages: Int,
    val memories: Int,
    val pinned: Int,
    val withSecrets: Boolean
) {
    fun describe(): String =
        "角色 $characters 个 · 存档 $saves 份 · 对话 $chats 段（$messages 条消息）· 记忆 $memories 条" +
            if (pinned > 0) "（其中 $pinned 条钉住）" else ""
}

object Backup {

    const val APP_TAG = "jing"
    const val FORMAT = 1

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    fun encode(b: BackupFile): String = json.encodeToString(BackupFile.serializer(), b)

    /** 认得出、读得动才返回；否则 null，让上层提示「这不是境的备份」。 */
    fun parse(text: String): BackupFile? = runCatching {
        val b = json.decodeFromString(BackupFile.serializer(), text)
        if (b.app != APP_TAG) null else b
    }.getOrNull()

    /**
     * 抹掉密钥。导出前调用，除非用户明确勾了「连密钥一起导出」。
     *
     * 四处都要抹：对话、生图、核心记忆重写、本地出图的翻译模型。
     * 只抹对话那一处是最容易犯的错 —— 生图密钥同样是钱。
     */
    fun scrubSecrets(
        cfg: ApiConfig,
        image: ImageConfig,
        summary: SummaryConfig
    ): Triple<ApiConfig, ImageConfig, SummaryConfig> = Triple(
        cfg.copy(key = ""),
        image.copy(key = "", localTranslateKey = ""),
        summary.copy(key = "")
    )

    /**
     * 备份里不能带走的东西在这里降级：画面消息变成一行说明。
     *
     * [AppData] 里消息的 [ChatMessage.image] 是本机文件路径，换设备后文件不存在，
     * 界面会渲染成一个空白框 —— 比没有更糟。直接置空，文本保留当时那句话。
     */
    fun stripImages(d: AppData): AppData {
        val chats = d.chats.map { c ->
            if (c.messages.none { it.image != null }) c
            else c.copy(messages = c.messages.map { m ->
                if (m.image == null) m
                else m.copy(
                    image = null,
                    text = m.text.ifBlank { "（这一帧画面没有随备份导出）" }
                )
            })
        }
        return if (chats == d.chats) d else d.copy(chats = chats)
    }

    /** 读出头像字节。超过 2 MB 的不要 —— 那多半是用户塞进来的原图。 */
    fun readAvatar(path: String?): ByteArray? {
        if (path.isNullOrBlank()) return null
        val f = File(path)
        if (!f.exists() || f.length() !in 1..(2L * 1024 * 1024)) return null
        return runCatching { f.readBytes() }.getOrNull()
    }

    fun toBase64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    fun fromBase64(s: String): ByteArray? =
        runCatching { Base64.decode(s, Base64.NO_WRAP) }.getOrNull()?.takeIf { it.isNotEmpty() }
}
