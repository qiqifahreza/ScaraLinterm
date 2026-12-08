package com.rootterm.launcher.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ServiceAutostartDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "service_autostart.db"
        private const val DATABASE_VERSION = 1
        private const val TABLE_SERVICES = "service_autostart"
        private const val TABLE_MIGRATIONS = "migration_flags"
        private const val LEGACY_MIGRATION = "rootfs_autostart_v1"
        val SUPPORTED_SERVICES = setOf("apache2", "mariadb", "ssh", "cron")
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_SERVICES (
                service TEXT PRIMARY KEY NOT NULL,
                enabled INTEGER NOT NULL CHECK (enabled IN (0, 1))
            )
            """.trimIndent()
        )
        db.execSQL("CREATE TABLE $TABLE_MIGRATIONS (name TEXT PRIMARY KEY NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun getEnabledServices(): Set<String> {
        val enabled = linkedSetOf<String>()
        readableDatabase.query(
            TABLE_SERVICES,
            arrayOf("service"),
            "enabled = 1",
            null,
            null,
            null,
            "service"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val service = cursor.getString(0)
                if (service in SUPPORTED_SERVICES) enabled += service
            }
        }
        return enabled
    }

    fun isEnabled(service: String): Boolean {
        if (service !in SUPPORTED_SERVICES) return false
        readableDatabase.query(
            TABLE_SERVICES,
            arrayOf("enabled"),
            "service = ?",
            arrayOf(service),
            null,
            null,
            null
        ).use { cursor ->
            return cursor.moveToFirst() && cursor.getInt(0) == 1
        }
    }

    fun setEnabled(service: String, enabled: Boolean) {
        require(service in SUPPORTED_SERVICES)
        val values = ContentValues().apply {
            put("service", service)
            put("enabled", if (enabled) 1 else 0)
        }
        writableDatabase.insertWithOnConflict(
            TABLE_SERVICES,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun importLegacyServicesOnce(legacyServices: Set<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.query(
                TABLE_MIGRATIONS,
                arrayOf("name"),
                "name = ?",
                arrayOf(LEGACY_MIGRATION),
                null,
                null,
                null
            ).use { cursor ->
                if (cursor.moveToFirst()) {
                    db.setTransactionSuccessful()
                    return
                }
            }

            legacyServices.filter { it in SUPPORTED_SERVICES }.forEach { service ->
                val values = ContentValues().apply {
                    put("service", service)
                    put("enabled", 1)
                }
                db.insertWithOnConflict(
                    TABLE_SERVICES,
                    null,
                    values,
                    SQLiteDatabase.CONFLICT_IGNORE
                )
            }
            db.insertOrThrow(
                TABLE_MIGRATIONS,
                null,
                ContentValues().apply { put("name", LEGACY_MIGRATION) }
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
