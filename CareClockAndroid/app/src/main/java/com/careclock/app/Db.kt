package com.careclock.app

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Medicine(
    val id: Long,
    val name: String,
    val hour: Int,
    val minute: Int,
    val quantity: Double,
    val unit: String,
    val food: String,
    val photo: String?,
    val note: String,
    val active: Boolean
)

data class Dose(
    val id: Long,
    val medicineId: Long,
    val dueDay: String,
    val dueMillis: Long,
    val status: String,
    val qty: Double,
    val takenAt: Long?,
    val snoozeUntil: Long?,
    val name: String,
    val unit: String,
    val food: String,
    val photo: String?,
    val note: String,
    val hour: Int,
    val minute: Int
)

data class ActivityEntry(
    val ts: Long,
    val actor: String,
    val action: String,
    val detail: String
)

/** One small SQLite database. No server, no account, works offline. */
class Db private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "care_clock.db", null, 1) {

    companion object {
        @Volatile
        private var instance: Db? = null

        fun get(context: Context): Db {
            return instance ?: synchronized(this) {
                instance ?: Db(context).also { instance = it }
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE medicines(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                hour INTEGER NOT NULL,
                minute INTEGER NOT NULL,
                quantity REAL NOT NULL DEFAULT 1,
                unit TEXT NOT NULL DEFAULT 'tablet',
                food TEXT NOT NULL DEFAULT 'before',
                photo TEXT,
                note TEXT DEFAULT '',
                active INTEGER NOT NULL DEFAULT 1,
                archived INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )"""
        )
        db.execSQL(
            """CREATE TABLE doses(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                medicine_id INTEGER NOT NULL,
                due_day TEXT NOT NULL,
                due_millis INTEGER NOT NULL,
                status TEXT NOT NULL DEFAULT 'pending',
                qty REAL NOT NULL DEFAULT 1,
                taken_at INTEGER,
                snooze_until INTEGER,
                UNIQUE(medicine_id, due_day)
            )"""
        )
        db.execSQL("CREATE INDEX idx_doses_due ON doses(due_millis)")
        db.execSQL("CREATE INDEX idx_doses_status ON doses(status)")
        db.execSQL(
            """CREATE TABLE activity(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                ts INTEGER NOT NULL,
                actor TEXT NOT NULL,
                action TEXT NOT NULL,
                detail TEXT DEFAULT ''
            )"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 - nothing to migrate yet.
    }

    // ------------------------------------------------------------------ medicines
    fun medicines(includeArchived: Boolean = false): List<Medicine> {
        val where = if (includeArchived) "" else " WHERE archived = 0"
        val result = mutableListOf<Medicine>()
        readableDatabase.rawQuery(
            "SELECT * FROM medicines$where ORDER BY hour, minute, name", null
        ).use { cursor ->
            while (cursor.moveToNext()) result.add(readMedicine(cursor))
        }
        return result
    }

    fun getMedicine(id: Long): Medicine? {
        readableDatabase.rawQuery("SELECT * FROM medicines WHERE id = ?", arrayOf(id.toString()))
            .use { cursor ->
                if (cursor.moveToFirst()) return readMedicine(cursor)
            }
        return null
    }

    fun addMedicine(
        name: String,
        hour: Int,
        minute: Int,
        quantity: Double,
        unit: String,
        food: String,
        photo: String?,
        note: String
    ): Long {
        val values = ContentValues().apply {
            put("name", name)
            put("hour", hour)
            put("minute", minute)
            put("quantity", quantity)
            put("unit", unit)
            put("food", food)
            put("photo", photo)
            put("note", note)
            put("active", 1)
            put("archived", 0)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("medicines", null, values)
    }

    fun updateMedicine(
        id: Long,
        name: String,
        hour: Int,
        minute: Int,
        quantity: Double,
        unit: String,
        food: String,
        photo: String?,
        note: String
    ) {
        val values = ContentValues().apply {
            put("name", name)
            put("hour", hour)
            put("minute", minute)
            put("quantity", quantity)
            put("unit", unit)
            put("food", food)
            put("photo", photo)
            put("note", note)
        }
        writableDatabase.update("medicines", values, "id = ?", arrayOf(id.toString()))
        // The schedule changed: rebuild today's still-pending dose.
        writableDatabase.delete(
            "doses",
            "medicine_id = ? AND due_day = ? AND status = 'pending'",
            arrayOf(id.toString(), TimeUtil.dayKey())
        )
    }

    fun archiveMedicine(id: Long) {
        val values = ContentValues().apply {
            put("archived", 1)
            put("active", 0)
        }
        writableDatabase.update("medicines", values, "id = ?", arrayOf(id.toString()))
        writableDatabase.delete(
            "doses",
            "medicine_id = ? AND status = 'pending' AND due_day >= ?",
            arrayOf(id.toString(), TimeUtil.dayKey())
        )
    }

    fun setActive(id: Long, active: Boolean) {
        val values = ContentValues().apply { put("active", if (active) 1 else 0) }
        writableDatabase.update("medicines", values, "id = ?", arrayOf(id.toString()))
        if (!active) {
            writableDatabase.delete(
                "doses",
                "medicine_id = ? AND status = 'pending' AND due_day >= ?",
                arrayOf(id.toString(), TimeUtil.dayKey())
            )
        }
    }

    // ------------------------------------------------------------------ doses
    fun ensureDose(medicine: Medicine, dueDay: String, dueMillis: Long): Long {
        val existing = findDoseId(medicine.id, dueDay)
        if (existing != null) return existing
        val values = ContentValues().apply {
            put("medicine_id", medicine.id)
            put("due_day", dueDay)
            put("due_millis", dueMillis)
            put("status", "pending")
            put("qty", medicine.quantity)
        }
        val inserted = writableDatabase.insertWithOnConflict(
            "doses", null, values, SQLiteDatabase.CONFLICT_IGNORE
        )
        return if (inserted != -1L) inserted else findDoseId(medicine.id, dueDay) ?: -1L
    }

    private fun findDoseId(medicineId: Long, dueDay: String): Long? {
        readableDatabase.rawQuery(
            "SELECT id FROM doses WHERE medicine_id = ? AND due_day = ?",
            arrayOf(medicineId.toString(), dueDay)
        ).use { cursor ->
            if (cursor.moveToFirst()) return cursor.getLong(0)
        }
        return null
    }

    /** Makes sure every active medicine has a row for today (one dose per day). */
    fun ensureTodayDoses() {
        val today = TimeUtil.dayKey()
        for (medicine in medicines().filter { it.active }) {
            val due = TimeUtil.millisForToday(medicine.hour, medicine.minute)
            ensureDose(medicine, today, due)
        }
    }

    fun todayDoses(): List<Dose> {
        val result = mutableListOf<Dose>()
        readableDatabase.rawQuery(
            """SELECT d.*, m.name, m.unit, m.food, m.photo, m.note, m.hour, m.minute
               FROM doses d JOIN medicines m ON m.id = d.medicine_id
               WHERE d.due_day = ?
               ORDER BY d.due_millis ASC""",
            arrayOf(TimeUtil.dayKey())
        ).use { cursor ->
            while (cursor.moveToNext()) result.add(readDose(cursor))
        }
        return result
    }

    fun todayCounts(): Map<String, Int> {
        val result = mutableMapOf<String, Int>()
        readableDatabase.rawQuery(
            "SELECT status, COUNT(*) AS c FROM doses WHERE due_day = ? GROUP BY status",
            arrayOf(TimeUtil.dayKey())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result[cursor.getString(cursor.getColumnIndexOrThrow("status"))] =
                    cursor.getInt(cursor.getColumnIndexOrThrow("c"))
            }
        }
        return result
    }

    fun getDose(id: Long): Dose? {
        readableDatabase.rawQuery(doseJoin() + " WHERE d.id = ?", arrayOf(id.toString())).use { cursor ->
            if (cursor.moveToFirst()) return readDose(cursor)
        }
        return null
    }

    fun nextDose(): Dose? {
        readableDatabase.rawQuery(
            doseJoin() +
                " WHERE d.status = 'pending' ORDER BY COALESCE(d.snooze_until, d.due_millis) ASC LIMIT 1",
            null
        ).use { cursor ->
            if (cursor.moveToFirst()) return readDose(cursor)
        }
        return null
    }

    fun nextForMedicine(medicineId: Long): Dose? {
        readableDatabase.rawQuery(
            doseJoin() + " WHERE d.medicine_id = ? AND d.status = 'pending' " +
                "ORDER BY COALESCE(d.snooze_until, d.due_millis) ASC LIMIT 1",
            arrayOf(medicineId.toString())
        ).use { cursor ->
            if (cursor.moveToFirst()) return readDose(cursor)
        }
        return null
    }

    fun expireOverdue(graceMinutes: Int): Int {
        val cutoff = System.currentTimeMillis() - graceMinutes * 60_000L
        val values = ContentValues().apply { put("status", "missed") }
        return writableDatabase.update(
            "doses",
            values,
            "status = 'pending' AND COALESCE(snooze_until, due_millis) < ?",
            arrayOf(cutoff.toString())
        )
    }

    fun markTaken(doseId: Long) {
        val values = ContentValues().apply {
            put("status", "taken")
            put("taken_at", System.currentTimeMillis())
            putNull("snooze_until")
        }
        writableDatabase.update("doses", values, "id = ?", arrayOf(doseId.toString()))
    }

    fun markSkipped(doseId: Long) {
        val values = ContentValues().apply {
            put("status", "skipped")
            putNull("snooze_until")
        }
        writableDatabase.update("doses", values, "id = ?", arrayOf(doseId.toString()))
    }

    fun setSnooze(doseId: Long, until: Long) {
        val values = ContentValues().apply { put("snooze_until", until) }
        writableDatabase.update("doses", values, "id = ?", arrayOf(doseId.toString()))
    }

    fun history(start: Long?, end: Long?, status: String?, medicineId: Long?): List<Dose> {
        val sql = StringBuilder(doseJoin()).append(" WHERE 1 = 1")
        val args = mutableListOf<String>()
        if (start != null) {
            sql.append(" AND d.due_millis >= ?")
            args.add(start.toString())
        }
        if (end != null) {
            sql.append(" AND d.due_millis < ?")
            args.add(end.toString())
        }
        if (status != null) {
            sql.append(" AND d.status = ?")
            args.add(status)
        }
        if (medicineId != null) {
            sql.append(" AND d.medicine_id = ?")
            args.add(medicineId.toString())
        }
        sql.append(" ORDER BY d.due_millis DESC LIMIT 300")
        val result = mutableListOf<Dose>()
        readableDatabase.rawQuery(sql.toString(), args.toTypedArray()).use { cursor ->
            while (cursor.moveToNext()) result.add(readDose(cursor))
        }
        return result
    }

    // ------------------------------------------------------------------ activity
    fun log(actor: String, action: String, detail: String = "") {
        val values = ContentValues().apply {
            put("ts", System.currentTimeMillis())
            put("actor", actor)
            put("action", action)
            put("detail", detail)
        }
        writableDatabase.insert("activity", null, values)
    }

    fun activity(limit: Int = 200): List<ActivityEntry> {
        val result = mutableListOf<ActivityEntry>()
        readableDatabase.rawQuery(
            "SELECT * FROM activity ORDER BY ts DESC LIMIT ?", arrayOf(limit.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    ActivityEntry(
                        cursor.getLong(cursor.getColumnIndexOrThrow("ts")),
                        cursor.getString(cursor.getColumnIndexOrThrow("actor")),
                        cursor.getString(cursor.getColumnIndexOrThrow("action")),
                        cursor.getString(cursor.getColumnIndexOrThrow("detail"))
                    )
                )
            }
        }
        return result
    }

    fun clearAll() {
        writableDatabase.execSQL("DELETE FROM doses")
        writableDatabase.execSQL("DELETE FROM medicines")
        writableDatabase.execSQL("DELETE FROM activity")
        writableDatabase.execSQL(
            "DELETE FROM sqlite_sequence WHERE name IN ('doses', 'medicines', 'activity')"
        )
    }

    // ------------------------------------------------------------------ mapping
    private fun doseJoin(): String =
        """SELECT d.*, m.name, m.unit, m.food, m.photo, m.note, m.hour, m.minute
           FROM doses d JOIN medicines m ON m.id = d.medicine_id"""

    private fun readMedicine(cursor: Cursor): Medicine = Medicine(
        id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
        name = cursor.getString(cursor.getColumnIndexOrThrow("name")),
        hour = cursor.getInt(cursor.getColumnIndexOrThrow("hour")),
        minute = cursor.getInt(cursor.getColumnIndexOrThrow("minute")),
        quantity = cursor.getDouble(cursor.getColumnIndexOrThrow("quantity")),
        unit = cursor.getString(cursor.getColumnIndexOrThrow("unit")),
        food = cursor.getString(cursor.getColumnIndexOrThrow("food")),
        photo = cursor.getString(cursor.getColumnIndexOrThrow("photo")),
        note = cursor.getString(cursor.getColumnIndexOrThrow("note")) ?: "",
        active = cursor.getInt(cursor.getColumnIndexOrThrow("active")) == 1
    )

    private fun readDose(cursor: Cursor): Dose {
        val takenIndex = cursor.getColumnIndexOrThrow("taken_at")
        val snoozeIndex = cursor.getColumnIndexOrThrow("snooze_until")
        return Dose(
            id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
            medicineId = cursor.getLong(cursor.getColumnIndexOrThrow("medicine_id")),
            dueDay = cursor.getString(cursor.getColumnIndexOrThrow("due_day")),
            dueMillis = cursor.getLong(cursor.getColumnIndexOrThrow("due_millis")),
            status = cursor.getString(cursor.getColumnIndexOrThrow("status")),
            qty = cursor.getDouble(cursor.getColumnIndexOrThrow("qty")),
            takenAt = if (cursor.isNull(takenIndex)) null else cursor.getLong(takenIndex),
            snoozeUntil = if (cursor.isNull(snoozeIndex)) null else cursor.getLong(snoozeIndex),
            name = cursor.getString(cursor.getColumnIndexOrThrow("name")),
            unit = cursor.getString(cursor.getColumnIndexOrThrow("unit")),
            food = cursor.getString(cursor.getColumnIndexOrThrow("food")),
            photo = cursor.getString(cursor.getColumnIndexOrThrow("photo")),
            note = cursor.getString(cursor.getColumnIndexOrThrow("note")) ?: "",
            hour = cursor.getInt(cursor.getColumnIndexOrThrow("hour")),
            minute = cursor.getInt(cursor.getColumnIndexOrThrow("minute"))
        )
    }
}
