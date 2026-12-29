package com.jarvis.assistant.comms.autoreply

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Locale

/**
 * Native SQLite store for per-contact relationship & tone profiles (zero Room dependency).
 */
class PersonaMirrorEngine private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS contact_personas (
                contact_key TEXT PRIMARY KEY,
                display_name TEXT NOT NULL,
                relationship TEXT NOT NULL,
                preferred_language TEXT NOT NULL,
                formality_level INTEGER NOT NULL,
                uses_emoji INTEGER NOT NULL,
                is_whitelisted INTEGER NOT NULL,
                is_vip INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS contact_personas")
        onCreate(db)
    }

    fun upsert(persona: ContactPersona) {
        runCatching {
            val cv = ContentValues().apply {
                put("contact_key", normalizeKey(persona.contactKey))
                put("display_name", persona.displayName)
                put("relationship", persona.relationship.name)
                put("preferred_language", persona.preferredLanguage)
                put("formality_level", persona.formalityLevel.coerceIn(1, 3))
                put("uses_emoji", if (persona.usesEmoji) 1 else 0)
                put("is_whitelisted", if (persona.isWhitelistedAutoSafe) 1 else 0)
                put("is_vip", if (persona.isVip) 1 else 0)
            }
            writableDatabase.insertWithOnConflict("contact_personas", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun getPersona(contactNameOrKey: String): ContactPersona {
        val key = normalizeKey(contactNameOrKey)
        runCatching {
            readableDatabase.rawQuery(
                "SELECT * FROM contact_personas WHERE contact_key = ? LIMIT 1",
                arrayOf(key)
            ).use { c ->
                if (c.moveToFirst()) {
                    return ContactPersona(
                        contactKey = c.getString(c.getColumnIndexOrThrow("contact_key")),
                        displayName = c.getString(c.getColumnIndexOrThrow("display_name")),
                        relationship = runCatching {
                            RelationshipType.valueOf(c.getString(c.getColumnIndexOrThrow("relationship")))
                        }.getOrDefault(RelationshipType.UNKNOWN),
                        preferredLanguage = c.getString(c.getColumnIndexOrThrow("preferred_language")),
                        formalityLevel = c.getInt(c.getColumnIndexOrThrow("formality_level")),
                        usesEmoji = c.getInt(c.getColumnIndexOrThrow("uses_emoji")) == 1,
                        isWhitelistedAutoSafe = c.getInt(c.getColumnIndexOrThrow("is_whitelisted")) == 1,
                        isVip = c.getInt(c.getColumnIndexOrThrow("is_vip")) == 1
                    )
                }
            }
        }
        return inferDefaultPersona(contactNameOrKey)
    }

    fun toggleWhitelist(contactName: String, enabled: Boolean) {
        val existing = getPersona(contactName)
        upsert(existing.copy(isWhitelistedAutoSafe = enabled))
    }

    fun toggleVip(contactName: String, enabled: Boolean) {
        val existing = getPersona(contactName)
        upsert(existing.copy(isVip = enabled))
    }

    companion object {
        private const val DB_NAME = "friday_contact_personas.db"
        private const val DB_VERSION = 1

        @Volatile
        private var instance: PersonaMirrorEngine? = null

        fun getInstance(context: Context): PersonaMirrorEngine =
            instance ?: synchronized(this) {
                instance ?: PersonaMirrorEngine(context.applicationContext).also { instance = it }
            }

        fun normalizeKey(raw: String): String =
            raw.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_")

        fun inferDefaultPersona(displayName: String): ContactPersona {
            val lower = displayName.lowercase(Locale.ROOT)
            val rel = when {
                listOf("mummy", "mom", "papa", "dad", "bhai", "didi", "family").any { lower.contains(it) } -> RelationshipType.FAMILY
                listOf("prof", "sir", "ma'am", "hr", "manager", "dean", "dr.").any { lower.contains(it) } -> RelationshipType.FORMAL_PROFESSOR_HR
                else -> RelationshipType.UNKNOWN
            }
            return ContactPersona(
                contactKey = normalizeKey(displayName),
                displayName = displayName,
                relationship = rel,
                preferredLanguage = if (rel == RelationshipType.FORMAL_PROFESSOR_HR) "English" else "Hinglish",
                formalityLevel = if (rel == RelationshipType.FORMAL_PROFESSOR_HR) 3 else 1,
                usesEmoji = rel == RelationshipType.CLOSE_FRIEND || rel == RelationshipType.FAMILY,
                isWhitelistedAutoSafe = rel == RelationshipType.FAMILY,
                isVip = rel == RelationshipType.FAMILY
            )
        }
    }
}
