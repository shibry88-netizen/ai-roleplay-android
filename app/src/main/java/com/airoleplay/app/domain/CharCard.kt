package com.airoleplay.app.domain

import com.airoleplay.app.data.Character
import com.airoleplay.app.data.LoreEntry
import com.airoleplay.app.data.World
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.zip.CRC32

/**
 * SillyTavern / Character Card V1 / V2 / V3 角色卡导入导出。
 *
 * 格式参考公开规范（character-card-spec-v2）：
 *  - JSON：V1 扁平对象；V2/V3 外层 { spec, spec_version, data: {...} }；
 *  - PNG：在 IEND 前写 tEXt chunk，关键字 `chara` 放 V2、`ccv3` 放 V3，
 *    内容都是 base64(UTF-8 JSON)。读取时 ccv3 优先，其次 chara。
 *
 * 映射：description→desc，personality→persona，scenario→scenario，
 * first_mes→greeting，alternate_greetings→altGreetings，mes_example→example，
 * system_prompt / post_history_instructions→supplement（本应用最高优先级的角色补充），
 * character_book→一本新世界书的条目（挂在角色 worldRefs 上）。
 * 导入时按规范把 {{char}} / {{user}} 做一次替换，不保留运行时宏。
 */
object CharCard {

    data class ImportResult(
        val character: Character,
        val world: World? = null,
        val avatarPng: ByteArray? = null
    )

    private const val MAX_ENTRIES = 200

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val charMacro = Regex("""\{\{\s*char\s*\}\}""", RegexOption.IGNORE_CASE)
    private val userMacro = Regex("""\{\{\s*user\s*\}\}""", RegexOption.IGNORE_CASE)

    fun macros(text: String, charName: String, userName: String): String =
        text.replace(charMacro, charName).replace(userMacro, userName.ifBlank { "你" })

    // ---------------- 导入 ----------------

    /**
     * 从任意角色卡文件导入。自动识别 PNG 与 JSON；认不出来返回 null。
     */
    fun parse(bytes: ByteArray, charId: String, userName: String = "你"): ImportResult? {
        val png = isPng(bytes)
        val text = if (png) {
            val chunks = readPngText(bytes)
            val raw = chunks["ccv3"] ?: chunks["chara"] ?: return null
            decodeBase64(raw) ?: return null
        } else {
            bytes.toString(Charsets.UTF_8).trim().removePrefix("\uFEFF")
        }
        val parsed = parseJson(text, charId, userName) ?: return null
        return if (png) parsed.copy(avatarPng = bytes) else parsed
    }

    fun parseJson(text: String, charId: String, userName: String = "你"): ImportResult? {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        // V2/V3 把字段包在 data 里；V1 直接平铺在根对象。有些坏卡只有 data 没有 spec，也兼容。
        val data: JsonObject = (root["data"] as? JsonObject) ?: root
        val spec = str(root, "spec")
        val isWrapped = root["data"] is JsonObject && (spec.startsWith("chara_card") || spec == "chara_card_v3")
        val nameRaw = str(data, "name").ifBlank { if (isWrapped) "" else str(root, "name") }.trim()
        if (nameRaw.isBlank() && str(data, "description").isBlank() && str(data, "first_mes").isBlank()) return null
        val name = nameRaw.ifBlank { "未命名角色" }
        val user = userName.ifBlank { "你" }

        val description = macros(str(data, "description"), name, user)
        val personality = macros(str(data, "personality"), name, user)
        val scenario = macros(str(data, "scenario"), name, user)
        val firstMes = macros(str(data, "first_mes"), name, user)
        val alternate = strArray(data["alternate_greetings"])
            .map { macros(it, name, user).trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val example = macros(str(data, "mes_example"), name, user)
        val supplement = buildSupplement(data, name, user)
        val tags = strArray(data["tags"]).map { it.trim() }.filter { it.isNotEmpty() }
        val notes = str(data, "creator_notes").trim()

        val book = data["character_book"] as? JsonObject
        val world = book?.let { parseBook(it, name, user) }

        val character = Character(
            id = charId,
            name = name.take(40),
            tagline = (tags.take(3).joinToString(" · ").ifBlank { notes.lineSequence().firstOrNull().orEmpty().trim() }).take(60),
            desc = description,
            persona = personality,
            scenario = scenario,
            greeting = firstMes,
            altGreetings = alternate,
            example = example,
            supplement = supplement,
            worldRefs = listOfNotNull(world?.id)
        )
        return ImportResult(character = character, world = world)
    }

    private fun buildSupplement(data: JsonObject, name: String, user: String): String {
        val sys = macros(str(data, "system_prompt"), name, user)
            .replace("{{original}}", "", ignoreCase = true).trim()
        val post = macros(str(data, "post_history_instructions"), name, user)
            .replace("{{original}}", "", ignoreCase = true).trim()
        return when {
            sys.isNotBlank() && post.isNotBlank() ->
                "【角色卡指令】\n$sys\n\n【角色卡后置指令】\n$post"
            // 只有一个字段时原样保留：导出会把 supplement 写回 post_history_instructions，
            // 加标题会让同一张卡导入导出再导入多出一层标题。
            sys.isNotBlank() -> sys
            post.isNotBlank() -> post
            else -> ""
        }
    }

    private fun parseBook(book: JsonObject, charName: String, userName: String): World? {
        val rawEntries = (book["entries"] as? JsonArray)?.mapNotNull { el ->
            runCatching { el.jsonObject }.getOrNull()
        }.orEmpty()
        val entries = rawEntries.take(MAX_ENTRIES).mapNotNull { e ->
            val content = macros(str(e, "content"), charName, userName).trim()
            if (content.isBlank()) return@mapNotNull null
            val keys = strArray(e["keys"]).map { macros(it, charName, userName).trim() }.filter { it.isNotEmpty() }.distinct()
            val secondary = strArray(e["secondary_keys"])
                .map { macros(it, charName, userName).trim() }.filter { it.isNotEmpty() }.distinct()
            val label = str(e, "name").ifBlank { str(e, "comment") }.trim()
            LoreEntry(
                id = "l_" + UUID.randomUUID().toString().replace("-", "").take(10),
                name = label.take(60),
                keys = keys.take(20),
                secondaryKeys = secondary.take(20),
                selective = bool(e, "selective"),
                constant = bool(e, "constant"),
                content = content.take(4000),
                order = int(e, "insertion_order").takeIf { it != 0 } ?: int(e, "order").takeIf { it != 0 } ?: 100,
                enabled = if (e.containsKey("enabled")) bool(e, "enabled") else true,
                comment = str(e, "comment").trim().take(200)
            )
        }
        if (entries.isEmpty()) return null
        val bookName = str(book, "name").trim().ifBlank { "$charName 的世界书" }
        return World(
            id = "w_" + UUID.randomUUID().toString().replace("-", "").take(10),
            name = bookName.take(40),
            emoji = "📖",
            desc = str(book, "description").trim().ifBlank { "从角色卡导入的世界书" }.take(80),
            entries = entries,
            custom = true,
            createdAt = System.currentTimeMillis()
        )
    }

    // ---------------- 导出 ----------------

    /** 导出成 V2 JSON（社区兼容性最好；所有 V3 字段仍作为同名字段保留）。 */
    fun exportV2Json(c: Character, worlds: List<World>): String {
        val root = buildJsonObject {
            put("spec", "chara_card_v2")
            put("spec_version", "2.0")
            put("data", buildData(c, worlds))
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    /** V3 只比 V2 多 spec/spec_version 和少量可选字段；data 结构相同。 */
    fun exportV3Json(c: Character, worlds: List<World>): String {
        val root = buildJsonObject {
            put("spec", "chara_card_v3")
            put("spec_version", "3.0")
            put("data", buildData(c, worlds))
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    private fun buildData(c: Character, worlds: List<World>): JsonObject = buildJsonObject {
        put("name", c.name)
        put("description", c.desc)
        put("personality", c.persona)
        put("scenario", c.scenario)
        put("first_mes", c.greeting)
        put("mes_example", c.example)
        put("creator_notes", if (c.tagline.isBlank()) "" else c.tagline)
        // 本应用的 supplement 是「最后注入、优先级最高」的补充，对应卡里的后置指令。
        put("system_prompt", "")
        put("post_history_instructions", c.supplement)
        put("alternate_greetings", buildJsonArray {
            c.altGreetings.forEach { add(JsonPrimitive(it)) }
        })
        put("tags", buildJsonArray {
            c.tagline.split("·").map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(JsonPrimitive(it)) }
        })
        put("creator", "")
        put("character_version", "")
        put("extensions", buildJsonObject {})
        val entries = worlds.flatMap { it.entries }.filter { it.enabled }
        if (entries.isNotEmpty()) {
            put("character_book", buildJsonObject {
                put("name", if (worlds.size == 1) worlds[0].name else "${c.name} 的世界书")
                put("description", worlds.joinToString(" / ") { it.name })
                put("scan_depth", 4)
                put("token_budget", 600)
                put("recursive_scanning", false)
                put("extensions", buildJsonObject {})
                put("entries", buildJsonArray {
                    entries.forEach { e ->
                        add(buildJsonObject {
                            put("keys", buildJsonArray { e.keys.forEach { add(JsonPrimitive(it)) } })
                            put("content", e.content)
                            put("extensions", buildJsonObject {})
                            put("enabled", e.enabled)
                            put("insertion_order", e.order)
                            put("case_sensitive", false)
                            put("name", e.name)
                            put("priority", e.order)
                            put("id", e.id)
                            put("comment", e.comment)
                            put("selective", e.selective)
                            put("secondary_keys", buildJsonArray { e.secondaryKeys.forEach { add(JsonPrimitive(it)) } })
                            put("constant", e.constant)
                            put("position", "after_char")
                        })
                    }
                })
            })
        }
    }

    // ---------------- PNG tEXt ----------------

    fun isPng(bytes: ByteArray): Boolean {
        val sig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        if (bytes.size < 8) return false
        for (i in sig.indices) if (bytes[i] != sig[i]) return false
        return true
    }

    /** 读取 PNG 里所有 tEXt / iTXt 文本块，key 为关键字。 */
    fun readPngText(bytes: ByteArray): Map<String, String> {
        val out = mutableMapOf<String, String>()
        if (!isPng(bytes)) return out
        var off = 8
        while (off + 12 <= bytes.size) {
            val len = readInt(bytes, off)
            if (len < 0 || len > bytes.size - off - 12) break
            val type = String(bytes, off + 4, 4, Charsets.ISO_8859_1)
            val dataStart = off + 8
            if (type == "tEXt") {
                val data = bytes.copyOfRange(dataStart, dataStart + len)
                val z = data.indexOf(0.toByte())
                if (z > 0) {
                    val key = String(data, 0, z, Charsets.ISO_8859_1)
                    val value = String(data, z + 1, data.size - z - 1, Charsets.ISO_8859_1)
                    out[key] = value
                }
            } else if (type == "iTXt") {
                // keyword \0 compFlag compMethod language \0 translated \0 text
                val data = bytes.copyOfRange(dataStart, dataStart + len)
                val z = data.indexOf(0.toByte())
                if (z > 0 && z + 2 < data.size) {
                    val key = String(data, 0, z, Charsets.ISO_8859_1)
                    val comp = data[z + 1].toInt() and 0xFF
                    if (comp == 0) {
                        var p = z + 3
                        val langEnd = nextZero(data, p)
                        p = if (langEnd < 0) data.size else langEnd + 1
                        val transEnd = nextZero(data, p)
                        p = if (transEnd < 0) data.size else transEnd + 1
                        if (p <= data.size) {
                            out[key] = String(data, p, data.size - p, Charsets.UTF_8)
                        }
                    }
                }
            }
            off += 12 + len
            if (type == "IEND") break
        }
        return out
    }

    private fun nextZero(data: ByteArray, from: Int): Int {
        var i = from
        while (i < data.size) {
            if (data[i] == 0.toByte()) return i
            i++
        }
        return -1
    }

    /**
     * 往 PNG 里写入 `chara`（V2）与 `ccv3`（V3）两个 tEXt 块。
     * 先删掉原图里同名的块，避免留下旧数据；不是 PNG 返回 null。
     */
    fun embedPng(png: ByteArray, v2Json: String, v3Json: String): ByteArray? {
        if (!isPng(png)) return null
        val out = ByteArrayOutputStream()
        out.write(png, 0, 8)
        var off = 8
        var foundEnd = false
        while (off + 12 <= png.size) {
            val len = readInt(png, off)
            if (len < 0 || len > png.size - off - 12) return null
            val type = String(png, off + 4, 4, Charsets.ISO_8859_1)
            val chunkEnd = off + 12 + len
            if (type == "IEND") {
                out.write(png, off, chunkEnd - off)
                foundEnd = true
                break
            }
            if (type != "tEXt") {
                out.write(png, off, chunkEnd - off)
            } else {
                val data = png.copyOfRange(off + 8, off + 8 + len)
                val z = data.indexOf(0.toByte())
                val key = if (z > 0) String(data, 0, z, Charsets.ISO_8859_1) else ""
                if (key != "chara" && key != "ccv3") out.write(png, off, chunkEnd - off)
            }
            off = chunkEnd
        }
        if (!foundEnd) return null
        // IEND 已经写了，必须把两个文本块插在它前面：重新拼一次更直接。
        val prefix = out.toByteArray()
        val body = ByteArrayOutputStream()
        body.write(prefix, 0, prefix.size - 12)
        body.write(textChunk("chara", Base64.getEncoder().encodeToString(v2Json.toByteArray(Charsets.UTF_8))))
        body.write(textChunk("ccv3", Base64.getEncoder().encodeToString(v3Json.toByteArray(Charsets.UTF_8))))
        body.write(prefix, prefix.size - 12, 12)
        return body.toByteArray()
    }

    private fun textChunk(keyword: String, text: String): ByteArray {
        val data = ByteArrayOutputStream()
        data.write(keyword.toByteArray(Charsets.ISO_8859_1))
        data.write(0)
        data.write(text.toByteArray(Charsets.ISO_8859_1))
        return chunk("tEXt", data.toByteArray())
    }

    private fun chunk(type: String, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        writeInt(out, data.size)
        val typeBytes = type.toByteArray(Charsets.ISO_8859_1)
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32()
        crc.update(typeBytes)
        crc.update(data)
        writeInt(out, crc.value.toInt())
        return out.toByteArray()
    }

    private fun readInt(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    private fun writeInt(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 24) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun decodeBase64(raw: String): String? {
        val clean = raw.filterNot { it.isWhitespace() }
        if (clean.isEmpty()) return null
        val bytes = runCatching { Base64.getDecoder().decode(clean) }.getOrNull()
            ?: runCatching { Base64.getMimeDecoder().decode(clean) }.getOrNull()
            ?: return null
        return bytes.toString(Charsets.UTF_8).trim().removePrefix("\uFEFF")
    }

    // ---------------- JSON 小工具 ----------------

    private fun str(o: JsonObject, key: String): String {
        val el: JsonElement? = o[key]
        if (el == null) return ""
        return runCatching {
            when (el) {
                is JsonPrimitive -> el.contentOrNull.orEmpty()
                else -> ""
            }
        }.getOrDefault("")
    }

    private fun bool(o: JsonObject, key: String): Boolean =
        runCatching { (o[key] as? JsonPrimitive)?.booleanOrNull }.getOrNull() ?: false

    private fun int(o: JsonObject, key: String): Int =
        runCatching { (o[key] as? JsonPrimitive)?.intOrNull }.getOrNull() ?: 0

    private fun strArray(el: JsonElement?): List<String> {
        val arr = el as? JsonArray ?: return emptyList()
        return arr.mapNotNull { item ->
            runCatching { item.jsonPrimitive.contentOrNull }.getOrNull()
        }
    }
}
