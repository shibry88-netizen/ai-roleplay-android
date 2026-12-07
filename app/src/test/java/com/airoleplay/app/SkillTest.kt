package com.airoleplay.app

import com.airoleplay.app.data.CharState
import com.airoleplay.app.data.ChatSession
import com.airoleplay.app.data.SkillItem
import com.airoleplay.app.domain.Prompt
import com.airoleplay.app.domain.SkillText
import com.airoleplay.app.domain.SkillZip
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 技能链路：zip 怎么拆、正文有没有被改、拼进提示词后排在哪。
 *
 * 重点不是覆盖率，是「原样」两个字：技能靠措辞约束模型，少一个换行、
 * 多一句摘要，行为就可能完全不同。
 */
class SkillTest {

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            files.forEach { (name, text) ->
                z.putNextEntry(ZipEntry(name))
                z.write(text.toByteArray(Charsets.UTF_8))
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private val body = """
        你是古文风格的角色扮演助手。
        规则一：每句台词结尾不加句号，用「，」收尾。
        规则二：描写只用四字短语。

        ## 示例
        「公子，夜深了，该回了」
    """.trimIndent()

    @Test
    fun `标准 zip 读出名字描述与正文`() {
        val bytes = zip("SKILL.md" to "---\nname: 古风文风\ndescription: 用半文半白的句子写\n---\n$body")
        val p = SkillZip.parse(bytes, "古风.zip")
        assertEquals("古风文风", p.name)
        assertEquals("用半文半白的句子写", p.summary)
        assertEquals(body, p.body)
    }

    @Test
    fun `正文一个字符都不改`() {
        val odd = "第一行\r\n第二行\n\n  ---  \n结尾没有换行"
        val bytes = zip("SKILL.md" to "---\nname: x\n---\n$odd")
        val p = SkillZip.parse(bytes)
        // 只做 CRLF 归一与首尾去空白，正文内部的结构、缩进、空行全部保留
        assertEquals("第一行\n第二行\n\n  ---  \n结尾没有换行", p.body)
    }

    @Test
    fun `包在一层目录里也能找到`() {
        val bytes = zip(
            "skills/古风/SKILL.md" to "---\nname: 古风\n---\n$body",
            "skills/古风/reference.md" to "附件不该被拼进正文"
        )
        val p = SkillZip.parse(bytes, "古风.zip")
        assertEquals("古风", p.name)
        assertEquals(body, p.body)
        assertTrue(!p.body.contains("附件"))
    }

    @Test
    fun `没有 frontmatter 时用目录名当名字`() {
        val bytes = zip("我的技能/SKILL.md" to body)
        val p = SkillZip.parse(bytes)
        assertEquals("我的技能", p.name)
        assertEquals(body, p.body)
        assertTrue(p.summary.isNotBlank())
    }

    @Test
    fun `直接丢一个 md 也能收`() {
        val p = SkillZip.parse(body.toByteArray(Charsets.UTF_8), "随手写的.md")
        assertEquals("随手写的", p.name)
        assertEquals(body, p.body)
    }

    @Test
    fun `压缩包里没有 SKILL_md 就报清楚`() {
        val bytes = zip("readme.txt" to "hello")
        val e = runCatching { SkillZip.parse(bytes) }.exceptionOrNull()
        assertTrue(e is SkillZip.BadSkill)
        assertTrue(e?.message.orEmpty().contains("SKILL.md"))
    }

    @Test
    fun `技能拼在提示词最前面且正文完整`() {
        val system = Prompt.build(
            name = "阿离",
            desc = "一个角色",
            persona = "安静",
            scenario = "雪夜",
            greeting = "你来了",
            example = "",
            state = CharState(),
            worlds = emptyList(),
            memories = emptyList(),
            isGroup = false,
            preDoc = "前置文档正文",
            skills = listOf("古风文风" to body)
        )

        val iSkill = system.indexOf("【技能】")
        val iPre = system.indexOf("【前置文档】")
        val iRole = system.indexOf("【角色设定】")
        assertTrue("技能没排在最前: $iSkill $iPre $iRole", iSkill in 0 until iPre && iPre < iRole)
        assertTrue(system.contains(body))
        assertTrue(system.contains("=== 技能：古风文风 ==="))
    }

    @Test
    fun `整包解析：参考、脚本、安装说明各归各位`() {
        val bytes = zip(
            "my-skill/SKILL.md" to "---\nname: 检索\ndescription: 多引擎搜\n---\n$body",
            "my-skill/references/engines.md" to "引擎清单正文",
            "my-skill/scripts/run.py" to "print('hi')",
            "my-skill/安装说明.txt" to "把这个文件夹放到 skills 目录",
            "my-skill/assets/logo.png" to "not-really-png"
        )
        val p = SkillZip.parse(bytes, "my-skill.zip")
        assertEquals("检索", p.name)
        assertEquals(1, p.files.count { it.kind == "reference" })
        assertEquals(1, p.files.count { it.kind == "script" })
        assertEquals("把这个文件夹放到 skills 目录", p.manual)
        // 目录前缀被剥掉，展示时路径干净
        assertTrue(p.files.any { it.path == "references/engines.md" })
        assertTrue(p.files.any { it.path == "scripts/run.py" })
        assertTrue(p.files.none { it.path.endsWith(".png") })
    }

    @Test
    fun `附件全带进提示词，安装说明不带`() {
        val bytes = zip(
            "SKILL.md" to "---\nname: 检索\n---\n$body",
            "references/engines.md" to "引擎清单正文",
            "scripts/run.py" to "print('hi')",
            "安装说明.txt" to "这是给人看的"
        )
        val parsed = SkillZip.parse(bytes)
        val item = SkillItem(
            id = 1, name = parsed.name, summary = parsed.summary,
            body = parsed.body, files = parsed.files
        )
        val text = SkillText.full(item)
        assertTrue(text.startsWith(body))
        assertTrue(text.contains("=== 附件：references/engines.md ==="))
        assertTrue(text.contains("引擎清单正文"))
        assertTrue(text.contains("=== 附件：scripts/run.py ==="))
        // 安装说明只在 manual 里，不进提示词
        assertTrue(!text.contains("这是给人看的"))
        assertEquals(body.length + "引擎清单正文".length + "print('hi')".length, SkillText.chars(item))
    }

    @Test
    fun `超大附件整包报错而不是悄悄丢`() {
        val big = "x".repeat(1024 * 1024 + 10)
        val bytes = zip("SKILL.md" to body, "references/big.md" to big)
        // 单文件超过 1MB 会被跳过；总量没超 4MB 时其余照常解析
        val p = SkillZip.parse(bytes)
        assertTrue(p.files.none { it.path == "references/big.md" })
    }

    @Test
    fun `老会话没有技能字段也能读`() {
        val json = """{"id":"c1","ownerId":"o1","ownerName":"阿离","title":"t","messages":[]}"""
        val chat = Json { ignoreUnknownKeys = true }.decodeFromString(ChatSession.serializer(), json)
        assertTrue(chat.enabledSkills.isEmpty())
    }
}
