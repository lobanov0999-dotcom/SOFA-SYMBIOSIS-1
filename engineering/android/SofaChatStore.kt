package com.sofa.symbiosis

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class SofaChatMessage(
    val id: Long,
    val role: String,
    val body: String,
    val createdAt: Long
)

/** Local-only chat history. This store never performs network or model calls. */
class SofaChatStore(context: Context) : SQLiteOpenHelper(
    context.applicationContext, "sofa_chat.db", null, 2
) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                role TEXT NOT NULL,
                body TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX idx_chat_created ON messages(created_at, id)")
        db.execSQL("""CREATE TABLE processed_task_ids (
            task_id TEXT PRIMARY KEY,
            message_id INTEGER NOT NULL,
            processed_at INTEGER NOT NULL
        )""".trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS processed_task_ids (
                task_id TEXT PRIMARY KEY,
                message_id INTEGER NOT NULL,
                processed_at INTEGER NOT NULL
            )""".trimIndent())
        }
        if (newVersion > 2) {
            throw IllegalStateException("Unsupported chat database migration: $oldVersion -> $newVersion")
        }
    }

    @Synchronized
    fun add(role: String, body: String, now: Long = System.currentTimeMillis()): Long {
        require(role in ALLOWED_ROLES) { "Unsupported chat role" }
        val normalized = body.trim()
        require(normalized.isNotEmpty()) { "Message is empty" }
        require(normalized.length <= MAX_MESSAGE_CHARACTERS) { "Message is too large" }
        val values = ContentValues().apply {
            put("role", role)
            put("body", normalized)
            put("created_at", now)
        }
        return writableDatabase.insertOrThrow("messages", null, values)
    }

    /**
     * Idempotent queue consumer write. The task marker and message are committed
     * in one SQLite transaction, so a reclaimed lease cannot duplicate a chat line.
     */
    @Synchronized
    fun addForTask(taskId: String, role: String, body: String, now: Long = System.currentTimeMillis()): Boolean {
        require(taskId.isNotBlank() && taskId.length <= 128) { "Invalid task ID" }
        require(role in ALLOWED_ROLES) { "Unsupported chat role" }
        val normalized = body.trim()
        require(normalized.isNotEmpty()) { "Message is empty" }
        require(normalized.length <= MAX_MESSAGE_CHARACTERS) { "Message is too large" }
        val db = writableDatabase
        db.beginTransaction()
        try {
            val alreadyProcessed = db.rawQuery(
                "SELECT 1 FROM processed_task_ids WHERE task_id=?",
                arrayOf(taskId)
            ).use { it.moveToFirst() }
            if (alreadyProcessed) {
                db.setTransactionSuccessful()
                return false
            }
            val values = ContentValues().apply {
                put("role", role)
                put("body", normalized)
                put("created_at", now)
            }
            val messageId = db.insertOrThrow("messages", null, values)
            val marker = ContentValues().apply {
                put("task_id", taskId)
                put("message_id", messageId)
                put("processed_at", now)
            }
            db.insertOrThrow("processed_task_ids", null, marker)
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun recent(limit: Int = 100): List<SofaChatMessage> {
        require(limit in 1..500)
        return readableDatabase.rawQuery(
            "SELECT id,role,body,created_at FROM messages ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { cursor ->
            val result = mutableListOf<SofaChatMessage>()
            while (cursor.moveToNext()) {
                result += SofaChatMessage(
                    cursor.getLong(0), cursor.getString(1),
                    cursor.getString(2), cursor.getLong(3)
                )
            }
            result.asReversed()
        }
    }

    fun exportRecent(limit: Int = 100): String =
        recent(limit).joinToString("\n\n") { message ->
            val label = when (message.role) {
                "user" -> "Пользователь"
                "external" -> "Внешняя модель"
                "file" -> "Файл"
                else -> "SOFA"
            }
            "$label:\n${message.body}"
        }

    companion object {
        const val MAX_MESSAGE_CHARACTERS = 64_000
        private val ALLOWED_ROLES = setOf("user", "sofa", "external", "file")
    }
}
