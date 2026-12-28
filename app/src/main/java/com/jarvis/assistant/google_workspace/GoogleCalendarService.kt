package com.jarvis.assistant.google_workspace

import android.net.Uri
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.core.HttpClientPool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Google Calendar REST v3 service for reading upcoming events and creating new ones via voice.
 */
class GoogleCalendarService(private val auth: GoogleAuthManager) {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun isoUtc(ms: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(ms))
    }

    suspend fun listEvents(daysAhead: Int = 2, maxResults: Int = 10): JsonObject = withContext(Dispatchers.IO) {
        val token = auth.getValidAccessToken() ?: return@withContext notConnected()
        val now = System.currentTimeMillis()
        val end = now + daysAhead.coerceIn(1, 30) * 86_400_000L
        val url = "https://www.googleapis.com/calendar/v3/calendars/primary/events" +
            "?singleEvents=true&orderBy=startTime&maxResults=${maxResults.coerceIn(1, 25)}" +
            "&timeMin=${Uri.encode(isoUtc(now))}&timeMax=${Uri.encode(isoUtc(end))}"
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token").build()

        runCatching {
            HttpClientPool.researchClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext errorJson("gcal_http_${resp.code}", "Calendar read failed (HTTP ${resp.code}).")
                val items = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                    .getAsJsonArray("items") ?: JsonArray()
                val arr = JsonArray()
                items.forEach { el ->
                    val o = el.asJsonObject
                    val startObj = o.getAsJsonObject("start")
                    val endObj = o.getAsJsonObject("end")
                    val safeSummary = com.jarvis.assistant.agents.PromptGuardAgent.sanitize(
                        o.get("summary")?.asString.orEmpty(), "gcal_summary", 180
                    ).text
                    val safeLocation = com.jarvis.assistant.agents.PromptGuardAgent.sanitize(
                        o.get("location")?.asString.orEmpty(), "gcal_location", 120
                    ).text
                    arr.add(JsonObject().apply {
                        addProperty("id", o.get("id")?.asString.orEmpty())
                        addProperty("summary", safeSummary)
                        addProperty("start", startObj?.get("dateTime")?.asString ?: startObj?.get("date")?.asString.orEmpty())
                        addProperty("end", endObj?.get("dateTime")?.asString ?: endObj?.get("date")?.asString.orEmpty())
                        addProperty("location", safeLocation)
                    })
                }
                auth.markSyncedNow()
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("count", arr.size())
                    add("events", arr)
                }
            }
        }.getOrElse { err ->
            errorJson("gcal_error", err.message ?: "Calendar read failed.")
        }
    }

    suspend fun createEvent(
        title: String,
        startIso: String,
        endIso: String,
        description: String = ""
    ): JsonObject = withContext(Dispatchers.IO) {
        if (title.isBlank() || startIso.isBlank() || endIso.isBlank()) {
            return@withContext errorJson("missing_fields", "Title, startIso, and endIso are required.")
        }
        val token = auth.getValidAccessToken() ?: return@withContext notConnected()
        val payload = JsonObject().apply {
            addProperty("summary", title.trim())
            if (description.isNotBlank()) addProperty("description", description.trim())
            add("start", JsonObject().apply { addProperty("dateTime", startIso.trim()) })
            add("end", JsonObject().apply { addProperty("dateTime", endIso.trim()) })
        }
        val req = Request.Builder()
            .url("https://www.googleapis.com/calendar/v3/calendars/primary/events")
            .header("Authorization", "Bearer $token")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()

        runCatching {
            HttpClientPool.researchClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext errorJson("gcal_create_http_${resp.code}", "Calendar event creation failed (HTTP ${resp.code}).")
                val o = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                auth.markSyncedNow()
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("id", o.get("id")?.asString.orEmpty())
                    addProperty("summary", o.get("summary")?.asString.orEmpty())
                    addProperty("htmlLink", o.get("htmlLink")?.asString.orEmpty())
                    addProperty("message", "Event \"$title\" added to Google Calendar, Boss.")
                }
            }
        }.getOrElse { err ->
            errorJson("gcal_create_error", err.message ?: "Calendar create failed.")
        }
    }

    private fun notConnected() = errorJson(
        "google_not_connected",
        "Connect your Google account in Settings -> Connected Apps -> Google Workspace first."
    )

    private fun errorJson(code: String, msg: String) = JsonObject().apply {
        addProperty("ok", false)
        addProperty("code", code)
        addProperty("message", msg)
    }
}
