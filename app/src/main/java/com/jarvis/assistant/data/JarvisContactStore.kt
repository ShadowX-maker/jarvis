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
import kotlin.math.min

/**
 * Local JSON-backed store for relationship aliases (e.g. "Mom" -> "Sunita Sharma"),
 * VIP priority callers (Quiet-Hours override), and fuzzy Indian-name matching helpers.
 */
class JarvisContactStore(context: Context) {

    data class ContactAlias(
        val alias: String,
        val target: String
    )

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _aliasesFlow = MutableStateFlow(loadAliases())
    val aliasesFlow: StateFlow<List<ContactAlias>> = _aliasesFlow.asStateFlow()

    private val _vipFlow = MutableStateFlow(loadVips())
    val vipFlow: StateFlow<List<String>> = _vipFlow.asStateFlow()

    @Synchronized
    fun getAliases(): List<ContactAlias> = _aliasesFlow.value

    @Synchronized
    fun getVips(): List<String> = _vipFlow.value

    @Synchronized
    fun resolveAlias(rawQuery: String): String {
        val norm = normalize(rawQuery)
        if (norm.isEmpty()) return rawQuery.trim()
        return _aliasesFlow.value.firstOrNull { normalize(it.alias) == norm }?.target
            ?: rawQuery.trim()
    }

    @Synchronized
    fun setAlias(rawAlias: String, rawTarget: String): Result<ContactAlias> {
        val alias = rawAlias.trim()
        val target = rawTarget.trim()
        if (alias.isEmpty() || target.isEmpty()) {
            return Result.failure(IllegalArgumentException("Both alias and contact name/number are required."))
        }
        if (BlockedApps.isSensitiveTextInput(false, "", target)) {
            return Result.failure(IllegalArgumentException("Refusing to store sensitive card numbers."))
        }
        val normAlias = normalize(alias)
        val current = _aliasesFlow.value.filterNot { normalize(it.alias) == normAlias }.toMutableList()
        if (current.size >= MAX_ALIASES) {
            return Result.failure(IllegalStateException("Maximum $MAX_ALIASES contact aliases reached."))
        }
        val entry = ContactAlias(alias = alias.take(40), target = target.take(80))
        current.add(0, entry)
        saveAliases(current)
        _aliasesFlow.value = current
        return Result.success(entry)
    }

    @Synchronized
    fun deleteAlias(rawAlias: String): Boolean {
        val norm = normalize(rawAlias)
        if (norm.isEmpty()) return false
        val current = _aliasesFlow.value
        val kept = current.filterNot { normalize(it.alias) == norm }
        if (kept.size == current.size) return false
        saveAliases(kept)
        _aliasesFlow.value = kept
        return true
    }

    @Synchronized
    fun addVip(rawName: String): Result<String> {
        val name = rawName.trim()
        if (name.isEmpty()) return Result.failure(IllegalArgumentException("Contact name or number is required."))
        val norm = normalize(name)
        val current = _vipFlow.value.toMutableList()
        if (current.any { normalize(it) == norm }) {
            return Result.success(name)
        }
        if (current.size >= MAX_VIPS) {
            return Result.failure(IllegalStateException("Maximum $MAX_VIPS VIP contacts reached."))
        }
        current.add(0, name.take(60))
        saveVips(current)
        _vipFlow.value = current
        return Result.success(name)
    }

    @Synchronized
    fun removeVip(rawName: String): Boolean {
        val norm = normalize(rawName)
        if (norm.isEmpty()) return false
        val current = _vipFlow.value
        val kept = current.filterNot { normalize(it) == norm }
        if (kept.size == current.size) return false
        saveVips(kept)
        _vipFlow.value = kept
        return true
    }

    @Synchronized
    fun isVip(name: String, number: String = ""): Boolean {
        val normName = normalize(name)
        val tail = number.filter(Char::isDigit).takeLast(10)
        return _vipFlow.value.any { vip ->
            val normVip = normalize(vip)
            val vipDigits = vip.filter(Char::isDigit).takeLast(10)
            (normName.isNotEmpty() && (normName == normVip || isFuzzyMatch(normVip, normName))) ||
                (tail.length >= 7 && vipDigits == tail)
        }
    }

    private fun loadAliases(): List<ContactAlias> {
        val raw = prefs.getString(KEY_ALIASES, null) ?: return emptyList()
        return runCatching {
            val arr = JsonParser.parseString(raw).asJsonArray
            arr.mapNotNull { el ->
                runCatching {
                    val obj = el.asJsonObject
                    ContactAlias(
                        alias = obj.get("alias").asString,
                        target = obj.get("target").asString
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    private fun saveAliases(list: List<ContactAlias>) {
        val arr = JsonArray()
        for (a in list) {
            arr.add(
                JsonObject().apply {
                    addProperty("alias", a.alias)
                    addProperty("target", a.target)
                }
            )
        }
        prefs.edit().putString(KEY_ALIASES, arr.toString()).apply()
    }

    private fun loadVips(): List<String> {
        val raw = prefs.getString(KEY_VIPS, null) ?: return emptyList()
        return runCatching {
            val arr = JsonParser.parseString(raw).asJsonArray
            arr.mapNotNull { runCatching { it.asString.trim() }.getOrNull()?.takeIf(String::isNotEmpty) }
        }.getOrDefault(emptyList())
    }

    private fun saveVips(list: List<String>) {
        val arr = JsonArray()
        list.forEach { arr.add(it) }
        prefs.edit().putString(KEY_VIPS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_contacts"
        private const val KEY_ALIASES = "aliases_json"
        private const val KEY_VIPS = "vips_json"
        private const val MAX_ALIASES = 40
        private const val MAX_VIPS = 25

        internal fun normalize(raw: String): String {
            return raw.trim().lowercase(Locale.US).replace(Regex("""\s+"""), " ")
        }

        /**
         * Lightweight phonetic key tuned for common Indian & English voice-transcription variants
         * (e.g., Aarav/Arav, Shubham/Subham, Priya/Pria, Siddharth/Sidharth, Vikas/Vikash).
         */
        internal fun phoneticKey(raw: String): String {
            var s = normalize(raw)
                .replace(Regex("""[^a-z0-9]"""), "")
            s = s.replace("sh", "s")
                .replace("ph", "f")
                .replace("bh", "b")
                .replace("dh", "d")
                .replace("th", "t")
                .replace("kh", "k")
                .replace("gh", "g")
                .replace("aa", "a")
                .replace("ee", "i")
                .replace("oo", "u")
                .replace("y", "i")
                .replace("w", "v")
            // Collapse repeated consecutive characters (e.g. "siddharth" -> "sidart").
            val sb = StringBuilder(s.length)
            var prev = '\u0000'
            for (ch in s) {
                if (ch != prev) {
                    sb.append(ch)
                    prev = ch
                }
            }
            return sb.toString()
        }

        internal fun editDistance(a: String, b: String): Int {
            if (a == b) return 0
            if (a.isEmpty()) return b.length
            if (b.isEmpty()) return a.length
            val dp = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                var prevDiag = dp[0]
                dp[0] = i
                for (j in 1..b.length) {
                    val temp = dp[j]
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prevDiag + cost)
                    prevDiag = temp
                }
            }
            return dp[b.length]
        }

        internal fun isFuzzyMatch(query: String, candidate: String): Boolean {
            val qNorm = normalize(query)
            val cNorm = normalize(candidate)
            if (qNorm.isEmpty() || cNorm.isEmpty()) return false
            if (cNorm.contains(qNorm) || qNorm.contains(cNorm)) return true

            val qPhon = phoneticKey(qNorm)
            val cPhon = phoneticKey(cNorm)
            if (qPhon.length >= 3 && (cPhon == qPhon || cPhon.contains(qPhon))) return true

            // Check token-level match for multi-word contact names like "Rahul Verma".
            val tokens = cNorm.split(' ').filter { it.length >= 3 }
            for (tok in tokens) {
                val tPhon = phoneticKey(tok)
                if (qPhon.length >= 3 && tPhon == qPhon) return true
                val maxDist = if (qNorm.length <= 4) 1 else 2
                if (editDistance(qPhon, tPhon) <= maxDist) return true
            }
            val fullMaxDist = if (qPhon.length <= 5) 1 else 2
            return editDistance(qPhon, cPhon) <= fullMaxDist
        }
    }
}
