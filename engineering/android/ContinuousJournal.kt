package com.sofa.symbiosis

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.security.MessageDigest
import java.time.Instant

/**
 * Append-only audit journal in a separate SQLite database.
 * It never changes the existing LocalStore schema or CORE scheduler state.
 * Payloads must contain metadata only, never message bodies, secrets, or raw media.
 */
class ContinuousJournal(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    "sofa_continuous_journal.db",
    null,
    DATABASE_VERSION
) {
    data class Verification(val valid: Boolean, val events: Long, val reason: String? = null)

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.execSQL("PRAGMA synchronous=FULL")
        db.execSQL("PRAGMA busy_timeout=5000")
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE journal_events (
                seq INTEGER PRIMARY KEY,
                event_id TEXT NOT NULL UNIQUE,
                occurred_at_utc TEXT NOT NULL,
                event_type TEXT NOT NULL,
                payload TEXT NOT NULL,
                previous_hash TEXT NOT NULL,
                event_hash TEXT NOT NULL
            )""".trimIndent()
        )
        db.execSQL("CREATE INDEX idx_journal_events_time ON journal_events(occurred_at_utc)")
        db.execSQL("CREATE INDEX idx_journal_events_type ON journal_events(event_type)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Never destructively migrate or erase an audit journal.
        throw IllegalStateException("Unsupported journal schema upgrade: $oldVersion -> $newVersion")
    }

    @Synchronized
    fun append(eventId: String, eventType: String, metadataPayload: String = ""): Long {
        require(eventId.isNotBlank() && eventType.matches(Regex("[A-Z0-9_]{1,64}")))
        require(metadataPayload.length <= MAX_PAYLOAD_CHARS) { "Journal payload too large" }

        val db = writableDatabase
        db.beginTransaction()
        try {
            db.rawQuery("SELECT seq FROM journal_events WHERE event_id=?", arrayOf(eventId)).use { c ->
                if (c.moveToFirst()) {
                    val existing = c.getLong(0)
                    db.setTransactionSuccessful()
                    return existing
                }
            }

            val seq = db.rawQuery("SELECT COALESCE(MAX(seq), 0) + 1 FROM journal_events", null).use { c ->
                c.moveToFirst()
                c.getLong(0)
            }
            val previousHash = db.rawQuery(
                "SELECT event_hash FROM journal_events ORDER BY seq DESC LIMIT 1", null
            ).use { c -> if (c.moveToFirst()) c.getString(0) else GENESIS_HASH }
            val timestamp = Instant.now().toString()
            val hash = hashEvent(seq, eventId, timestamp, eventType, metadataPayload, previousHash)

            val values = ContentValues().apply {
                put("seq", seq)
                put("event_id", eventId)
                put("occurred_at_utc", timestamp)
                put("event_type", eventType)
                put("payload", metadataPayload)
                put("previous_hash", previousHash)
                put("event_hash", hash)
            }
            check(db.insertOrThrow("journal_events", null, values) != -1L)
            db.setTransactionSuccessful()
            return seq
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun verify(): Verification {
        val db = readableDatabase
        var expectedPrevious = GENESIS_HASH
        var count = 0L
        db.rawQuery(
            "SELECT seq,event_id,occurred_at_utc,event_type,payload,previous_hash,event_hash " +
                "FROM journal_events ORDER BY seq ASC", null
        ).use { c ->
            var expectedSeq = 1L
            while (c.moveToNext()) {
                val seq = c.getLong(0)
                val eventId = c.getString(1)
                val timestamp = c.getString(2)
                val type = c.getString(3)
                val payload = c.getString(4)
                val previous = c.getString(5)
                val storedHash = c.getString(6)
                if (seq != expectedSeq) return Verification(false, count, "sequence_gap_at_$seq")
                if (previous != expectedPrevious) return Verification(false, count, "chain_link_mismatch_at_$seq")
                val calculated = hashEvent(seq, eventId, timestamp, type, payload, previous)
                if (calculated != storedHash) return Verification(false, count, "hash_mismatch_at_$seq")
                expectedPrevious = storedHash
                expectedSeq++
                count++
            }
        }
        return Verification(true, count)
    }

    private fun hashEvent(
        seq: Long,
        id: String,
        timestamp: String,
        type: String,
        payload: String,
        previousHash: String
    ): String {
        // Length-prefix every field to avoid delimiter ambiguity.
        val fields = listOf(seq.toString(), id, timestamp, type, payload, previousHash)
        val canonical = fields.joinToString("") { "${it.toByteArray(Charsets.UTF_8).size}:$it" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val DATABASE_VERSION = 1
        private const val MAX_PAYLOAD_CHARS = 2048
        private const val GENESIS_HASH = "SOFA_SYMBIOSIS_JOURNAL_GENESIS_V1"
    }
}
