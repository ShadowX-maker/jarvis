package com.jarvis.assistant.data

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.tools.BlockedApps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Structured local episodic memory store (categories + timestamps + keyword search)
 * and quick notes. Automatically migrates legacy plain-string facts on first load.
 */
class JarvisMemoryStore(context: Context) {

    enum class MemoryCategory(val key: String, val label: String) {
        PROJECT("project", "Project"),
        PEOPLE("people", "People"),
        GOAL("goal", "Goal"),
        HABIT("habit", "Habit"),
        PREFERENCE("preference", "Preference"),
        WATCHLIST("watchlist", "Watchlist"),
        GENERAL("general", "General");

        companion object {
            fun fromRaw(raw: String?): MemoryCategory {
                val norm = raw?.trim()?.lowercase(Locale.US).orEmpty()
                return entries.firstOrNull { it.key == norm || it.name.lowercase(Locale.US) == norm }
                    ?: GENERAL
            }
        }
    }

    data class MemoryItem(
        val id: Int,
        val text: String,
        val category: MemoryCategory,
        val updatedAtMs: Long
    )

    data class NoteEntry(
        val id: Int,
        val text: String,
        val createdAtMs: Long
    )

    private val appContext = context.applicationContext
    private val prefs = appContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _memoryItemsFlow = MutableStateFlow(loadMemoryItemsWithMigration())
    val memoryItemsFlow: StateFlow<List<MemoryItem>> = _memoryItemsFlow.asStateFlow()

    private val _factsFlow = MutableStateFlow(_memoryItemsFlow.value.map { it.text })
    val factsFlow: StateFlow<List<String>> = _factsFlow.asStateFlow()

    private val _notesFlow = MutableStateFlow(loadNotes())
    val notesFlow: StateFlow<List<NoteEntry>> = _notesFlow.asStateFlow()

    @Synchronized
    fun getMemoryItems(): List<MemoryItem> = _memoryItemsFlow.value

    @Synchronized
    fun getFacts(): List<String> = _factsFlow.value

    @Synchronized
    fun getFormattedFactsForPrompt(maxItems: Int = 80): List<String> = _memoryItemsFlow.value
        .sortedByDescending { it.updatedAtMs }
        .take(maxItems)
        .map { item ->
            if (item.category == MemoryCategory.GENERAL) item.text else "[${item.category.key}] ${item.text}"
        }

    @Synchronized
    fun getNotes(): List<NoteEntry> = _notesFlow.value

    @Synchronized
    fun rememberFact(rawFact: String, rawCategory: String? = null): Result<String> {
        val normalized = rawFact.replace(Regex("\\s+"), " ").trim()
        if (normalized.isEmpty()) return Result.failure(IllegalArgumentException("Fact cannot be empty."))
        val fact = if (normalized.length > MAX_FACT_LENGTH) {
            normalized.take(MAX_FACT_LENGTH).trimEnd()
        } else {
            normalized
        }
        if (BlockedApps.isSensitiveTextInput(false, "", fact)) {
            return Result.failure(IllegalArgumentException("Refusing to store payment card numbers in memory."))
        }
        val shield = com.jarvis.assistant.security.sovereign.AdversarialPromptShield.inspectAndRecord(
            context = appContext,
            source = "remember_fact",
            text = fact
        )
        if (shield.blocked) {
            return Result.failure(SecurityException("Blocked suspicious memory rule: ${shield.reason}"))
        }
        val category = MemoryCategory.fromRaw(rawCategory)
        val current = _memoryItemsFlow.value.toMutableList()
        val existingIdx = current.indexOfFirst {
            it.text.equals(fact, ignoreCase = true) ||
                it.text.replace(Regex("\\s+"), " ").equals(fact, ignoreCase = true)
        }
        val now = System.currentTimeMillis()
        if (existingIdx >= 0) {
            val existing = current[existingIdx]
            current[existingIdx] = existing.copy(
                category = if (rawCategory.isNullOrBlank()) existing.category else category,
                updatedAtMs = now
            )
            persistMemoryItems(current)
            return Result.success(fact)
        }
        val nextId = prefs.getInt(KEY_NEXT_MEMORY_ID, 1)
        prefs.edit().putInt(KEY_NEXT_MEMORY_ID, nextId + 1).apply()
        if (current.size >= MAX_FACTS) {
            // Drop least-recently updated item rather than blindly deleting index 0.
            val oldestIdx = current.indices.minByOrNull { current[it].updatedAtMs } ?: 0
            current.removeAt(oldestIdx)
        }
        current.add(MemoryItem(id = nextId, text = fact, category = category, updatedAtMs = now))
        persistMemoryItems(current)
        return Result.success(fact)
    }

    @Synchronized
    fun searchMemory(rawQuery: String, rawCategory: String? = null): List<MemoryItem> {
        val query = rawQuery.trim().lowercase(Locale.US)
        val categoryFilter = if (rawCategory.isNullOrBlank()) null else MemoryCategory.fromRaw(rawCategory)
        return _memoryItemsFlow.value.filter { item ->
            val catOk = categoryFilter == null || item.category == categoryFilter
            val textOk = query.isEmpty() ||
                item.text.lowercase(Locale.US).contains(query) ||
                item.category.key.contains(query)
            catOk && textOk
        }.sortedByDescending { it.updatedAtMs }
    }

    @Synchronized
    fun forgetFact(rawQuery: String): Int {
        val query = rawQuery.trim()
        if (query.isEmpty()) return 0
        val current = _memoryItemsFlow.value
        val kept = current.filterNot { it.text.contains(query, ignoreCase = true) }
        val removed = current.size - kept.size
        if (removed > 0) {
            persistMemoryItems(kept)
        }
        return removed
    }

    @Synchronized
    fun saveNote(rawText: String): Result<NoteEntry> {
        val text = rawText.trim()
        if (text.isEmpty()) return Result.failure(IllegalArgumentException("Note text cannot be empty."))
        if (text.length > MAX_NOTE_LENGTH) {
            return Result.failure(IllegalArgumentException("Note is too long (max $MAX_NOTE_LENGTH chars)."))
        }
        if (BlockedApps.isSensitiveTextInput(false, "", text)) {
            return Result.failure(IllegalArgumentException("Refusing to store payment card numbers in notes."))
        }
        val current = _notesFlow.value.toMutableList()
        val nextId = prefs.getInt(KEY_NEXT_NOTE_ID, 1)
        val entry = NoteEntry(id = nextId, text = text, createdAtMs = System.currentTimeMillis())
        prefs.edit().putInt(KEY_NEXT_NOTE_ID, nextId + 1).apply()
        current.add(0, entry)
        while (current.size > MAX_NOTES) {
            current.removeAt(current.lastIndex)
        }
        saveNotes(current)
        _notesFlow.value = current
        return Result.success(entry)
    }

    @Synchronized
    fun deleteNote(id: Int): Boolean {
        val current = _notesFlow.value
        val kept = current.filterNot { it.id == id }
        if (kept.size == current.size) return false
        saveNotes(kept)
        _notesFlow.value = kept
        return true
    }

    @Synchronized
    fun clearAll() {
        prefs.edit()
            .remove(KEY_FACTS)
            .remove(KEY_MEMORY_ITEMS)
            .remove(KEY_NOTES)
            .apply()
        _memoryItemsFlow.value = emptyList()
        _factsFlow.value = emptyList()
        _notesFlow.value = emptyList()
    }

    private fun persistMemoryItems(items: List<MemoryItem>) {
        val arr = JsonArray()
        for (item in items) {
            arr.add(
                JsonObject().apply {
                    addProperty("id", item.id)
                    addProperty("text", item.text)
                    addProperty("category", item.category.key)
                    addProperty("updatedAtMs", item.updatedAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_MEMORY_ITEMS, arr.toString()).apply()
        _memoryItemsFlow.value = items
        _factsFlow.value = items.map { it.text }
    }

    private fun loadMemoryItemsWithMigration(): List<MemoryItem> {
        val structuredRaw = prefs.getString(KEY_MEMORY_ITEMS, null)
        if (!structuredRaw.isNullOrBlank()) {
            val loaded = runCatching {
                val arr = JsonParser.parseString(structuredRaw).asJsonArray
                arr.mapNotNull { el ->
                    runCatching {
                        val obj = el.asJsonObject
                        MemoryItem(
                            id = obj.get("id")?.asInt ?: 0,
                            text = obj.get("text").asString.trim(),
                            category = MemoryCategory.fromRaw(obj.get("category")?.asString),
                            updatedAtMs = obj.get("updatedAtMs")?.asLong ?: 0L
                        )
                    }.getOrNull()?.takeIf { it.text.isNotEmpty() }
                }
            }.getOrDefault(emptyList())
            return loaded
        }

        // Seamless migration from legacy flat string facts_json.
        val legacyRaw = prefs.getString(KEY_FACTS, null) ?: return emptyList()
        val legacyStrings = runCatching {
            val arr = JsonParser.parseString(legacyRaw).asJsonArray
            arr.mapNotNull { el ->
                runCatching { el.asString.trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
            }
        }.getOrDefault(emptyList())
        if (legacyStrings.isEmpty()) return emptyList()

        val now = System.currentTimeMillis()
        var nextId = prefs.getInt(KEY_NEXT_MEMORY_ID, 1)
        val migrated = legacyStrings.map { text ->
            MemoryItem(id = nextId++, text = text, category = MemoryCategory.GENERAL, updatedAtMs = now)
        }
        prefs.edit().putInt(KEY_NEXT_MEMORY_ID, nextId).apply()
        persistMemoryItems(migrated)
        return migrated
    }

    private fun loadNotes(): List<NoteEntry> {
        val raw = prefs.getString(KEY_NOTES, null) ?: return emptyList()
        return runCatching {
            val arr = JsonParser.parseString(raw).asJsonArray
            arr.mapNotNull { el ->
                runCatching {
                    val obj = el.asJsonObject
                    NoteEntry(
                        id = obj.get("id").asInt,
                        text = obj.get("text").asString,
                        createdAtMs = obj.get("createdAtMs").asLong
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    private fun saveNotes(notes: List<NoteEntry>) {
        val arr = JsonArray()
        for (note in notes) {
            arr.add(
                JsonObject().apply {
                    addProperty("id", note.id)
                    addProperty("text", note.text)
                    addProperty("createdAtMs", note.createdAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_NOTES, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_memory"
        private const val KEY_FACTS = "facts_json"
        private const val KEY_MEMORY_ITEMS = "memory_items_json"
        private const val KEY_NEXT_MEMORY_ID = "next_memory_id"
        private const val KEY_NOTES = "notes_json"
        private const val KEY_NEXT_NOTE_ID = "next_note_id"
        private const val MAX_FACTS = 200
        private const val MAX_NOTES = 100
        private const val MAX_FACT_LENGTH = 320
        private const val MAX_NOTE_LENGTH = 1000
    }
}
