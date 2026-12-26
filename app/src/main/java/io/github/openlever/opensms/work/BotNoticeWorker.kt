package io.github.openlever.opensms.work

import android.content.Context
import androidx.work.*
import io.github.openlever.opensms.OpenSmsApp
import io.github.openlever.opensms.notify.NoticePolicy
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

object BotNoticeScheduler {
    private fun request() = OneTimeWorkRequestBuilder<BotNoticeWorker>().setConstraints(
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
    fun install(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("bot-notice-recovery", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<BotNoticeWorker>(15, TimeUnit.MINUTES).setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
        scheduleDaily(context)
    }
    fun enqueue(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork("bot-notices", ExistingWorkPolicy.APPEND_OR_REPLACE, request().build())
    }
    fun wake(context: Context, delay: Long) {
        WorkManager.getInstance(context).enqueueUniqueWork("bot-notice-wake", ExistingWorkPolicy.REPLACE,
            request().setInitialDelay(delay, TimeUnit.MILLISECONDS).build())
    }
    fun scheduleDaily(context: Context, replace: Boolean = false) {
        val config = (context.applicationContext as OpenSmsApp).settings.current
        if (!config.heartbeatEnabled || !NoticePolicy.active(config)) {
            WorkManager.getInstance(context).cancelUniqueWork("bot-daily-heartbeat"); return
        }
        WorkManager.getInstance(context).enqueueUniqueWork("bot-daily-heartbeat",
            if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request().setInitialDelay(NoticePolicy.nextDelay(config, System.currentTimeMillis()), TimeUnit.MILLISECONDS).build())
    }
}

class BotNoticeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        (applicationContext as OpenSmsApp).notifier.tick()
        BotNoticeScheduler.scheduleDaily(applicationContext)
        Result.success()
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { Result.retry() }
}
