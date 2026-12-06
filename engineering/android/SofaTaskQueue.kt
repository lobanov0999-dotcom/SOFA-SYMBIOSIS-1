package com.sofa.symbiosis.gateway

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID

enum class SofaTaskState { PENDING, CLAIMED, COMPLETED, FAILED }

data class SofaTask(
    val taskId: String,
    val kind: String,
    val payload: String,
    val state: SofaTaskState,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val leaseUntilEpochMillis: Long?,
    val attemptCount: Int,
    val lastError: String?
)

/**
 * Durable local task queue foundation.
 *
 * Tasks survive process death. Expired claims become eligible again, providing
 * at-least-once delivery; handlers MUST therefore be idempotent by taskId.
 * This class performs no network calls and grants no cloud or CORE permissions.
 * Keep payloads non-sensitive until an encrypted, consent-gated transport exists.
 */
class SofaTaskQueue(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    "sofa_task_queue.db",
    null,
    DATABASE_VERSION
) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE tasks (
                task_id TEXT PRIMARY KEY,
                kind TEXT NOT NULL,
                payload TEXT NOT NULL,
                state TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                lease_until INTEGER,
                attempt_count INTEGER NOT NULL DEFAULT 0,
                last_error TEXT
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX idx_tasks_ready ON tasks(state, created_at)")
        db.execSQL("CREATE INDEX idx_tasks_lease ON tasks(state, lease_until)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        throw IllegalStateException("Unsupported task queue migration: $oldVersion -> $newVersion")
    }

    @Synchronized
    fun enqueue(
        kind: String,
        payload: String,
        nowEpochMillis: Long = System.currentTimeMillis(),
        taskId: String = UUID.randomUUID().toString()
    ): String {
        require(kind.matches(Regex("[A-Z0-9_]{1,64}"))) { "Invalid task kind" }
        require(payload.length <= MAX_PAYLOAD_CHARACTERS) { "Task payload too large" }
        require(taskId.isNotBlank()) { "Task ID is required" }
        val values = ContentValues().apply {
            put("task_id", taskId)
            put("kind", kind)
            put("payload", payload)
            put("state", SofaTaskState.PENDING.name)
            put("created_at", nowEpochMillis)
            put("updated_at", nowEpochMillis)
            putNull("lease_until")
            put("attempt_count", 0)
            putNull("last_error")
        }
        writableDatabase.insertOrThrow("tasks", null, values)
        return taskId
    }

    /** Atomically claims the oldest ready task. A crashed worker's lease is reclaimable. */
    @Synchronized
    fun claimNext(
        nowEpochMillis: Long = System.currentTimeMillis(),
        leaseDurationMillis: Long = DEFAULT_LEASE_MILLIS
    ): SofaTask? {
        require(leaseDurationMillis in 1_000L..MAX_LEASE_MILLIS) { "Invalid lease duration" }
        val db = writableDatabase
        db.beginTransaction()
        try {
            val task = db.rawQuery(
                """SELECT task_id,kind,payload,created_at,attempt_count,last_error
                   FROM tasks
                   WHERE state=? OR (state=? AND lease_until<=?)
                   ORDER BY created_at ASC LIMIT 1""".trimIndent(),
                arrayOf(SofaTaskState.PENDING.name, SofaTaskState.CLAIMED.name, nowEpochMillis.toString())
            ).use { c ->
                if (!c.moveToFirst()) null else arrayOf(
                    c.getString(0), c.getString(1), c.getString(2),
                    c.getLong(3).toString(), c.getInt(4).toString(),
                    c.getString(5) ?: ""
                )
            } ?: run {
                db.setTransactionSuccessful()
                return null
            }

            val updated = ContentValues().apply {
                put("state", SofaTaskState.CLAIMED.name)
                put("updated_at", nowEpochMillis)
                put("lease_until", nowEpochMillis + leaseDurationMillis)
                put("attempt_count", task[4].toInt() + 1)
            }
            val changed = db.update(
                "tasks", updated, "task_id=? AND (state=? OR (state=? AND lease_until<=?))",
                arrayOf(task[0], SofaTaskState.PENDING.name, SofaTaskState.CLAIMED.name, nowEpochMillis.toString())
            )
            check(changed == 1) { "Task claim lost; retry" }
            db.setTransactionSuccessful()
            return SofaTask(
                taskId = task[0],
                kind = task[1],
                payload = task[2],
                state = SofaTaskState.CLAIMED,
                createdAtEpochMillis = task[3].toLong(),
                updatedAtEpochMillis = nowEpochMillis,
                leaseUntilEpochMillis = nowEpochMillis + leaseDurationMillis,
                attemptCount = task[4].toInt() + 1,
                lastError = task[5].ifEmpty { null }
            )
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun complete(taskId: String, nowEpochMillis: Long = System.currentTimeMillis()): Boolean =
        transitionClaimed(taskId, SofaTaskState.COMPLETED, nowEpochMillis, null)

    @Synchronized
    fun fail(
        taskId: String,
        reason: String,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): Boolean {
        require(reason.length <= MAX_ERROR_CHARACTERS) { "Error reason too long" }
        return transitionClaimed(taskId, SofaTaskState.FAILED, nowEpochMillis, reason)
    }

    @Synchronized
    fun get(taskId: String): SofaTask? =
        readableDatabase.rawQuery(
            """SELECT task_id,kind,payload,state,created_at,updated_at,lease_until,attempt_count,last_error
               FROM tasks WHERE task_id=?""".trimIndent(),
            arrayOf(taskId)
        ).use { c ->
            if (!c.moveToFirst()) null else SofaTask(
                taskId = c.getString(0),
                kind = c.getString(1),
                payload = c.getString(2),
                state = SofaTaskState.valueOf(c.getString(3)),
                createdAtEpochMillis = c.getLong(4),
                updatedAtEpochMillis = c.getLong(5),
                leaseUntilEpochMillis = if (c.isNull(6)) null else c.getLong(6),
                attemptCount = c.getInt(7),
                lastError = if (c.isNull(8)) null else c.getString(8)
            )
        }

    private fun transitionClaimed(
        taskId: String,
        state: SofaTaskState,
        nowEpochMillis: Long,
        error: String?
    ): Boolean {
        val values = ContentValues().apply {
            put("state", state.name)
            put("updated_at", nowEpochMillis)
            putNull("lease_until")
            if (error == null) putNull("last_error") else put("last_error", error)
        }
        return writableDatabase.update(
            "tasks", values, "task_id=? AND state=?",
            arrayOf(taskId, SofaTaskState.CLAIMED.name)
        ) == 1
    }

    companion object {
        private const val DATABASE_VERSION = 1
        const val MAX_PAYLOAD_CHARACTERS = 16_000
        const val MAX_ERROR_CHARACTERS = 512
        const val DEFAULT_LEASE_MILLIS = 60_000L
        const val MAX_LEASE_MILLIS = 24 * 60 * 60 * 1_000L
    }
}
