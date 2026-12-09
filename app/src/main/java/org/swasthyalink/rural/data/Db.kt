package org.swasthyalink.rural.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Local store: every message this device has seen (its own, ones it carries, ones addressed to it) plus an audit log. */
class Db(context: Context) : SQLiteOpenHelper(context, "swasthyalink.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE messages(
              id TEXT PRIMARY KEY,
              type TEXT NOT NULL,
              origin TEXT NOT NULL,
              origin_name TEXT NOT NULL,
              dest TEXT NOT NULL,
              priority TEXT NOT NULL,
              created_at INTEGER NOT NULL,
              expires_at INTEGER NOT NULL,
              hops INTEGER NOT NULL,
              max_hops INTEGER NOT NULL,
              ref_id TEXT,
              case_id TEXT,
              payload TEXT NOT NULL,
              received_at INTEGER NOT NULL,
              relay_count INTEGER NOT NULL DEFAULT 0,
              first_relay_at INTEGER,
              last_try_at INTEGER
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_messages_ref ON messages(ref_id)")
        db.execSQL("CREATE TABLE audit(id INTEGER PRIMARY KEY AUTOINCREMENT, at INTEGER NOT NULL, action TEXT NOT NULL, detail TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    /** Returns true if the message was new (deduplication by id). */
    fun insertIfNew(env: Envelope, receivedAt: Long): Boolean {
        val cv = ContentValues().apply {
            put("id", env.id); put("type", env.type.name); put("origin", env.origin); put("origin_name", env.originName)
            put("dest", env.dest); put("priority", env.priority.name); put("created_at", env.createdAt)
            put("expires_at", env.expiresAt); put("hops", env.hops); put("max_hops", env.maxHops)
            put("ref_id", env.refId); put("case_id", env.caseId); put("payload", env.payload)
            put("received_at", receivedAt)
        }
        return writableDatabase.insertWithOnConflict("messages", null, cv, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    fun markRelayed(id: String, at: Long) {
        writableDatabase.execSQL(
            "UPDATE messages SET relay_count = relay_count + 1, last_try_at = ?, first_relay_at = COALESCE(first_relay_at, ?) WHERE id = ?",
            arrayOf<Any>(at, at, id)
        )
    }

    fun all(): List<StoredMessage> =
        readableDatabase.rawQuery("SELECT * FROM messages ORDER BY created_at DESC", null).use { c ->
            buildList { while (c.moveToNext()) add(c.toStored()) }
        }

    fun get(id: String): StoredMessage? =
        readableDatabase.rawQuery("SELECT * FROM messages WHERE id = ?", arrayOf(id)).use { c ->
            if (c.moveToFirst()) c.toStored() else null
        }

    fun exists(type: MsgType, refId: String, origin: String): Boolean =
        readableDatabase.rawQuery(
            "SELECT 1 FROM messages WHERE type = ? AND ref_id = ? AND origin = ? LIMIT 1",
            arrayOf(type.name, refId, origin)
        ).use { it.moveToFirst() }

    /** Messages still worth carrying: not expired and under the hop limit. Most recent first. */
    fun carriable(now: Long, limit: Int): List<Envelope> =
        readableDatabase.rawQuery(
            "SELECT * FROM messages WHERE expires_at > ? AND hops < max_hops ORDER BY created_at DESC LIMIT $limit",
            arrayOf(now.toString())
        ).use { c -> buildList { while (c.moveToNext()) add(c.toStored().env) } }

    fun audit(at: Long, action: String, detail: String) {
        writableDatabase.insert("audit", null, ContentValues().apply {
            put("at", at); put("action", action); put("detail", detail)
        })
    }

    fun auditLog(limit: Int): List<AuditEntry> =
        readableDatabase.rawQuery("SELECT at, action, detail FROM audit ORDER BY id DESC LIMIT $limit", null).use { c ->
            buildList { while (c.moveToNext()) add(AuditEntry(c.getLong(0), c.getString(1), c.getString(2))) }
        }

    fun clearAll() {
        writableDatabase.execSQL("DELETE FROM messages")
        writableDatabase.execSQL("DELETE FROM audit")
    }

    private fun Cursor.str(col: String): String? = getColumnIndexOrThrow(col).let { if (isNull(it)) null else getString(it) }
    private fun Cursor.lng(col: String): Long? = getColumnIndexOrThrow(col).let { if (isNull(it)) null else getLong(it) }

    private fun Cursor.toStored() = StoredMessage(
        env = Envelope(
            id = str("id")!!,
            type = MsgType.valueOf(str("type")!!),
            origin = str("origin")!!,
            originName = str("origin_name")!!,
            dest = str("dest")!!,
            priority = Priority.valueOf(str("priority")!!),
            createdAt = lng("created_at")!!,
            expiresAt = lng("expires_at")!!,
            hops = lng("hops")!!.toInt(),
            maxHops = lng("max_hops")!!.toInt(),
            refId = str("ref_id"),
            caseId = str("case_id"),
            payload = str("payload")!!,
        ),
        receivedAt = lng("received_at")!!,
        relayCount = lng("relay_count")!!.toInt(),
        firstRelayAt = lng("first_relay_at"),
        lastTryAt = lng("last_try_at"),
    )
}
