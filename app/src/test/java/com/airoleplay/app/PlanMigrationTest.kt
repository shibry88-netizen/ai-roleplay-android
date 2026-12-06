package com.airoleplay.app

import com.airoleplay.app.data.SaveSlot
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 加 day / plans 之前的存档还要能读。
 *
 * 存档是整份 JSON 存本地的，老用户不会重装。新字段全部带默认值，
 * 缺字段必须落到默认值而不是抛异常。
 */
class PlanMigrationTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun oldSaveWithoutDayAndPlansStillLoads() {
        val old = """{"id":"s1","ownerId":"c_livia","title":"旧存档","state":{"m":50}}"""
        val save = json.decodeFromString<SaveSlot>(old)

        assertEquals(1, save.day)
        assertTrue(save.plans.isEmpty())
        assertEquals(50, save.state.m)
    }

    @Test
    fun planRoundTrips() {
        val save = json.decodeFromString<SaveSlot>(
            """{"id":"s1","ownerId":"c_livia","day":3,"plans":[
                 {"id":"p1","text":"去露营","dueDay":5,"createdDay":3,"noticedDay":0}
               ]}"""
        )

        assertEquals(3, save.day)
        assertEquals(1, save.plans.size)
        assertEquals("去露营", save.plans[0].text)
        assertEquals(5, save.plans[0].dueDay)
        assertEquals("active", save.plans[0].status)
    }
}
