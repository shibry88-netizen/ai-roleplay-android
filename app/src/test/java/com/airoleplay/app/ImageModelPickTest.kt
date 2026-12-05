package com.airoleplay.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 出图模型的识别与排序。
 *
 * 上游 /models 没有类型字段，只能看名字。这里的用例守两条线：
 * 常见的生图模型一个都不能漏（漏了用户就选不到），常见的对话模型一个都不能误判。
 */
class ImageModelPickTest {

    @Test
    fun recognizesImageModels() {
        val ids = listOf(
            "gpt-image-1",
            "dall-e-3",
            "dall-e-2",
            "flux-1.1-pro",
            "flux-schnell",
            "black-forest-labs/FLUX.1-dev",
            "stable-diffusion-xl-1024-v1-0",
            "sdxl-turbo",
            "sd3.5-large",
            "kolors-2.0",
            "seedream-3.0",
            "doubao-seedream-3-0-t2i",
            "qwen-image",
            "wanx-v1",
            "cogview-4",
            "imagen-3.0-generate-002",
            "midjourney-v6",
            "ideogram-v2",
            "recraft-v3",
            "hidream-i1",
            "gemini-2.0-flash-preview-image-generation"
        )
        ids.forEach { assertTrue("应识别为图像模型：$it", looksLikeImageModel(it)) }
    }

    @Test
    fun leavesChatModelsAlone() {
        val ids = listOf(
            "gpt-4o",
            "gpt-4o-mini",
            "gpt-4.1",
            "o3",
            "o4-mini",
            "claude-sonnet-4-5",
            "claude-3-5-haiku-latest",
            "deepseek-chat",
            "deepseek-reasoner",
            "qwen-max",
            "qwen2.5-72b-instruct",
            "llama-3.1-70b-versatile",
            "gemini-2.5-pro",
            "glm-4-plus",
            "moonshot-v1-8k",
            "doubao-pro-32k",
            // 看图理解不是画图，别把视觉模型混进生图列表
            "gpt-4-vision-preview",
            "qwen-vl-max",
            "llava-1.6-34b"
        )
        ids.forEach { assertFalse("不该识别为图像模型：$it", looksLikeImageModel(it)) }
    }

    @Test
    fun imageModelsComeFirstAndOrderIsStable() {
        val ids = listOf(
            "gpt-4o",
            "dall-e-3",
            "deepseek-chat",
            "flux-1.1-pro",
            "claude-sonnet-4-5",
            "gpt-image-1"
        )
        assertEquals(
            listOf("dall-e-3", "flux-1.1-pro", "gpt-image-1", "gpt-4o", "deepseek-chat", "claude-sonnet-4-5"),
            orderImageModels(ids)
        )
    }

    @Test
    fun noImageModelFallsBackToOriginalOrder() {
        val ids = listOf("gpt-4o", "deepseek-chat", "glm-4-plus")
        assertEquals(ids, orderImageModels(ids))
    }

    @Test
    fun emptyListStaysEmpty() {
        assertEquals(emptyList<String>(), orderImageModels(emptyList()))
    }

    @Test
    fun duplicateNamesAreNotDuplicatedByOrdering() {
        val ids = listOf("dall-e-3", "gpt-4o", "dall-e-3")
        assertEquals(listOf("dall-e-3", "dall-e-3", "gpt-4o"), orderImageModels(ids))
    }

    @Test
    fun caseInsensitive() {
        assertTrue(looksLikeImageModel("GPT-Image-1"))
        assertTrue(looksLikeImageModel("FLUX.1-Pro"))
        assertTrue(looksLikeImageModel("DALL-E-3"))
    }
}
