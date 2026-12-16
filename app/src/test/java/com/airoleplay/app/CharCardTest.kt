package com.airoleplay.app

import com.airoleplay.app.data.Character
import com.airoleplay.app.data.LoreEntry
import com.airoleplay.app.data.World
import com.airoleplay.app.domain.CharCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32

class CharCardTest {

    @Test
    fun parseV2JsonMapsFieldsMacrosAndBook() {
        val json = """
        {
          "spec": "chara_card_v2",
          "spec_version": "2.0",
          "data": {
            "name": "莉薇娅",
            "description": "{{char}} 是引航员，{{user}} 的旧识。",
            "personality": "冷静克制",
            "scenario": "雾港码头",
            "first_mes": "「{{user}}，你迟到了。」",
            "alternate_greetings": ["第二条开场", "  ", "第三条开场"],
            "mes_example": "{{user}}：走吧\n{{char}}：嗯。",
            "system_prompt": "不要替玩家说话。",
            "post_history_instructions": "保持短句。",
            "tags": ["蒸汽朋克", "引航员"],
            "character_book": {
              "name": "雾港设定",
              "description": "港口与灯塔",
              "entries": [
                {
                  "keys": ["灯塔", "旧码头"],
                  "secondary_keys": ["雾"],
                  "selective": true,
                  "constant": false,
                  "content": "{{char}} 曾在灯塔下等过 {{user}}。",
                  "insertion_order": 250,
                  "enabled": true,
                  "name": "旧灯塔",
                  "comment": "夜间场景"
                },
                {
                  "keys": [],
                  "constant": true,
                  "content": "雾里有东西会模仿人声。",
                  "insertion_order": 10,
                  "enabled": true
                }
              ]
            }
          }
        }
        """.trimIndent()
        val res = CharCard.parseJson(json, "c_test", "阿澈")
        assertNotNull(res)
        val c = res!!.character
        assertEquals("莉薇娅", c.name)
        assertEquals("莉薇娅 是引航员，阿澈 的旧识。", c.desc)
        assertEquals("冷静克制", c.persona)
        assertEquals("雾港码头", c.scenario)
        assertEquals("「阿澈，你迟到了。」", c.greeting)
        assertEquals(listOf("第二条开场", "第三条开场"), c.altGreetings)
        assertEquals("阿澈：走吧\n莉薇娅：嗯。", c.example)
        assertTrue(c.supplement.contains("不要替玩家说话"))
        assertTrue(c.supplement.contains("保持短句"))
        assertEquals("蒸汽朋克 · 引航员", c.tagline)
        val w = res.world!!
        assertEquals("雾港设定", w.name)
        assertEquals(2, w.entries.size)
        assertEquals(listOf("c_test"), c.worldRefs)
        val first = w.entries.first { it.keys.isNotEmpty() }
        assertEquals("莉薇娅 曾在灯塔下等过 阿澈。", first.content)
        assertEquals(listOf("灯塔", "旧码头"), first.keys)
        assertEquals(listOf("雾"), first.secondaryKeys)
        assertTrue(first.selective)
        assertEquals(250, first.order)
        assertEquals("旧灯塔", first.name)
        assertTrue(w.entries.any { it.constant })
    }

    @Test
    fun parseV1FlatJson() {
        val v1 = """{"name":"旧卡","description":"描述","personality":"安静","scenario":"房间","first_mes":"你好","mes_example":"她：嗯"}"""
        val res = CharCard.parseJson(v1, "c_v1")
        assertNotNull(res)
        assertEquals("旧卡", res!!.character.name)
        assertEquals("描述", res.character.desc)
        assertNull(res.world)
    }

    @Test
    fun rejectsGarbage() {
        assertNull(CharCard.parse("not json".toByteArray(), "c_x"))
        assertNull(CharCard.parse(byteArrayOf(1, 2, 3), "c_x"))
    }

    @Test
    fun pngEmbedAndReadRoundTrip() {
        val c = Character(
            id = "c_png",
            name = "沈夜",
            desc = "夜班医生",
            persona = "寡言",
            greeting = "还没睡？",
            altGreetings = listOf("又熬夜了。"),
            supplement = "说话不超过两句。"
        )
        val world = World(
            id = "w_png", name = "医院",
            entries = listOf(LoreEntry(id = "l1", name = "值班室", keys = listOf("值班"), content = "灯常年亮着。", order = 120))
        )
        val v2 = CharCard.exportV2Json(c, listOf(world))
        val v3 = CharCard.exportV3Json(c, listOf(world))
        // 最小 PNG：8 字节签名 + IEND 块，足够验证 chunk 读写
        val png = minimalPng()
        val embedded = CharCard.embedPng(png, v2, v3)
        assertNotNull(embedded)
        val chunks = CharCard.readPngText(embedded!!)
        assertTrue(chunks.containsKey("chara"))
        assertTrue(chunks.containsKey("ccv3"))
        val parsed = CharCard.parse(embedded, "c_png")
        assertNotNull(parsed)
        val out = parsed!!.character
        assertEquals("沈夜", out.name)
        assertEquals("夜班医生", out.desc)
        assertEquals("寡言", out.persona)
        assertEquals("还没睡？", out.greeting)
        assertEquals(listOf("又熬夜了。"), out.altGreetings)
        assertEquals("说话不超过两句。", out.supplement)
        assertNotNull(parsed.avatarPng)
        val book = parsed.world!!
        assertEquals(1, book.entries.size)
        assertEquals("值班", book.entries[0].keys.first())
        assertEquals("灯常年亮着。", book.entries[0].content)
    }

    private fun minimalPng(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val type = "IEND".toByteArray(Charsets.ISO_8859_1)
        out.write(byteArrayOf(0, 0, 0, 0))
        out.write(type)
        val crc = CRC32().apply { update(type) }
        val v = crc.value.toInt()
        out.write(byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte()))
        return out.toByteArray()
    }
}
