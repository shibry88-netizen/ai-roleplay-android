package com.airoleplay.app.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.airoleplay.app.data.ProactiveConfig
import java.util.concurrent.TimeUnit

object ProactiveScheduler {
    private const val WORK_NAME = "jing_proactive_check"

    /**
     * 每小时醒一次看要不要发；真正的间隔与免打扰由 [ProactivePlanner] 判断。
     * 关掉开关就取消，避免后台白耗电。
     */
    fun sync(context: Context, cfg: ProactiveConfig) {
        val wm = runCatching { WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
        if (!cfg.enabled) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<ProactiveWorker>(1, TimeUnit.HOURS)
            .setInitialDelay(1, TimeUnit.HOURS)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }
}
