package com.sofa.symbiosis.gateway

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.sofa.symbiosis.SofaChatStore
import org.json.JSONObject

/**
 * Drains only explicitly allowlisted local chat-append tasks.
 * No network, arbitrary command execution, journal export, or CORE mutation.
 */
class SofaQueueWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {
    override fun doWork(): Result {
        val queue = SofaTaskQueue(applicationContext)
        val chat = SofaChatStore(applicationContext)
        return try {
            var processed = 0
            repeat(MAX_TASKS_PER_RUN) {
                val task = queue.claimNext() ?: return Result.success()
                processed++
                try {
                    when (task.kind) {
                        TASK_CHAT_APPEND -> {
                            val payload = JSONObject(task.payload)
                            val role = payload.optString("role")
                            val body = payload.optString("body")
                            require(role in ALLOWED_ROLES) { "Unsupported chat role" }
                            require(body.isNotBlank()) { "Empty chat body" }
                            require(body.length <= SofaChatStore.MAX_MESSAGE_CHARACTERS) { "Chat body too large" }
                            chat.addForTask(task.taskId, role, body)
                            check(queue.complete(task.taskId)) { "Could not complete task lease" }
                        }
                        else -> check(queue.fail(task.taskId, "Unsupported task kind")) {
                            "Could not reject unsupported task"
                        }
                    }
                } catch (error: Exception) {
                    // A malformed or permanently invalid task is terminal. A future
                    // retry policy can distinguish transient storage failures.
                    runCatching { queue.fail(task.taskId, (error.message ?: "Task failed").take(SofaTaskQueue.MAX_ERROR_CHARACTERS)) }
                }
            }
            // Continue draining in another WorkManager invocation if the batch was full.
            if (processed == MAX_TASKS_PER_RUN) {
                SofaQueueScheduler.schedule(applicationContext)
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        } finally {
            chat.close()
            queue.close()
        }
    }

    companion object {
        const val TASK_CHAT_APPEND = "CHAT_APPEND"
        const val KEY_TASK_ID = "task_id"
        const val UNIQUE_WORK_NAME = "sofa-local-queue-drain"
        private const val MAX_TASKS_PER_RUN = 16
        private val ALLOWED_ROLES = setOf("user", "sofa", "external", "file")

        fun payload(role: String, body: String): String {
            require(role in ALLOWED_ROLES)
            require(body.isNotBlank() && body.length <= SofaChatStore.MAX_MESSAGE_CHARACTERS)
            return JSONObject().put("role", role).put("body", body).toString()
        }
    }
}
