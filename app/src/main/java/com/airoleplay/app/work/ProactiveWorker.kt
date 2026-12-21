package com.airoleplay.app.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.airoleplay.app.data.PendingProactive
import com.airoleplay.app.data.Store
import com.airoleplay.app.domain.AgendaBook
import com.airoleplay.app.domain.DateBook
import com.airoleplay.app.domain.ProactivePlanner
import com.airoleplay.app.domain.Prompt
import com.airoleplay.app.domain.TextRepair
import com.airoleplay.app.net.LlmClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.util.UUID

/**
 * 主动消息后台任务：到点判断是否该发，生成一句短消息，落一条待投递 + 本地通知。
 *
 * 生成失败、网络超时、返回空文本都退回预设句，不重试也不打扰用户；
 * 真正写入对话留给前台恢复时做，避免并发覆盖存档。
 */
class ProactiveWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext
        // 只读快照，不调用会写文件的 Store 方法
        val store = runCatching { Store(app) }.getOrNull() ?: return Result.success()
        val cfg = store.proactiveConfig.value
        if (!cfg.enabled) return Result.success()

        val now = System.currentTimeMillis()
        val chat = store.data.value.chats
            .filter { it.messages.any { m -> !m.hidden && m.image == null && m.text.isNotBlank() } }
            .maxByOrNull { it.updatedAt }
            ?: return Result.success()
        val lastMs = chat.messages
            .filter { !it.hidden && it.image == null }
            .maxOfOrNull { it.ts }
            ?: chat.updatedAt
        if (lastMs <= 0) return Result.success()

        val sent = ProactiveNotifier.sentToday(app, now)
        if (!ProactivePlanner.shouldSend(now, lastMs, cfg, sent)) return Result.success()

        val save = store.save(chat.saveId)
        val character = save?.character(chat.ownerId)
            ?: store.character(chat.ownerId)
            ?: save?.primary
            ?: return Result.success()

        val api = store.config.value
        if (api.key.isBlank() || api.base.isBlank() || api.model.isBlank()) return Result.success()

        val day = save?.day ?: 1
        val life = store.lifeConfig.value
        val agendaToday = if (life.agendaEnabled && save != null) {
            AgendaBook.today(save.agenda, day).map { AgendaBook.line(it) }
        } else emptyList()
        val todayDates = if (save != null) {
            DateBook.occForDay(save.dateEntries, day, save.calendarStart, life.dateBookEnabled)
                .map { "${it.kind}·${it.text}" }
        } else emptyList()
        val system = ProactivePlanner.buildSystem(character, now, lastMs, day, agendaToday, todayDates)
        val history = chat.messages
            .filter { !it.hidden && it.image == null && it.text.isNotBlank() }
            .takeLast(8)
            .map { m -> (if (m.role == "user") "user" else "assistant") to m.text.take(600) }

        val raw = try {
            val sb = StringBuilder()
            withTimeout(45_000) {
                LlmClient().stream(
                    api.copy(maxTokens = 180, temperature = 0.9f),
                    system,
                    history,
                    "（现在，以${character.name}的身份主动发来一条消息）"
                ) { chunk -> sb.append(chunk) }
            }
            sb.toString()
        } catch (t: TimeoutCancellationException) {
            ""
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            ""
        }

        var text = runCatching {
            TextRepair.fixLines(Prompt.stripResidue(Prompt.splitState(raw).first))
        }.getOrNull().orEmpty().trim()
        if (text.isBlank()) text = ProactivePlanner.fallbackLine(ProactivePlanner.hourOf(now))
        if (text.length > 300) text = text.take(300)

        val pending = PendingProactive(
            chatId = chat.id,
            id = "m_" + UUID.randomUUID().toString().replace("-", "").take(12),
            text = text,
            ts = now,
            day = day
        )
        ProactiveNotifier.putPending(app, pending)
        ProactiveNotifier.bumpCount(app, now)
        ProactiveNotifier.notify(app, character.name, text)
        return Result.success()
    }
}
