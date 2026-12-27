package com.jarvis.assistant.tools

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * Token-diet compactor for heavy tool outputs before returning them to Gemini Live / REST LLMs.
 * Strips HTML/CSS, email signatures, quoted replies, redundant boilerplate, and caps large lists
 * to save ~50–70% of tool-result tokens per turn.
 */
object ToolOutputCompactor {

    private const val MAX_JSON_CHARS = 2_400
    private const val MAX_LIST_ITEMS = 6
    private const val MAX_STRING_CHARS = 360

    fun compact(toolName: String, obj: JsonObject): JsonObject {
        val rawStr = obj.toString()
        // Fast path: tiny results already fit cleanly
        if (rawStr.length <= 700 && toolName != "gmail_read") return obj

        return when (toolName) {
            "gmail_read" -> compactGmail(obj)
            "tavily_search" -> trimArrayField(obj, "results", 3, 240)
            "drive_search", "find_local_file", "search_files" -> trimArrayField(obj, "matches", 5, 160)
            "get_notifications" -> trimArrayField(obj, "notifications", 6, 140)
            "get_call_log" -> trimArrayField(obj, "calls", 6, 120)
            "calendar_list_events", "get_calendar_events" -> trimArrayField(obj, "events", 6, 140)
            else -> genericCompact(obj)
        }
    }

    /** Strips HTML tags, CSS blocks, quoted reply chains, and email signatures from body text. */
    fun cleanEmailText(raw: String, maxChars: Int = 500): String {
        var text = raw
            .replace(Regex("""(?is)<style.*?</style>"""), " ")
            .replace(Regex("""(?is)<script.*?</script>"""), " ")
            .replace(Regex("""<[^>]+>"""), " ")
            .replace(Regex("""&nbsp;"""), " ")
            .replace(Regex("""&amp;"""), "&")
            .replace(Regex("""(?m)^>.*$"""), "")
            .replace(Regex("""(?is)\n--+\s*\n.*$"""), "")
            .replace(Regex("""(?i)sent from my (iphone|android|pixel|xiaomi).*$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (text.length > maxChars) {
            text = text.take(maxChars - 1).trimEnd() + "…"
        }
        return text
    }

    private fun compactGmail(obj: JsonObject): JsonObject {
        val copy = obj.deepCopy()
        copy.getAsJsonArray("emails")?.let { arr ->
            val trimmed = JsonArray()
            for (i in 0 until minOf(arr.size(), 5)) {
                val el = arr[i]
                if (el.isJsonObject) {
                    val m = el.asJsonObject.deepCopy()
                    m.get("snippet")?.takeIf { it.isJsonPrimitive }?.asString?.let {
                        m.addProperty("snippet", cleanEmailText(it, 220))
                    }
                    m.get("body")?.takeIf { it.isJsonPrimitive }?.asString?.let {
                        m.addProperty("body", cleanEmailText(it, 360))
                    }
                    trimmed.add(m)
                }
            }
            copy.add("emails", trimmed)
            if (arr.size() > 5) copy.addProperty("truncated_count", arr.size() - 5)
        }
        return genericCompact(copy)
    }

    private fun trimArrayField(obj: JsonObject, field: String, maxItems: Int, maxStrLen: Int): JsonObject {
        val copy = obj.deepCopy()
        copy.getAsJsonArray(field)?.let { arr ->
            val trimmed = JsonArray()
            for (i in 0 until minOf(arr.size(), maxItems)) {
                val el = arr[i]
                if (el.isJsonObject) {
                    val item = el.asJsonObject.deepCopy()
                    item.keySet().toList().forEach { k ->
                        val v = item.get(k)
                        if (v.isJsonPrimitive && v.asJsonPrimitive.isString) {
                            val s = v.asString
                            if (s.length > maxStrLen) item.addProperty(k, s.take(maxStrLen - 1) + "…")
                        }
                    }
                    trimmed.add(item)
                } else {
                    trimmed.add(el)
                }
            }
            copy.add(field, trimmed)
            if (arr.size() > maxItems) copy.addProperty("truncated_${field}", arr.size() - maxItems)
        }
        return copy
    }

    private fun genericCompact(obj: JsonObject): JsonObject {
        val copy = obj.deepCopy()
        copy.keySet().toList().forEach { k ->
            val el = copy.get(k)
            when {
                el.isJsonPrimitive && el.asJsonPrimitive.isString -> {
                    val s = el.asString
                    if (s.length > MAX_STRING_CHARS) {
                        copy.addProperty(k, s.take(MAX_STRING_CHARS - 1) + "…")
                    }
                }
                el.isJsonArray && el.asJsonArray.size() > MAX_LIST_ITEMS -> {
                    val src = el.asJsonArray
                    val out = JsonArray()
                    for (i in 0 until MAX_LIST_ITEMS) out.add(src[i])
                    copy.add(k, out)
                    copy.addProperty("truncated_$k", src.size() - MAX_LIST_ITEMS)
                }
            }
        }
        if (copy.toString().length > MAX_JSON_CHARS) {
            copy.addProperty("compacted", true)
        }
        return copy
    }
}
