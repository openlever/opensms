package io.github.openlever.opensms.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.openlever.opensms.OpenSmsApp
import io.github.openlever.opensms.core.RelayRules
import io.github.openlever.opensms.core.ConnectionPolicy
import kotlinx.coroutines.sync.withLock
import io.github.openlever.opensms.data.DeliveryState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class DeliveryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as OpenSmsApp
        val dao = app.database.messages()
        try {
            dao.recover(System.currentTimeMillis() - 10 * 60_000)
            // Keep a worker well below the normal ten-minute execution budget.
            val deadline = System.currentTimeMillis() + 3 * 60_000
            var processed = 0
            while (processed < 30 && System.currentTimeMillis() < deadline) {
                currentCoroutineContext().ensureActive()
                var exhausted = false
                app.deliveryLock.withLock {
                    val config = app.settings.current
                    if (!ConnectionPolicy.canForward(config))
                        return Result.success()
                    val record = dao.next(System.currentTimeMillis()) ?: run { exhausted = true; return@withLock }
                    if (dao.claim(record.id, System.currentTimeMillis()) != 1) return@withLock
                    processed++
                    val result = if (record.destinationHash != RelayRules.hash(config.webhook)) {
                        io.github.openlever.opensms.network.SendResult(false, description = "目标机器人已变更，请确认后手动重试")
                    } else { app.feishu.send(config, record.payload) }
                    currentCoroutineContext().ensureActive()
                    val attempts = record.attempts + 1
                    val state = when {
                        result.success -> DeliveryState.SENT
                        result.retryable && attempts < 8 -> DeliveryState.PENDING
                        else -> DeliveryState.FAILED
                    }
                    val next = if (state == DeliveryState.PENDING) System.currentTimeMillis() + RelayRules.backoffMillis(attempts) else 0
                    dao.finish(record.id, state, result.description, next, System.currentTimeMillis())
                }
                if (exhausted) break
            }
            dao.nextTime()?.let { DeliveryScheduler.enqueue(applicationContext, it - System.currentTimeMillis()) }
            return Result.success()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { return Result.retry() }
    }
}

class RecoveryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        DeliveryScheduler.enqueue(applicationContext)
        return Result.success()
    }
}
