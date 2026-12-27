package com.rootterm.launcher.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ServiceAutostartDatabase(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    companion object {
        private const val DB_NAME = "scara_services.db"
        private const val DB_VERSION = 1
        private const val TABLE = "service_autostart"
        private const val COL_NAME = "service_name"
        private const val COL_ENABLED = "enabled"

        val ALLOWED_SERVICES = listOf("apache2", "mariadb", "ssh", "cron")
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS $TABLE ($COL_NAME TEXT PRIMARY KEY, $COL_ENABLED INTEGER NOT NULL DEFAULT 0)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    fun isAllowed(serviceName: String): Boolean = serviceName in ALLOWED_SERVICES

    fun setServiceEnabled(serviceName: String, enabled: Boolean): Boolean {
        if (!isAllowed(serviceName)) return false
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COL_NAME, serviceName)
            put(COL_ENABLED, if (enabled) 1 else 0)
        }
        return db.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L
    }

    fun isServiceEnabled(serviceName: String): Boolean {
        if (!isAllowed(serviceName)) return false
        val db = readableDatabase
        db.query(TABLE, arrayOf(COL_ENABLED), "$COL_NAME = ?", arrayOf(serviceName), null, null, null)
            .use { cursor ->
                if (cursor.moveToFirst()) {
                    return cursor.getInt(0) == 1
                }
            }
        return false
    }

    fun getEnabledServices(): List<String> {
        val db = readableDatabase
        val list = mutableListOf<String>()
        db.query(TABLE, arrayOf(COL_NAME), "$COL_ENABLED = 1", null, null, null, null)
            .use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0)
                    if (isAllowed(name)) list.add(name)
                }
            }
        return list
    }

    fun getAllStates(): Map<String, Boolean> {
        val enabled = getEnabledServices().toSet()
        return ALLOWED_SERVICES.associateWith { it in enabled }
    }
}
