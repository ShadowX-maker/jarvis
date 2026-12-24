package com.jarvis.assistant.tools

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.data.JarvisConstants
import com.jarvis.assistant.data.JarvisMemoryStore
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.service.JarvisAccessibilityService
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dispatches all 26 tools with safety guards, 25-step budget, 3-repeat stuck check,
 * 5s timeout, cancel flag, and a 50-entry in-memory audit log (never logging typed text or keys).
 */
class ToolDispatcher(
    context: Context,
    private val prefs: JarvisPreferences,
    private val memoryStore: JarvisMemoryStore,
    private val onVoiceSwitched: (String) -> Unit
) {

    data class AuditEntry(val timestampMs: Long, val tool: String, val ok: Boolean)

    private val screenInspector = ScreenInspector(context.applicationContext)
    private val directTools = DirectTools(context.applicationContext)
    private val executor = Executors.newSingleThreadExecutor()

    private val cancelled = AtomicBoolean(false)
    private var stepsUsed = 0
    private var lastActionSignature = ""
    private var repeatCount = 0

    @Volatile
    private var imageSender: ((ByteArray) -> Unit)? = null

    private val auditLog = ArrayDeque<AuditEntry>(MAX_AUDIT_ENTRIES)

    fun setImageSender(sender: ((ByteArray) -> Unit)?) {
        imageSender = sender
    }

    fun resetTaskState() {
        cancelled.set(false)
        stepsUsed = 0
        lastActionSignature = ""
        repeatCount = 0
    }

    fun cancel() {
        cancelled.set(true)
    }

    fun isPhoneTaskTool(name: String): Boolean {
        return name in setOf(
            "inspect_screen", "see_screen", "tap", "type_text", "scroll", "press_key", "wait",
            "open_app", "open_url", "call_contact", "send_whatsapp_message", "send_sms"
        )
    }

    fun dispatch(name: String, args: JsonObject): JsonObject {
        if (cancelled.get()) {
            return recordAndReturn(name, fail("cancelled", "Stopped by user."))
        }

        if (name != "task_done" && stepsUsed >= MAX_STEPS) {
            return recordAndReturn(
                name,
                fail("step_limit", "Reached the 25-step task budget. Tell the user where you stopped.")
            )
        }

        val actionSig = buildRepeatSignature(name, args)
        if (actionSig == lastActionSignature && name != "wait" && name != "inspect_screen") {
            repeatCount++
            if (repeatCount >= 3) {
                return recordAndReturn(
                    name,
                    fail("stuck", "Repeated the same action 3 times. Try something else or ask the user.")
                )
            }
        } else {
            lastActionSignature = actionSig
            repeatCount = 1
        }

        if (name != "task_done") {
            stepsUsed++
        }

        val future = executor.submit(Callable { executeTool(name, args) })
        val result = try {
            future.get(TOOL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (_: TimeoutException) {
            future.cancel(true)
            fail("timeout", "Tool '$name' timed out after 5 seconds.")
        } catch (t: Throwable) {
            fail("tool_error", t.message ?: "Tool execution failed.")
        }

        return recordAndReturn(name, result)
    }

    fun getAuditSnapshot(): List<AuditEntry> = synchronized(auditLog) { auditLog.toList() }

    private fun executeTool(name: String, args: JsonObject): JsonObject {
        return when (name) {
            "inspect_screen" -> screenInspector.inspect()
            "see_screen" -> handleSeeScreen(args.str("question"))
            "tap" -> screenInspector.tap(
                number = args.int("number"),
                label = args.str("label"),
                mode = args.str("mode", "tap"),
                userConfirmed = args.bool("user_confirmed", false)
            )
            "type_text" -> screenInspector.typeText(
                number = args.int("number"),
                label = args.str("label"),
                text = args.str("text"),
                submit = args.bool("submit", false),
                clearFirst = args.bool("clear_first", false)
            )
            "scroll" -> screenInspector.scroll(
                direction = args.str("direction", "down"),
                amount = args.str("amount", "step")
            )
            "press_key" -> screenInspector.pressKey(args.str("key"))
            "wait" -> screenInspector.waitAndInspect(args.long("ms", 800L))

            "open_app" -> directTools.openApp(args.str("app_name"))
            "open_url" -> directTools.openUrl(args.str("url"))
            "media_control" -> directTools.mediaControl(args.str("action"))
            "set_volume" -> directTools.setVolume(
                percent = if (args.has("percent") && !args.get("percent").isJsonNull) args.int("percent") else null,
                direction = if (args.has("direction") && !args.get("direction").isJsonNull) args.str("direction") else null
            )
            "set_flashlight" -> directTools.setFlashlight(args.bool("on", false))
            "set_alarm" -> directTools.setAlarm(
                hour = args.int("hour", -1),
                minute = args.int("minute", -1),
                label = args.str("label").ifBlank { null }
            )
            "set_timer" -> directTools.setTimer(
                seconds = args.int("seconds", -1),
                label = args.str("label").ifBlank { null }
            )
            "call_contact" -> directTools.callContact(
                name = args.str("name"),
                userConfirmed = args.bool("user_confirmed", false)
            )
            "get_device_status" -> directTools.getDeviceStatus()
            "open_settings_panel" -> directTools.openSettingsPanel(args.str("panel"))
            "send_whatsapp_message" -> directTools.sendWhatsappMessage(
                recipient = args.str("recipient"),
                message = args.str("message")
            )
            "send_sms" -> directTools.sendSms(
                recipient = args.str("recipient"),
                message = args.str("message")
            )
            "remember_fact" -> handleRememberFact(args.str("fact"))
            "forget_fact" -> handleForgetFact(args.str("query"))
            "save_note" -> handleSaveNote(args.str("text"))
            "list_notes" -> handleListNotes()
            "delete_note" -> handleDeleteNote(args.int("id", -1))
            "set_voice" -> handleSetVoice(args.str("name"))
            "task_done" -> {
                val summary = args.str("summary")
                resetTaskState()
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("summary", summary)
                }
            }
            else -> fail("unknown_tool", "Unknown tool: $name")
        }
    }

    private fun handleSeeScreen(question: String): JsonObject {
        val service = JarvisAccessibilityService.instance
            ?: return fail("accessibility_off", "Phone control (Accessibility) must be turned on to see the screen.")
        val sender = imageSender
            ?: return fail("session_inactive", "Live vision stream is not ready yet.")

        val capture = service.captureScreenshotJpeg()
        return capture.fold(
            onSuccess = { (jpegBytes, pkg) ->
                sender(jpegBytes)
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("foreground_app", pkg)
                    addProperty("bytes_sent", jpegBytes.size)
                    if (question.isNotBlank()) {
                        addProperty("focus", question.trim())
                    }
                    addProperty("message", "Visual screenshot captured and streamed. Describe or answer based on the image frame.")
                }
            },
            onFailure = { err ->
                fail("vision_failed", err.message ?: "Could not capture screenshot.")
            }
        )
    }

    private fun handleRememberFact(fact: String): JsonObject {
        val result = memoryStore.rememberFact(fact)
        return result.fold(
            onSuccess = { saved ->
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("fact", saved)
                    addProperty("message", "Remembered.")
                }
            },
            onFailure = { err ->
                fail("memory_error", err.message ?: "Could not remember fact.")
            }
        )
    }

    private fun handleForgetFact(query: String): JsonObject {
        val removed = memoryStore.forgetFact(query)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("removed_count", removed)
            addProperty("message", if (removed > 0) "Forgot $removed matching fact(s)." else "No matching facts found.")
        }
    }

    private fun handleSaveNote(text: String): JsonObject {
        val result = memoryStore.saveNote(text)
        return result.fold(
            onSuccess = { note ->
                JsonObject().apply {
                    addProperty("ok", true)
                    addProperty("id", note.id)
                    addProperty("message", "Saved note #${note.id}.")
                }
            },
            onFailure = { err ->
                fail("note_error", err.message ?: "Could not save note.")
            }
        )
    }

    private fun handleListNotes(): JsonObject {
        val notes = memoryStore.getNotes()
        val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.US)
        val arr = JsonArray()
        for (note in notes.take(25)) {
            arr.add(
                JsonObject().apply {
                    addProperty("id", note.id)
                    addProperty("text", note.text)
                    addProperty("date", fmt.format(Date(note.createdAtMs)))
                }
            )
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", notes.size)
            add("notes", arr)
        }
    }

    private fun handleDeleteNote(id: Int): JsonObject {
        if (id <= 0) return fail("invalid_arg", "Provide a valid numeric note id.")
        val deleted = memoryStore.deleteNote(id)
        return if (deleted) {
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("message", "Deleted note #$id.")
            }
        } else {
            fail("note_not_found", "No note found with id #$id.")
        }
    }

    private fun handleSetVoice(rawName: String): JsonObject {
        val matched = JarvisConstants.ALL_VOICES.firstOrNull {
            it.equals(rawName.trim(), ignoreCase = true)
        } ?: return fail(
            "invalid_voice",
            "Voice must be one of: ${JarvisConstants.ALL_VOICES.joinToString(", ")}"
        )

        prefs.setVoice(matched)
        onVoiceSwitched(matched)
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("voice", matched)
            addProperty("message", "Voice switched to $matched.")
        }
    }

    private fun recordAndReturn(tool: String, result: JsonObject): JsonObject {
        val ok = result.get("ok")?.asBoolean ?: false
        synchronized(auditLog) {
            if (auditLog.size >= MAX_AUDIT_ENTRIES) {
                auditLog.removeFirst()
            }
            auditLog.addLast(AuditEntry(System.currentTimeMillis(), tool, ok))
        }
        return result
    }

    private fun buildRepeatSignature(name: String, args: JsonObject): String {
        // Never include typed text in any diagnostic or signature log.
        return when (name) {
            "type_text" -> "$name:${args.int("number")}:${args.str("label")}"
            else -> "$name:$args"
        }
    }

    private fun fail(error: String, hint: String): JsonObject {
        return JsonObject().apply {
            addProperty("ok", false)
            addProperty("error", error)
            addProperty("hint", hint)
        }
    }

    private fun JsonObject.str(key: String, default: String = ""): String {
        val el = get(key) ?: return default
        return if (el.isJsonNull) default else el.asString
    }

    private fun JsonObject.int(key: String, default: Int = 0): Int {
        val el = get(key) ?: return default
        return if (el.isJsonNull) default else runCatching { el.asInt }.getOrDefault(default)
    }

    private fun JsonObject.long(key: String, default: Long = 0L): Long {
        val el = get(key) ?: return default
        return if (el.isJsonNull) default else runCatching { el.asLong }.getOrDefault(default)
    }

    private fun JsonObject.bool(key: String, default: Boolean = false): Boolean {
        val el = get(key) ?: return default
        return if (el.isJsonNull) default else runCatching { el.asBoolean }.getOrDefault(default)
    }

    companion object {
        private const val MAX_STEPS = 25
        private const val TOOL_TIMEOUT_SECONDS = 5L
        private const val MAX_AUDIT_ENTRIES = 50
    }
}
