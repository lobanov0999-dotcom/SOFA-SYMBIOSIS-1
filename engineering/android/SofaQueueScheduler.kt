package com.sofa.symbiosis.gateway

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

/** Schedules durable local-only queue draining; WorkManager handles process restarts. */
object SofaQueueScheduler {
    fun schedule(context: Context) {
        val request = OneTimeWorkRequestBuilder<SofaQueueWorker>()
            .addTag(SofaQueueWorker.UNIQUE_WORK_NAME)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            SofaQueueWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }
}
