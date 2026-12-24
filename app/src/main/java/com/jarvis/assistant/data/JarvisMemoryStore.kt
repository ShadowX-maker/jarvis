package com.jarvis.assistant.data

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.tools.BlockedApps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight local memory store for cross-session user facts and quick notes.
 * Persists plain JSON inside SharedPreferences with zero extra DB dependencies.
 */
class JarvisMemoryStore(context: Context) {

    data class NoteEntry(
        val id: Int,
        val text: String,
        val createdAtMs: Long
    )

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _factsFlow = MutableStateFlow(loadFacts())
    val factsFlow: StateFlow<List<String>> = _factsFlow.asStateFlow()

    private val _notesFlow = MutableStateFlow(loadNotes())
    val notesFlow: StateFlow<List<NoteEntry>> = _notesFlow.asStateFlow()

    @Synchronized
    fun getFacts(): List<String> = _factsFlow.value

    @Synchronized
    fun getNotes(): List<NoteEntry> = _notesFlow.value

    @Synchronized
    fun rememberFact(rawFact: String): Result<String> {
        val fact = rawFact.trim()
        if (fact.isEmpty()) return Result.failure(IllegalArgumentException("Fact cannot be empty."))
        if (fact.length > MAX_FACT_LENGTH) {
            return Result.failure(IllegalArgumentException("Keep remembered facts short (max $MAX_FACT_LENGTH chars)."))
        }
        if (BlockedApps.isSensitiveTextInput(false, "", fact)) {
            return Result.failure(IllegalArgumentException("Refusing to store payment card numbers in memory."))
        }
        val current = _factsFlow.value.toMutableList()
        if (current.any { it.equals(fact, ignoreCase = true) }) {
            return Result.success(fact)
        }
        if (current.size >= MAX_FACTS) {
            current.removeAt(0)
        }
        current.add(fact)
        saveFacts(current)
        _factsFlow.value = current
        return Result.success(fact)
    }

    @Synchronized
    fun forgetFact(rawQuery: String): Int {
        val query = rawQuery.trim()
        if (query.isEmpty()) return 0
        val current = _factsFlow.value
        val kept = current.filterNot { it.contains(query, ignoreCase = true) }
        val removed = current.size - kept.size
        if (removed > 0) {
            saveFacts(kept)
            _factsFlow.value = kept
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
            .remove(KEY_NOTES)
            .apply()
        _factsFlow.value = emptyList()
        _notesFlow.value = emptyList()
    }

    private fun loadFacts(): List<String> {
        val raw = prefs.getString(KEY_FACTS, null) ?: return emptyList()
        return runCatching {
            val arr = JsonParser.parseString(raw).asJsonArray
            arr.mapNotNull { el ->
                runCatching { el.asString.trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveFacts(facts: List<String>) {
        val arr = JsonArray()
        facts.forEach { arr.add(it) }
        prefs.edit().putString(KEY_FACTS, arr.toString()).apply()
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
        private const val KEY_NOTES = "notes_json"
        private const val KEY_NEXT_NOTE_ID = "next_note_id"
        private const val MAX_FACTS = 30
        private const val MAX_NOTES = 100
        private const val MAX_FACT_LENGTH = 200
        private const val MAX_NOTE_LENGTH = 1000
    }
}
