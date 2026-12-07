package com.airoleplay.app.domain

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/**
 * 解析 Claude 标准 skill 包。
 *
 * 一个 skill 就是一个 zip，核心是里面的 `SKILL.md`：
 *
 * ```
 * ---
 * name: 古风文风
 * description: 用半文半白的句子写对话
 * ---
 * 正文……
 * ```
 *
 * 这里只做两件事：找到 SKILL.md、把 frontmatter 剥出来。**正文一个字符都不改**——
 * 技能是靠措辞约束模型的，改写等于换了一个技能。附件（scripts/references）不解析：
 * 客户端没有执行环境，塞进去只会白占上下文。
 */
object SkillZip {

    data class Parsed(val name: String, val summary: String, val body: String)

    class BadSkill(message: String) : Exception(message)

    private const val MAX_BYTES: Int = 4 * 1024 * 1024 // zip 本身最多 4 MB
    private const val MAX_BODY: Int = 200 * 1024 // 与后端 skillBodyMax 对齐

    /**
     * @param fileName 选中的文件名，用于「不是 zip 就当纯 markdown」的判断和名称回退
     */
    fun parse(bytes: ByteArray, fileName: String = "SKILL.md"): Parsed {
        if (bytes.isEmpty()) throw BadSkill("文件是空的")
        if (bytes.size > MAX_BYTES) throw BadSkill("压缩包超过 4 MB，技能文档不该这么大")

        val looksZip = bytes.size >= 4 &&
            bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        if (!looksZip) {
            // 也允许直接丢一个 .md：用户不一定每次都打包
            val text = decodeText(bytes)
            val (meta, body) = splitFrontmatter(text)
            return finish(meta, body, fileName.substringBeforeLast('.'))
        }

        val entry = findSkillMd(bytes) ?: throw BadSkill("压缩包里没有 SKILL.md")
        val text = decodeText(entry.second)
        val (meta, body) = splitFrontmatter(text)
        val fallback = entry.first.substringBeforeLast('/').substringAfterLast('/')
        return finish(meta, body, fallback.ifBlank { fileName.substringBeforeLast('.') })
    }

    /** 返回（路径, 内容）；同一包里多个 SKILL.md 时取层级最浅的。 */
    private fun findSkillMd(bytes: ByteArray): Pair<String, ByteArray>? {
        var best: Pair<String, ByteArray>? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                if (e.isDirectory) continue
                val name = e.name.replace('\\', '/')
                if (!name.substringAfterLast('/').equals("SKILL.md", ignoreCase = true)) continue
                if (best != null && name.count { it == '/' } >= best!!.first.count { it == '/' }) continue
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val n = zin.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_BODY) throw BadSkill("SKILL.md 超过 200 KB，模型装不下")
                    out.write(buf, 0, n)
                }
                best = name to out.toByteArray()
            }
        }
        return best
    }

    private fun decodeText(bytes: ByteArray): String {
        val s = String(bytes, Charsets.UTF_8)
        // BOM 会让第一行的 `---` 匹配不上，顺手剥掉
        return s.removePrefix("\uFEFF")
    }

    /**
     * 拆 frontmatter。第一行不是 `---` 就整篇都是正文。
     */
    private fun splitFrontmatter(text: String): Pair<Map<String, String>, String> {
        val norm = text.replace("\r\n", "\n").replace('\r', '\n')
        if (!norm.trimStart().startsWith("---")) return emptyMap<String, String>() to norm

        val lines = norm.lines()
        var start = 0
        while (start < lines.size && lines[start].isBlank()) start++
        if (start >= lines.size || lines[start].trim() != "---") return emptyMap<String, String>() to norm

        var end = -1
        for (i in start + 1 until lines.size) {
            val t = lines[i].trim()
            if (t == "---" || t == "...") {
                end = i
                break
            }
        }
        if (end < 0) return emptyMap<String, String>() to norm // 没闭合就当没有

        val meta = LinkedHashMap<String, String>()
        for (i in start + 1 until end) {
            val line = lines[i]
            if (line.isBlank() || line.trimStart().startsWith("#")) continue
            val k = line.substringBefore(':', "").trim()
            if (k.isEmpty()) continue
            val v = line.substringAfter(':', "").trim().trim('"', '\'')
            if (v.isNotEmpty()) meta[k.lowercase()] = v
        }
        val body = lines.drop(end + 1).joinToString("\n").trim()
        return meta to body
    }

    private fun finish(meta: Map<String, String>, body: String, fallbackName: String): Parsed {
        if (body.isBlank()) throw BadSkill("SKILL.md 正文是空的")
        if (body.toByteArray().size > MAX_BODY) throw BadSkill("正文超过 200 KB，模型装不下")

        val name = meta["name"]?.takeIf { it.isNotBlank() }?.take(60)
            ?: fallbackName.takeIf { it.isNotBlank() }?.take(60)
            ?: "未命名技能"

        val summary = meta["description"]?.takeIf { it.isNotBlank() }?.take(200)
            ?: body.lineSequence().firstOrNull { it.isNotBlank() }
                ?.removePrefix("#")?.trim()?.take(120)
                .orEmpty()

        return Parsed(name.trim(), summary.trim(), body)
    }
}
