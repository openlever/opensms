package io.github.openlever.opensms.work

import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit

object DeliveryScheduler {
    private fun constraints() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    fun install(context: Context) {
        val recovery = PeriodicWorkRequestBuilder<RecoveryWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("relay-recovery", ExistingPeriodicWorkPolicy.KEEP, recovery)
    }
    fun enqueue(context: Context, delayMillis: Long = 0) {
        if (delayMillis > 0) {
            // Delayed wakeups must not block fresh SMS appended to the serial delivery chain.
            val wake = OneTimeWorkRequestBuilder<RecoveryWorker>()
                .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork("relay-wakeup", ExistingWorkPolicy.REPLACE, wake)
            return
        }
        val request = OneTimeWorkRequestBuilder<DeliveryWorker>().setConstraints(constraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork("relay-delivery", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}
