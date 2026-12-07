package com.airoleplay.app.domain

import com.airoleplay.app.data.SkillFile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/**
 * 解析 Claude 标准 skill 包。
 *
 * 一个 skill 是一个目录（打成 zip）：
 *
 * ```
 * my-skill/
 *   SKILL.md          ← 入口：frontmatter + 正文
 *   references/xx.md  ← 参考文档，启用后全文拼进提示词
 *   scripts/xx.py     ← 脚本源码，能看不能跑（客户端没有执行环境）
 *   安装说明.txt       ← 给人看的，不进提示词
 * ```
 *
 * 两条硬规矩：
 *
 *  1. **正文原样**。只剥 frontmatter，不改写、不摘要、不截断。
 *  2. **附件全带**。用户明确要求「全部带上」——references 与 scripts 的文本都拼进
 *     提示词，由客户端的字数提示去警告上下文压力，代码不做静默裁剪。
 */
object SkillZip {

    data class Parsed(
        val name: String,
        val summary: String,
        val body: String,
        /** 正文之外的文本附件（不含安装说明） */
        val files: List<SkillFile> = emptyList(),
        /** 安装说明，只在 App 里展示 */
        val manual: String = ""
    ) {
        /** 会被塞进提示词的总字数。 */
        val chars: Int get() = body.length + files.sumOf { it.text.length }
    }

    class BadSkill(message: String) : Exception(message)

    private const val MAX_ZIP: Int = 16 * 1024 * 1024 // zip 本身最多 16 MB
    private const val MAX_TOTAL: Int = 4 * 1024 * 1024 // 所有文本合计，与后端 skillBodyMax 对齐
    private const val MAX_FILE: Int = 1024 * 1024 // 单个附件 1 MB

    /** 按扩展名判断是否值得读：图片、模型权重、压缩包一律跳过。 */
    private val textExt = setOf(
        "md", "markdown", "txt", "json", "jsonl", "yaml", "yml", "csv", "tsv",
        "toml", "ini", "conf", "cfg", "env", "py", "sh", "bash", "zsh", "js", "mjs",
        "ts", "kt", "kts", "java", "go", "rs", "rb", "php", "sql", "html", "css",
        "xml", "svg"
    )

    /**
     * @param fileName 选中的文件名，用于「不是 zip 就当纯 markdown」的判断和名称回退
     */
    fun parse(bytes: ByteArray, fileName: String = "SKILL.md"): Parsed {
        if (bytes.isEmpty()) throw BadSkill("文件是空的")
        if (bytes.size > MAX_ZIP) throw BadSkill("压缩包超过 16 MB")

        val looksZip = bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        if (!looksZip) {
            // 允许直接丢一个 .md：整篇就是正文，没有附件
            val (meta, body) = splitFrontmatter(decodeText(bytes))
            return finish(meta, body, fileName.substringBeforeLast('.'), emptyList(), "")
        }

        val texts = readTexts(bytes)
        if (texts.isEmpty()) throw BadSkill("压缩包里没有文本文件")

        // 多个 SKILL.md 取层级最浅的那个；同层取路径短的
        val skillPath = texts.keys
            .filter { it.substringAfterLast('/').equals("SKILL.md", ignoreCase = true) }
            .minWithOrNull(compareBy({ it.count { c -> c == '/' } }, { it.length }))
            ?: throw BadSkill("压缩包里没有 SKILL.md")

        val (meta, body) = splitFrontmatter(texts.getValue(skillPath))
        val dir = skillPath.substringBeforeLast('/', "")
        val rest = texts.filterKeys { it != skillPath }.toMutableMap()

        var manual = ""
        val manualPath = rest.keys.firstOrNull { isManual(it) }
        if (manualPath != null) {
            manual = rest.remove(manualPath).orEmpty()
        }

        val files = rest.entries
            .sortedWith(compareBy({ kindOf(it.key) }, { it.key }))
            .map { (path, text) ->
                SkillFile(
                    path = if (dir.isNotEmpty() && path.startsWith("$dir/")) path.removePrefix("$dir/") else path,
                    text = text,
                    kind = kindOf(path)
                )
            }

        val fallback = dir.substringAfterLast('/').ifBlank {
            fileName.substringBeforeLast('.').ifBlank { "未命名技能" }
        }
        return finish(meta, body, fallback, files, manual)
    }

    // ---------- 读包 ----------

    private fun readTexts(bytes: ByteArray): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var total = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                if (e.isDirectory) continue
                val path = e.name.replace('\\', '/').trimStart('/')
                if (path.isEmpty() || path.contains("..")) continue
                if (!isTextPath(path)) continue
                val data = readAtMost(zin, MAX_FILE)
                if (data.isEmpty()) continue
                if (total + data.size > MAX_TOTAL) {
                    throw BadSkill("技能包文本超过 4 MB，模型装不下")
                }
                total += data.size
                val text = decodeText(data)
                if (text.isBlank()) continue
                out[path] = text
            }
        }
        return out
    }

    /** 读满一个 entry；超过 limit 直接放弃这个文件（返回空）而不是截断。 */
    private fun readAtMost(zin: ZipInputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = zin.read(buf)
            if (n <= 0) break
            total += n
            if (total > limit) {
                // 必须把当前 entry 读完，否则 nextEntry 会错位
                while (zin.read(buf) > 0) { /* drain */ }
                return ByteArray(0)
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun isTextPath(path: String): Boolean {
        val name = path.substringAfterLast('/').lowercase()
        if (name == "skill.md") return true
        if (name == "dockerfile" || name == "makefile") return true
        val ext = name.substringAfterLast('.', "")
        return ext in textExt
    }

    private fun isManual(path: String): Boolean {
        val name = path.substringAfterLast('/').lowercase()
        return name.contains("安装说明") || name.contains("使用说明") ||
            name.startsWith("install") || name == "readme.md"
    }

    private fun kindOf(path: String): String {
        val name = path.substringAfterLast('/').lowercase()
        val ext = name.substringAfterLast('.', "")
        return when {
            ext in setOf("py", "sh", "bash", "zsh", "js", "ts", "kt", "java", "go", "rs", "rb", "php") -> "script"
            else -> "reference"
        }
    }

    private fun decodeText(bytes: ByteArray): String {
        // 含 NUL 的按二进制处理：模型读不了，塞进去也是垃圾
        if (bytes.any { it == 0.toByte() }) return ""
        return String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
    }

    // ---------- frontmatter ----------

    private fun splitFrontmatter(text: String): Pair<Map<String, String>, String> {
        val norm = text.replace("\r\n", "\n").replace('\r', '\n')
        if (!norm.trimStart().startsWith("---")) return emptyMap<String, String>() to norm.trim()

        val lines = norm.lines()
        var start = 0
        while (start < lines.size && lines[start].isBlank()) start++
        if (start >= lines.size || lines[start].trim() != "---") return emptyMap<String, String>() to norm.trim()

        var end = -1
        for (i in start + 1 until lines.size) {
            val t = lines[i].trim()
            if (t == "---" || t == "...") {
                end = i
                break
            }
        }
        if (end < 0) return emptyMap<String, String>() to norm.trim()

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

    private fun finish(
        meta: Map<String, String>,
        body: String,
        fallbackName: String,
        files: List<SkillFile>,
        manual: String
    ): Parsed {
        if (body.isBlank()) throw BadSkill("SKILL.md 正文是空的")

        val name = meta["name"]?.takeIf { it.isNotBlank() }?.take(60)
            ?: fallbackName.takeIf { it.isNotBlank() }?.take(60)
            ?: "未命名技能"

        val summary = meta["description"]?.takeIf { it.isNotBlank() }?.take(200)
            ?: body.lineSequence().firstOrNull { it.isNotBlank() }
                ?.removePrefix("#")?.trim()?.take(120)
                .orEmpty()

        return Parsed(name.trim(), summary.trim(), body, files, manual)
    }
}
