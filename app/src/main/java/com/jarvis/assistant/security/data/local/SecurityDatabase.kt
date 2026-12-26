package com.jarvis.assistant.security.data.local

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Local SQLite database powering F.R.I.D.A.Y. Cyber Guardian / Security Center.
 * Uses native Android SQLiteOpenHelper (zero extra Room/KSP Gradle dependencies).
 */
class SecurityDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    val dao: SecurityDao by lazy { SecurityDao(this) }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ${SecurityDao.TABLE_LOGS} (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp INTEGER NOT NULL,
                category TEXT NOT NULL,
                severity TEXT NOT NULL,
                title TEXT NOT NULL,
                details TEXT NOT NULL,
                isResolved INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_logs_ts ON ${SecurityDao.TABLE_LOGS}(timestamp DESC)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ${SecurityDao.TABLE_VIP} (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                phoneNumber TEXT NOT NULL,
                isActive INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ${SecurityDao.TABLE_BLOCKED_APPS} (
                packageName TEXT PRIMARY KEY,
                appName TEXT NOT NULL,
                shieldEnabled INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ${SecurityDao.TABLE_TRUSTED_WIFI} (
                ssid TEXT PRIMARY KEY,
                expectedBssid TEXT NOT NULL,
                encryptionType TEXT NOT NULL,
                lastVerifiedAt INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ${SecurityDao.TABLE_CHECKLIST} (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                isCompleted INTEGER NOT NULL DEFAULT 0,
                lastCheckedAt INTEGER NOT NULL
            )
            """.trimIndent()
        )

        seedDefaults(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    private fun seedDefaults(db: SQLiteDatabase) {
        val now = System.currentTimeMillis()
        val checklist = listOf(
            "chk_01" to "Gmail 2FA Enabled",
            "chk_02" to "Passkey Setup",
            "chk_03" to "Backup Codes Saved Offline",
            "chk_04" to "Phone Screen Lock Strong (PIN/Biometric)",
            "chk_05" to "SIM Lock / Carrier PIN Reviewed"
        )
        checklist.forEach { (id, title) ->
            val cv = ContentValues().apply {
                put("id", id)
                put("title", title)
                put("isCompleted", 0)
                put("lastCheckedAt", now)
            }
            db.insertWithOnConflict(SecurityDao.TABLE_CHECKLIST, null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        }

        val defaultShieldedApps = listOf(
            "com.google.android.apps.nbu.paisa.user" to "Google Pay",
            "com.phonepe.app" to "PhonePe",
            "net.one97.paytm" to "Paytm",
            "in.org.npci.upiapp" to "BHIM UPI"
        )
        defaultShieldedApps.forEach { (pkg, name) ->
            val cv = ContentValues().apply {
                put("packageName", pkg)
                put("appName", name)
                put("shieldEnabled", 1)
            }
            db.insertWithOnConflict(SecurityDao.TABLE_BLOCKED_APPS, null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    companion object {
        private const val DB_NAME = "friday_security.db"
        private const val DB_VERSION = 1

        @Volatile
        private var instance: SecurityDatabase? = null

        fun getInstance(context: Context): SecurityDatabase {
            return instance ?: synchronized(this) {
                instance ?: SecurityDatabase(context).also { instance = it }
            }
        }
    }
}
