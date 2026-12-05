package com.airoleplay.app.data

import kotlinx.serialization.Serializable

@Serializable
data class CharState(
    val m: Int = 50,
    val d: Int = 20,
    val de: Int = 10,
    val shame: Int = 40,
    val scene: String = "",
    val thought: String = ""
)

@Serializable
data class Character(
    val id: String,
    val name: String,
    val emoji: String = "🌙",
    val tagline: String = "",
    val desc: String = "",
    val persona: String = "",
    val scenario: String = "",
    val greeting: String = "",
    val example: String = "",
    val accent: Int = 0,
    val avatar: String? = null,
    val state: CharState = CharState(),
    val worldRefs: List<String> = emptyList(),
    val quickReplies: List<String> = emptyList(),
    val builtIn: Boolean = false,
    val createdAt: Long = 0L
)

@Serializable
data class World(
    val id: String,
    val name: String,
    val emoji: String = "🌍",
    val desc: String = "",
    val base: String = "",
    val era: String = "",
    val rule: String = "",
    val accent: Int = 1,
    val custom: Boolean = false,
    val createdAt: Long = 0L
)

@Serializable
data class GroupChat(
    val id: String,
    val name: String,
    val memberIds: List<String> = emptyList(),
    val desc: String = "",
    val state: CharState = CharState(),
    val builtIn: Boolean = false,
    val createdAt: Long = 0L
)

@Serializable
data class StateCard(
    val m: Int,
    val d: Int,
    val de: Int,
    val shame: Int,
    val dm: Int = 0,
    val dd: Int = 0,
    val dde: Int = 0,
    val dshame: Int = 0,
    val reason: String = "",
    val scene: String = "",
    val thought: String = ""
)

@Serializable
data class ChatMessage(
    val id: String,
    val role: String, // user | ai
    val text: String,
    val speakerId: String? = null,
    val speakerName: String? = null,
    val card: StateCard? = null,
    val ts: Long = 0L,
    val failed: Boolean = false
)

@Serializable
data class ChatSession(
    val id: String,
    val ownerId: String,
    val ownerName: String,
    val title: String,
    val messages: List<ChatMessage> = emptyList(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

@Serializable
data class MemoryNode(
    val id: String,
    val ownerId: String,
    val chatId: String,
    val text: String,
    val ts: Long = 0L
)

@Serializable
data class AppData(
    val version: Int = 1,
    val characters: List<Character> = emptyList(),
    val worlds: List<World> = emptyList(),
    val groups: List<GroupChat> = emptyList(),
    val chats: List<ChatSession> = emptyList(),
    val memories: List<MemoryNode> = emptyList()
)

@Serializable
data class ApiConfig(
    val base: String = "https://api.openai.com/v1",
    val key: String = "",
    val model: String = "gpt-4o-mini",
    val format: String = "openai", // openai | claude
    val temperature: Float = 0.85f,
    val maxTokens: Int = 900,
    val memoryRounds: Int = 6,
    val stream: Boolean = true
)

data class ModelOption(val id: String, val label: String, val context: String, val reasoning: Boolean)

data class StreamDelta(val text: String)

/** 一次生成的结果，含解析出的状态增量。 */
data class TurnResult(
    val text: String,
    val deltas: StateDelta?,
    val scene: String?,
    val thought: String?
)

data class StateDelta(
    val m: Int = 0,
    val d: Int = 0,
    val de: Int = 0,
    val shame: Int = 0,
    val reason: String = "",
    val scene: String? = null,
    val thought: String? = null
)
