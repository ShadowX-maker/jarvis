package com.jarvis.assistant.live

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * Builds Gemini Live functionDeclarations for all 84 screen, vision, camera, lens, clock, live-time, maps, location, recent-chat, style-learner, tavily-search, driving-mode, cyber-guardian, memory, planning, skill, mode, focus, diagnostics, brain-dump, research, calendar, file, clipboard, contact, and call tools.
 */
object ToolDeclarations {

    fun buildFunctionDeclarations(allowedNames: Set<String>? = null): JsonArray {
        val raw = buildAllDeclarations()
        if (allowedNames == null) return compactArray(raw)
        val filtered = JsonArray()
        for (el in raw) {
            val obj = el.asJsonObject
            val name = obj.get("name")?.asString.orEmpty()
            if (name in allowedNames) filtered.add(obj)
        }
        return compactArray(filtered)
    }

    /** Trims verbose whitespace/filler sentences in tool descriptions to cut setup tokens safely. */
    fun compactDescription(text: String, maxChars: Int = 115): String {
        val single = text.replace(Regex("""\s+"""), " ").trim()
        if (single.length <= maxChars) return single
        val firstSentence = single.indexOf(". ")
        if (firstSentence in 28..maxChars) return single.substring(0, firstSentence + 1)
        return single.take(maxChars - 1).trimEnd() + "…"
    }

    private fun compactArray(src: JsonArray): JsonArray {
        val out = JsonArray()
        for (el in src) {
            val obj = el.asJsonObject.deepCopy()
            obj.get("description")?.takeIf { it.isJsonPrimitive }?.asString?.let {
                obj.addProperty("description", compactDescription(it, 115))
            }
            obj.getAsJsonObject("parameters")?.getAsJsonObject("properties")?.let { props ->
                props.keySet().toList().forEach { key ->
                    val pObj = props.getAsJsonObject(key)
                    pObj.get("description")?.takeIf { it.isJsonPrimitive }?.asString?.let { d ->
                        pObj.addProperty("description", compactDescription(d, 72))
                    }
                }
            }
            out.add(obj)
        }
        return out
    }

    private fun buildAllDeclarations(): JsonArray {
        return JsonArray().apply {
            add(decl("inspect_screen", "Inspect labeled interactive elements on the current screen."))

            add(
                decl(
                    "see_screen",
                    "Capture a visual screenshot of the current screen and send it to your vision stream. Use when the user asks what is on screen, about images/charts/memes/PDFs, or when inspect_screen shows unlabeled icons. Blocked on banking and password apps.",
                    props = mapOf(
                        "question" to prop("string", "Optional focus hint for what to look for")
                    )
                )
            )

            add(
                decl(
                    "tap",
                    "Tap or long-press an element from the latest inspect_screen list.",
                    props = mapOf(
                        "number" to prop("integer", "1-based element number from inspect_screen"),
                        "label" to prop("string", "Exact element label from inspect_screen"),
                        "mode" to prop("string", "tap or long_press", listOf("tap", "long_press")),
                        "user_confirmed" to prop("boolean", "True only after user confirms a risky action")
                    ),
                    required = listOf("number", "label")
                )
            )

            add(
                decl(
                    "type_text",
                    "Type text into an editable field from the latest inspect_screen list.",
                    props = mapOf(
                        "number" to prop("integer", "1-based element number"),
                        "label" to prop("string", "Exact element label"),
                        "text" to prop("string", "Text to type"),
                        "submit" to prop("boolean", "Whether to submit/enter after typing"),
                        "clear_first" to prop("boolean", "Whether to clear existing text first")
                    ),
                    required = listOf("number", "label", "text")
                )
            )

            add(
                decl(
                    "scroll",
                    "Scroll the current screen.",
                    props = mapOf(
                        "direction" to prop("string", "Scroll direction", listOf("down", "up", "left", "right")),
                        "amount" to prop("string", "step or page", listOf("step", "page"))
                    ),
                    required = listOf("direction")
                )
            )

            add(
                decl(
                    "press_key",
                    "Press a global navigation or IME key.",
                    props = mapOf(
                        "key" to prop("string", "Key name", listOf("back", "home", "recents", "notifications", "enter"))
                    ),
                    required = listOf("key")
                )
            )

            add(
                decl(
                    "wait",
                    "Wait briefly for a loading screen to settle and inspect it again.",
                    props = mapOf(
                        "ms" to prop("integer", "Milliseconds to wait (200..2500)")
                    ),
                    required = listOf("ms")
                )
            )

            add(
                decl(
                    "open_app",
                    "Launch an installed app by name.",
                    props = mapOf("app_name" to prop("string", "Display name of the app")),
                    required = listOf("app_name")
                )
            )

            add(
                decl(
                    "open_url",
                    "Open a web URL directly in the browser or target app.",
                    props = mapOf("url" to prop("string", "HTTP or HTTPS URL")),
                    required = listOf("url")
                )
            )

            add(
                decl(
                    "set_volume",
                    "Set or adjust media volume.",
                    props = mapOf(
                        "percent" to prop("integer", "Target volume 0..100"),
                        "direction" to prop("string", "up, down, mute, or unmute")
                    )
                )
            )

            add(
                decl(
                    "set_flashlight",
                    "Turn the device flashlight on or off.",
                    props = mapOf("on" to prop("boolean", "True for on, false for off")),
                    required = listOf("on")
                )
            )

            add(
                decl(
                    "set_alarm",
                    "Set an alarm in the native Clock app with optional repeat days, vibrate, and wake-up label. Always ask Boss first if AM/PM is genuinely ambiguous.",
                    props = mapOf(
                        "hour" to prop("integer", "24-hour format hour 0..23"),
                        "minute" to prop("integer", "Minute 0..59"),
                        "label" to prop("string", "Optional short label (e.g., Morning Wake-Up, College / Work, Gym)"),
                        "days" to stringArrayProp("Optional repeat days: MON, TUE, WED, THU, FRI, SAT, SUN"),
                        "vibrate" to prop("boolean", "Whether alarm should vibrate (default true)"),
                        "skip_ui" to prop("boolean", "True to set silently without leaving Clock app open (default true)")
                    ),
                    required = listOf("hour", "minute")
                )
            )

            add(
                decl(
                    "delete_alarm",
                    "Cancel/dismiss a matched alarm or open Clock alarms to delete all. If delete_all=true, ask Boss for verbal confirmation BEFORE passing user_confirmed=true.",
                    props = mapOf(
                        "hour" to prop("integer", "Optional 24-hour alarm hour 0..23"),
                        "minute" to prop("integer", "Optional alarm minute 0..59"),
                        "label" to prop("string", "Optional alarm label to match"),
                        "delete_all" to prop("boolean", "True only if Boss wants to remove all alarms"),
                        "user_confirmed" to prop("boolean", "Required true after verbal confirmation when delete_all=true")
                    )
                )
            )

            add(
                decl(
                    "snooze_alarm",
                    "Snooze the currently ringing alarm in the native Clock app."
                )
            )

            add(
                decl(
                    "dismiss_alarm",
                    "Dismiss a ringing or upcoming alarm by time, label, or next scheduled alarm.",
                    props = mapOf(
                        "hour" to prop("integer", "Optional 24-hour alarm hour 0..23"),
                        "minute" to prop("integer", "Optional alarm minute 0..59"),
                        "label" to prop("string", "Optional alarm label to match")
                    )
                )
            )

            add(
                decl(
                    "get_current_time",
                    "Get the real live current local device time, date, day of week, 12h/24h format, and timezone (e.g., IST / Asia/Kolkata). ALWAYS call this whenever Boss asks the time/date or sets a relative alarm/timer."
                )
            )

            add(
                decl(
                    "set_timer",
                    "Start a countdown timer.",
                    props = mapOf(
                        "seconds" to prop("integer", "Duration in seconds"),
                        "label" to prop("string", "Optional timer label")
                    ),
                    required = listOf("seconds")
                )
            )

            add(
                decl(
                    "open_maps_directions",
                    "Open Google Maps directions and start live turn-by-turn navigation between origin (default current_location) and destination.",
                    props = mapOf(
                        "origin" to prop("string", "Starting place/address or 'current_location' (default)"),
                        "destination" to prop("string", "Target place or address"),
                        "travel_mode" to prop(
                            "string",
                            "Travel mode",
                            listOf("driving", "two_wheeler", "transit", "walking")
                        ),
                        "avoid_tolls" to prop("boolean", "Avoid toll roads if true"),
                        "avoid_highways" to prop("boolean", "Avoid highways if true"),
                        "start_navigation" to prop("boolean", "Start turn-by-turn navigation immediately (default true)")
                    ),
                    required = listOf("destination")
                )
            )

            add(
                decl(
                    "get_current_location",
                    "Read Boss's current approximate GPS/network location and reverse-geocoded area/city/landmark without fabricating street names."
                )
            )

            add(
                decl(
                    "search_maps_place",
                    "Search nearby places or landmarks in Google Maps (e.g., 'petrol pump near me', 'nearest hospital', 'ATM', 'good cafe').",
                    props = mapOf(
                        "search_query" to prop("string", "Place or category query for Google Maps")
                    ),
                    required = listOf("search_query")
                )
            )

            add(
                decl(
                    "call_contact",
                    "Call a contact by name, relationship alias (e.g. Mom, Boss), fuzzy Indian spelling, or phone number.",
                    props = mapOf(
                        "name" to prop("string", "Contact name, alias, or phone number"),
                        "user_confirmed" to prop("boolean", "True after user confirms an uncalled contact"),
                        "sim_slot" to prop("integer", "Optional dual-SIM slot (1 or 2)")
                    ),
                    required = listOf("name")
                )
            )

            add(
                decl(
                    "set_voice",
                    "Switch Friday's voice to one of the 8 built-in voices.",
                    props = mapOf(
                        "name" to prop(
                            "string",
                            "Voice name",
                            listOf("Aoede", "Charon", "Kore", "Fenrir", "Puck", "Leda", "Orus", "Zephyr")
                        )
                    ),
                    required = listOf("name")
                )
            )

            add(
                decl(
                    "get_device_status",
                    "Get live device status including battery level, charging state, battery temperature, free/total storage, network type, media volume, and ringer mode."
                )
            )

            add(
                decl(
                    "open_settings_panel",
                    "Open a specific Android quick settings panel or system settings screen.",
                    props = mapOf(
                        "panel" to prop(
                            "string",
                            "Settings panel or page to open",
                            listOf(
                                "wifi",
                                "internet",
                                "bluetooth",
                                "sound",
                                "volume",
                                "display",
                                "brightness",
                                "battery",
                                "storage",
                                "dnd",
                                "location",
                                "airplane",
                                "accessibility",
                                "settings"
                            )
                        )
                    ),
                    required = listOf("panel")
                )
            )

            add(
                decl(
                    "send_whatsapp_message",
                    "Open WhatsApp with a pre-filled message draft for a contact name or phone number. Does not auto-send.",
                    props = mapOf(
                        "recipient" to prop("string", "Contact name or phone number"),
                        "message" to prop("string", "Message text to pre-fill"),
                        "user_confirmed" to prop("boolean", "True after Boss confirms in CAUTION mode or after external data")
                    ),
                    required = listOf("recipient", "message")
                )
            )

            add(
                decl(
                    "send_sms",
                    "Open the SMS app with a pre-filled message draft for a contact name or phone number. Does not auto-send.",
                    props = mapOf(
                        "recipient" to prop("string", "Contact name or phone number"),
                        "message" to prop("string", "SMS text to pre-fill"),
                        "user_confirmed" to prop("boolean", "True after Boss confirms in CAUTION mode or after external data")
                    ),
                    required = listOf("recipient", "message")
                )
            )

            add(
                decl(
                    "remember_fact",
                    "Save a short categorized personal fact, preference, goal, project, person, or stock watchlist item across future voice sessions. MUST be called whenever Boss says 'yaad rakh' / 'remember' / 'bhulna mat' or shares anything important. NEVER verbally claim you remembered something unless this tool returned ok=true.",
                    props = mapOf(
                        "fact" to prop("string", "Short plain-English or Hinglish fact to remember"),
                        "category" to prop(
                            "string",
                            "Optional memory category",
                            listOf("project", "people", "goal", "habit", "preference", "watchlist", "general")
                        )
                    ),
                    required = listOf("fact")
                )
            )

            add(
                decl(
                    "forget_fact",
                    "Remove any remembered facts matching a keyword or phrase.",
                    props = mapOf(
                        "query" to prop("string", "Keyword or phrase to forget"),
                        "user_confirmed" to prop("boolean", "True after Boss confirms")
                    ),
                    required = listOf("query")
                )
            )

            add(
                decl(
                    "save_note",
                    "Save a timestamped quick note locally on the phone.",
                    props = mapOf("text" to prop("string", "Note text to save")),
                    required = listOf("text")
                )
            )

            add(
                decl(
                    "list_notes",
                    "List saved quick notes with their IDs and text."
                )
            )

            add(
                decl(
                    "delete_note",
                    "Delete a saved quick note by its numeric ID.",
                    props = mapOf(
                        "id" to prop("integer", "Numeric note ID from list_notes"),
                        "user_confirmed" to prop("boolean", "True after Boss confirms")
                    ),
                    required = listOf("id")
                )
            )

            add(
                decl(
                    "get_notifications",
                    "Read recent non-sensitive notifications (automatically excludes banking/UPI/password apps and OTP codes). Requires Notification Access enabled in Settings.",
                    props = mapOf(
                        "limit" to prop("integer", "Maximum notifications to return (1..25, default 10)"),
                        "app_filter" to prop("string", "Optional app name or package filter, e.g. WhatsApp")
                    )
                )
            )

            add(
                decl(
                    "set_reminder",
                    "Schedule a local Friday reminder notification with Done and Snooze 10m buttons. Provide either minutes_from_now OR hour (0..23) + minute (0..59) + optional days_from_now.",
                    props = mapOf(
                        "text" to prop("string", "Reminder message to show"),
                        "minutes_from_now" to prop("integer", "Relative minutes from now (e.g. 30)"),
                        "hour" to prop("integer", "Local hour 0..23"),
                        "minute" to prop("integer", "Local minute 0..59"),
                        "days_from_now" to prop("integer", "Optional day offset (0=today, 1=tomorrow)")
                    ),
                    required = listOf("text")
                )
            )

            add(
                decl(
                    "list_reminders",
                    "List upcoming scheduled reminders with their IDs, text, and trigger time."
                )
            )

            add(
                decl(
                    "cancel_reminder",
                    "Cancel a scheduled reminder by its numeric ID.",
                    props = mapOf("id" to prop("integer", "Numeric reminder ID from list_reminders")),
                    required = listOf("id")
                )
            )

            add(
                decl(
                    "run_routine",
                    "Run a coordinated one-command routine: morning_briefing (device status + filtered notifications + reminders + notes), study_mode (quiet volume + focus timer + pending reminders), or night_mode (flashlight off + mute media + battery check).",
                    props = mapOf(
                        "routine" to prop(
                            "string",
                            "Routine name",
                            listOf("morning_briefing", "study_mode", "night_mode")
                        ),
                        "focus_minutes" to prop("integer", "Optional focus timer minutes for study_mode (default 25)")
                    ),
                    required = listOf("routine")
                )
            )

            add(
                decl(
                    "play_youtube",
                    "Open YouTube search results directly for a song, video, creator, or tutorial without manual screen tapping.",
                    props = mapOf("query" to prop("string", "Search query for YouTube")),
                    required = listOf("query")
                )
            )

            add(
                decl(
                    "get_weather",
                    "Get live current weather via Open-Meteo (temperature, feels-like, humidity, wind, condition). Pass city if the user names one; otherwise uses coarse device location.",
                    props = mapOf("city" to prop("string", "Optional city name, e.g. Ahmedabad or Mumbai"))
                )
            )

            add(
                decl(
                    "save_skill",
                    "Save a reusable custom skill (macro) of safe direct tools that the user can trigger later by name with run_skill. Allowed step tools only: set_volume, set_flashlight, open_settings_panel, set_timer, set_alarm, open_app, open_url, play_youtube, media_control, get_device_status, get_weather, list_notes, list_reminders, get_notifications.",
                    props = mapOf(
                        "name" to prop("string", "Short name for the skill, e.g. college mode"),
                        "description" to prop("string", "Optional brief description of what the skill does"),
                        "steps" to JsonObject().apply {
                            addProperty("type", "array")
                            addProperty("description", "Ordered list of 1..8 tool steps to run")
                            add(
                                "items",
                                JsonObject().apply {
                                    addProperty("type", "object")
                                    add(
                                        "properties",
                                        JsonObject().apply {
                                            add("tool", prop("string", "Allowed direct tool name"))
                                            add("args_json", prop("string", "JSON object string of arguments for that tool, e.g. {\"percent\":0}"))
                                        }
                                    )
                                    add(
                                        "required",
                                        JsonArray().apply { add("tool") }
                                    )
                                }
                            )
                        }
                    ),
                    required = listOf("name", "steps")
                )
            )

            add(
                decl(
                    "list_skills",
                    "List all saved custom skills with their descriptions and step tool names."
                )
            )

            add(
                decl(
                    "run_skill",
                    "Execute a saved custom skill by name, running its safe direct-tool steps sequentially.",
                    props = mapOf("name" to prop("string", "Name of the saved skill to run")),
                    required = listOf("name")
                )
            )

            add(
                decl(
                    "delete_skill",
                    "Delete a saved custom skill by name.",
                    props = mapOf(
                        "name" to prop("string", "Name of the saved skill to delete"),
                        "user_confirmed" to prop("boolean", "True after Boss confirms")
                    ),
                    required = listOf("name")
                )
            )

            add(
                decl(
                    "get_recent_conversation",
                    "Read recent voice conversation turns from the last 48 hours with relative timestamps (e.g., 15m ago, 2h ago) so you can recall exact past discussions across session restarts.",
                    props = mapOf(
                        "query" to prop("string", "Optional keyword to filter past turns"),
                        "minutes_ago" to prop("integer", "Optional lookback window in minutes (e.g., 30 for last 30 mins)"),
                        "limit" to prop("integer", "Max turns to return (default 15, max 30)")
                    )
                )
            )

            add(
                decl(
                    "get_style_profile",
                    "Read Friday's learned Smart Style & Tone profile for Boss (primary language blend, brevity preference, tone vibe, recurring words, and explicit style notes)."
                )
            )

            add(
                decl(
                    "set_style_preference",
                    "Save an explicit communication style preference for Boss (e.g., 'keep replies under 2 lines', 'more Gujarati mix', 'less teasing during work') or reset learned style stats.",
                    props = mapOf(
                        "preference" to prop("string", "Short style preference rule to apply going forward"),
                        "reset" to prop("boolean", "True to wipe all learned style stats and notes")
                    )
                )
            )

            add(
                decl(
                    "search_memory",
                    "Search saved episodic memories by keyword and/or category.",
                    props = mapOf(
                        "query" to prop("string", "Keyword to search in saved memories"),
                        "category" to prop(
                            "string",
                            "Optional category filter",
                            listOf("project", "people", "goal", "habit", "preference", "general")
                        )
                    )
                )
            )

            add(
                decl(
                    "get_daily_digest",
                    "Build a summary of today's progress: completed tasks, pending tasks, upcoming reminders, notes, memory count, and filtered notifications."
                )
            )

            add(
                decl(
                    "add_task",
                    "Add a checkable task to the user's Goal & Task Planner.",
                    props = mapOf(
                        "title" to prop("string", "Short actionable task title"),
                        "goal" to prop("string", "Optional goal group label, e.g. Exam Prep")
                    ),
                    required = listOf("title")
                )
            )

            add(
                decl(
                    "list_tasks",
                    "List tasks from the Goal & Task Planner with IDs, goal labels, and completion status.",
                    props = mapOf("include_done" to prop("boolean", "Whether to include completed tasks (default true)"))
                )
            )

            add(
                decl(
                    "complete_task",
                    "Mark a task complete by its numeric ID.",
                    props = mapOf("id" to prop("integer", "Numeric task ID from list_tasks")),
                    required = listOf("id")
                )
            )

            add(
                decl(
                    "delete_task",
                    "Delete a task by its numeric ID.",
                    props = mapOf(
                        "id" to prop("integer", "Numeric task ID from list_tasks"),
                        "user_confirmed" to prop("boolean", "True after Boss confirms")
                    ),
                    required = listOf("id")
                )
            )

            add(
                decl(
                    "plan_goal",
                    "Break a big goal into 1..10 ordered checkable task steps stored in the Goal & Task Planner.",
                    props = mapOf(
                        "goal" to prop("string", "Goal name, e.g. DSA Exam Prep"),
                        "steps" to JsonObject().apply {
                            addProperty("type", "array")
                            addProperty("description", "Ordered list of 1..10 step titles")
                            add("items", JsonObject().apply { addProperty("type", "string") })
                        }
                    ),
                    required = listOf("goal", "steps")
                )
            )

            add(
                decl(
                    "schedule_skill",
                    "Attach a recurring time/day prompt schedule to an already-saved custom skill. Posts a notification with a Run Now button.",
                    props = mapOf(
                        "name" to prop("string", "Name of an existing saved skill"),
                        "hour" to prop("integer", "Hour 0..23"),
                        "minute" to prop("integer", "Minute 0..59"),
                        "days" to prop("string", "daily, weekdays, weekends, or comma list like mon,wed,fri")
                    ),
                    required = listOf("name", "hour", "minute")
                )
            )

            add(
                decl(
                    "list_skill_schedules",
                    "List all recurring custom skill schedules with IDs, times, and days."
                )
            )

            add(
                decl(
                    "cancel_skill_schedule",
                    "Cancel a recurring custom skill schedule by its numeric ID.",
                    props = mapOf("id" to prop("integer", "Numeric schedule ID from list_skill_schedules")),
                    required = listOf("id")
                )
            )

            add(
                decl(
                    "get_clipboard_text",
                    "Read the current clipboard text on demand (automatically scrubs OTPs and payment card numbers)."
                )
            )

            add(
                decl(
                    "lookup_contact",
                    "Read-only contact lookup with relationship aliases (Mom, Dad, Boss) and fuzzy Indian-name matching. Returns matching names, phone numbers, email, and VIP flag.",
                    props = mapOf("query" to prop("string", "Contact name, alias, or number")),
                    required = listOf("query")
                )
            )

            add(
                decl(
                    "set_contact_alias",
                    "Save a relationship alias like Mom, Dad, Boss, or Bro pointing to a real contact name or phone number.",
                    props = mapOf(
                        "alias" to prop("string", "Short nickname or relationship, e.g. Mom"),
                        "contact_name" to prop("string", "Actual saved contact name or phone number")
                    ),
                    required = listOf("alias", "contact_name")
                )
            )

            add(
                decl(
                    "list_contact_aliases",
                    "List all saved relationship aliases."
                )
            )

            add(
                decl(
                    "delete_contact_alias",
                    "Remove a saved relationship alias.",
                    props = mapOf("alias" to prop("string", "Alias to remove")),
                    required = listOf("alias")
                )
            )

            add(
                decl(
                    "set_vip_contact",
                    "Mark a contact name or number as a VIP priority caller (bypasses quiet-hours silence for incoming call alerts).",
                    props = mapOf("name" to prop("string", "Contact name or phone number")),
                    required = listOf("name")
                )
            )

            add(
                decl(
                    "remove_vip_contact",
                    "Remove a contact from the VIP priority caller list.",
                    props = mapOf("name" to prop("string", "Contact name or phone number")),
                    required = listOf("name")
                )
            )

            add(
                decl(
                    "list_vip_contacts",
                    "List all VIP priority callers."
                )
            )

            add(
                decl(
                    "get_call_log",
                    "Read recent Android call log entries (opt-in READ_CALL_LOG) and detect repeated missed callers today.",
                    props = mapOf(
                        "limit" to prop("integer", "Maximum entries (1..30, default 10)"),
                        "filter" to prop("string", "Filter type", listOf("all", "missed", "incoming", "outgoing"))
                    )
                )
            )

            add(
                decl(
                    "whatsapp_call",
                    "Open WhatsApp for a confirmed voice or video call to a contact name, alias, or number. Requires explicit user confirmation.",
                    props = mapOf(
                        "recipient" to prop("string", "Contact name, alias, or phone number"),
                        "video" to prop("boolean", "True for video call, false for voice call"),
                        "user_confirmed" to prop("boolean", "True only after user confirms the call")
                    ),
                    required = listOf("recipient")
                )
            )

            add(
                decl(
                    "see_camera",
                    "Capture an on-demand photo snapshot from the phone camera and stream it to vision so you can inspect circuits, math problems, medicine strips, books, or real-world objects.",
                    props = mapOf("question" to prop("string", "Optional focus question about what to look for"))
                )
            )

            add(
                decl(
                    "schedule_callback",
                    "Schedule a callback reminder for a contact name or relationship alias (e.g. Mom, Boss) with optional reason and time.",
                    props = mapOf(
                        "contact" to prop("string", "Contact name, alias, or phone number"),
                        "minutes_from_now" to prop("integer", "Relative minutes from now (e.g. 30)"),
                        "hour" to prop("integer", "24-hour clock hour (0..23)"),
                        "minute" to prop("integer", "Minute (0..59)"),
                        "days_from_now" to prop("integer", "Days offset (0=today, 1=tomorrow)"),
                        "reason" to prop("string", "Optional callback reason")
                    ),
                    required = listOf("contact")
                )
            )

            add(
                decl(
                    "save_mode",
                    "Save a Place/Wi-Fi Mode (e.g. Home, College, Gym, Work) optionally linked to a Wi-Fi SSID, saved custom skill, and focus mode.",
                    props = mapOf(
                        "name" to prop("string", "Mode name"),
                        "wifi_ssid" to prop("string", "Optional Wi-Fi network name"),
                        "skill_name" to prop("string", "Optional saved custom skill to run when activated"),
                        "focus_enabled" to prop("boolean", "True to start a 45-min focus session on activation")
                    ),
                    required = listOf("name")
                )
            )

            add(
                decl(
                    "list_modes",
                    "List all saved Place/Wi-Fi modes and show which mode is active."
                )
            )

            add(
                decl(
                    "activate_mode",
                    "Activate a saved Place/Wi-Fi mode (runs its linked safe custom skill and starts focus mode if configured).",
                    props = mapOf("name" to prop("string", "Mode name to activate")),
                    required = listOf("name")
                )
            )

            add(
                decl(
                    "delete_mode",
                    "Delete a saved Place/Wi-Fi mode.",
                    props = mapOf(
                        "name" to prop("string", "Mode name to delete"),
                        "user_confirmed" to prop("boolean", "True after Boss confirms")
                    ),
                    required = listOf("name")
                )
            )

            add(
                decl(
                    "start_focus_mode",
                    "Start a Focus & Distraction Coach session (Tokna Engine) for a given number of minutes.",
                    props = mapOf(
                        "minutes" to prop("integer", "Duration in minutes (5..240, default 45)"),
                        "label" to prop("string", "Session label, e.g. DSA Study")
                    )
                )
            )

            add(
                decl(
                    "stop_focus_mode",
                    "Stop the currently active Focus Coach session."
                )
            )

            add(
                decl(
                    "check_focus_status",
                    "Check active Focus Coach session time left and opt-in UsageStats distraction alerts."
                )
            )

            add(
                decl(
                    "run_diagnostics",
                    "Run a suit-style phone diagnostics check: battery temp/health/voltage, RAM, storage, network, permissions, and noisy alert apps."
                )
            )

            add(
                decl(
                    "capture_brain_dump",
                    "Organize a rambling brain dump in one call by saving structured facts, tasks, notes, and optional reminder.",
                    props = mapOf(
                        "facts" to stringArrayProp("Short personal/project facts to remember"),
                        "tasks" to stringArrayProp("Actionable tasks to add"),
                        "notes" to stringArrayProp("Quick notes to save"),
                        "reminder_text" to prop("string", "Optional single reminder text"),
                        "reminder_minutes" to prop("integer", "Optional reminder minutes from now")
                    )
                )
            )

            add(
                decl(
                    "save_research_note",
                    "Compile and save a crisp titled research or study sheet into Quick Notes (and optionally save action items as tasks).",
                    props = mapOf(
                        "title" to prop("string", "Topic or sheet title"),
                        "summary" to prop("string", "Compiled crisp key points / comparison"),
                        "action_tasks" to stringArrayProp("Optional follow-up tasks from the research")
                    ),
                    required = listOf("title", "summary")
                )
            )

            add(
                decl(
                    "set_driving_mode",
                    "Turn Smart Driving Mode ON or OFF. When ON, visual cards are suppressed, replies stay ultra-short (1-2 punchy sentences), and safety overrides detail.",
                    props = mapOf("enabled" to prop("boolean", "True to enable Driving Mode, false to turn off")),
                    required = listOf("enabled")
                )
            )

            add(
                decl(
                    "check_scam_risk",
                    "Zero-Trust Cyber Guardian scan for suspicious links, unknown APKs, phishing messages, or fake stock-tip Telegram/WhatsApp groups.",
                    props = mapOf("text" to prop("string", "Message text, link, or tip to inspect")),
                    required = listOf("text")
                )
            )

            add(
                decl(
                    "tavily_search",
                    "Run live web search using the user's Tavily API key (for stock prices, market news, specs, dates, and verified sources). Falls back to Google Search grounding if no Tavily key is set.",
                    props = mapOf(
                        "query" to prop("string", "Specific search query"),
                        "include_images" to prop("boolean", "Include verified image URL if available")
                    ),
                    required = listOf("query")
                )
            )

            add(
                decl(
                    "run_goal_chain",
                    "Execute a multi-step goal macro from a single command. Presets: study_setup, morning_launch, work_focus, night_winddown, commute_ready. Sensitive tools (calls/SMS/WhatsApp/deletes) are blocked for confirmation.",
                    props = mapOf(
                        "goal" to prop("string", "Preset name (study_setup, morning_launch, work_focus, night_winddown, commute_ready) or custom goal label"),
                        "steps_json" to prop("string", "Optional JSON array of {tool, args} steps (max 8 safe steps)")
                    ),
                    required = listOf("goal")
                )
            )

            add(
                decl(
                    "index_docs_folder",
                    "Index text, markdown, CSV, JSON, and readable PDF text inside the user's SAF-selected Documents folder into the local on-device Document Brain."
                )
            )

            add(
                decl(
                    "search_doc_brain",
                    "Search the locally indexed Document Brain (SAF Documents & PDFs) for deadlines, facts, numbers, or notes by keyword question.",
                    props = mapOf("query" to prop("string", "Keywords or question to find in indexed documents")),
                    required = listOf("query")
                )
            )

            add(
                decl(
                    "scan_phishing_url",
                    "Deep-scan a suspicious URL, SMS, or phishing message using local heuristics, safe HTTP HEAD redirect expansion, Tavily reputation lookup, and AI verdict.",
                    props = mapOf("input" to prop("string", "Suspicious URL, SMS, or email text to analyze")),
                    required = listOf("input")
                )
            )

            add(
                decl(
                    "check_domain_osint",
                    "Inspect a domain's DNS IP addresses, SSL certificate validity/expiry, and optional web security reputation via Tavily.",
                    props = mapOf("domain" to prop("string", "Domain name or URL (e.g., example.com)")),
                    required = listOf("domain")
                )
            )

            add(
                decl(
                    "lockdown_mode",
                    "Emergency panic lockdown: silences media, clears clipboard secrets, locks screen via Accessibility when available, opens connectivity panel if needed, and logs a CRITICAL lockdown event.",
                    props = mapOf("user_confirmed" to prop("boolean", "True after Boss confirms"))
                )
            )

            add(
                decl(
                    "research_and_create_document",
                    "End-to-end parallel multi-agent pipeline: researches a topic via Tavily, structures a report via Groq/Gemini, builds a .pdf/.docx/.xlsx/.csv/.md file in Documents/FRIDAY/, shows an in-app preview card, and optionally prepares WhatsApp dispatch.",
                    props = mapOf(
                        "topic" to prop("string", "Topic to research and turn into a formatted report"),
                        "format" to prop("string", "Output format", listOf("pdf", "docx", "xlsx", "csv", "md")),
                        "whatsapp_recipient" to prop("string", "Optional contact name to share the document with on WhatsApp"),
                        "user_confirmed" to prop("boolean", "Pass true only after Boss confirms recipient and filename")
                    ),
                    required = listOf("topic")
                )
            )

            add(
                decl(
                    "create_document",
                    "Create a formatted .pdf, .docx, .xlsx, .csv, or .md document directly from provided title, summary, and bullet content inside Documents/FRIDAY/.",
                    props = mapOf(
                        "title" to prop("string", "Document title"),
                        "format" to prop("string", "Output format", listOf("pdf", "docx", "xlsx", "csv", "md")),
                        "summary" to prop("string", "Optional executive summary paragraph"),
                        "content" to prop("string", "Body text or newline-separated bullet points")
                    ),
                    required = listOf("title", "content")
                )
            )

            add(
                decl(
                    "send_whatsapp_document",
                    "Attach and send the latest generated document (or named file in Documents/FRIDAY/) to a WhatsApp contact via FileProvider. ALWAYS confirm exact recipient and filename with Boss before passing user_confirmed=true.",
                    props = mapOf(
                        "recipient" to prop("string", "Contact name, alias, or recent WhatsApp chat name"),
                        "file_query" to prop("string", "Optional filename/title hint; defaults to latest generated document"),
                        "caption" to prop("string", "Optional caption text"),
                        "user_confirmed" to prop("boolean", "Set true only after Boss confirms exact recipient and filename")
                    ),
                    required = listOf("recipient")
                )
            )

            add(
                decl(
                    "reply_whatsapp_quick",
                    "Send a zero-screen-flicker inline reply to an active WhatsApp notification via RemoteInput.",
                    props = mapOf(
                        "recipient" to prop("string", "Sender name or group name from recent WhatsApp notification"),
                        "message" to prop("string", "Reply text to send"),
                        "user_confirmed" to prop("boolean", "True after Boss confirms in CAUTION mode or after external data")
                    ),
                    required = listOf("recipient", "message")
                )
            )

            add(
                decl(
                    "summarize_whatsapp_unread",
                    "Summarize recent unread WhatsApp notifications cleanly without opening WhatsApp (sanitized against prompt injection).",
                    props = mapOf("limit" to prop("integer", "Maximum recent notifications to summarize (default 10)"))
                )
            )

            add(
                decl(
                    "check_app_integrity",
                    "Run IntegrityGuard tamper, APK signing certificate SHA-256, debugger, Frida/Xposed hooking, and root indicator checks."
                )
            )
            add(decl("check_trust_score", "Get the live Zero-Trust Session Score (0-100) and active posture (HIGH/CAUTION/STRICT)."))
            add(
                decl(
                    "ask_forensic_copilot",
                    "Ask the local DFIR investigator about recent suspicious activity, correlated incidents, or top security risk.",
                    props = mapOf("question" to prop("string", "Natural-language forensic question")),
                    required = listOf("question")
                )
            )
            add(decl("run_red_team_check", "Run safe in-memory synthetic phishing, prompt-injection, Digital Arrest, and integrity self-tests."))
            add(
                decl(
                    "analyze_scam_message",
                    "Analyze SMS/WhatsApp text locally for psychological manipulation (urgency, authority impersonation, secrecy/Digital Arrest).",
                    props = mapOf("text" to prop("string", "Message text to analyze")),
                    required = listOf("text")
                )
            )
            add(decl("get_predicted_risks", "Forecast pre-attack device exposure risks (OS patch age, risky perms, unfamiliar Wi-Fi)."))
            add(decl("run_threat_hunt", "Run hypothesis-driven local threat hunting (H1-H3) over recent security logs."))
            add(decl("explain_last_decision", "Explain the most recent autonomous security block or scope restriction from DecisionAuditTrail."))

            // --- v9.9 Autonomous File Manager & Archive Engine ---
            add(
                decl(
                    "create_folder",
                    "Create a folder (supports nested paths) inside Documents/Download/etc.",
                    props = mapOf(
                        "path_or_name" to prop("string", "Folder name or relative nested path"),
                        "parent_dir" to prop("string", "Parent directory alias (default: Documents)")
                    ),
                    required = listOf("path_or_name")
                )
            )
            add(
                decl(
                    "zip_files",
                    "Compress one or more files/folders into a .zip archive.",
                    props = mapOf(
                        "targets" to stringArrayProp("File names or paths to zip"),
                        "output_zip_name" to prop("string", "Output zip filename")
                    ),
                    required = listOf("targets", "output_zip_name")
                )
            )
            add(
                decl(
                    "unzip_file",
                    "Safely extract a .zip archive (Zip-Slip & Zip-Bomb protected).",
                    props = mapOf(
                        "zip_path_or_name" to prop("string", "Zip file name or absolute path"),
                        "destination_folder" to prop("string", "Target folder name or path (optional)")
                    ),
                    required = listOf("zip_path_or_name")
                )
            )
            add(
                decl(
                    "copy_or_move_files",
                    "Copy or move files to a destination folder.",
                    props = mapOf(
                        "targets" to stringArrayProp("File names or paths"),
                        "destination_folder" to prop("string", "Destination folder alias or path"),
                        "mode" to prop("string", "copy or move", listOf("copy", "move")),
                        "user_confirmed" to prop("boolean", "True only if user confirmed overwrite")
                    ),
                    required = listOf("targets", "destination_folder")
                )
            )
            add(
                decl(
                    "rename_file",
                    "Rename a file or folder.",
                    props = mapOf(
                        "target" to prop("string", "Current file name or path"),
                        "new_name" to prop("string", "New file name")
                    ),
                    required = listOf("target", "new_name")
                )
            )
            add(
                decl(
                    "delete_files",
                    "Safely delete files. STRICTLY blocked unless user_confirmed=true.",
                    props = mapOf(
                        "targets" to stringArrayProp("File names or paths to delete"),
                        "user_confirmed" to prop("boolean", "MUST be true only after explicit user confirmation")
                    ),
                    required = listOf("targets")
                )
            )
            add(
                decl(
                    "organize_folder",
                    "Preview or apply smart clutter sorting (PDFs, Images, APKs, Archives, Videos, Code).",
                    props = mapOf(
                        "folder" to prop("string", "Folder alias or path (default: Download)"),
                        "preview_only" to prop("boolean", "True for dry-run preview (default: true)")
                    )
                )
            )

            // --- v9.9 Smart Gallery Brain & Forensics ---
            add(
                decl(
                    "search_gallery",
                    "Offline semantic Hinglish/English search over indexed photos/screenshots.",
                    props = mapOf(
                        "query" to prop("string", "Natural query like 'kal wala screenshot' or 'bill'"),
                        "limit" to prop("integer", "Max results (default: 6)")
                    ),
                    required = listOf("query")
                )
            )
            add(decl("find_gallery_cleanup", "Find duplicate burst shots, blurry photos, and sensitive screenshots offline."))
            add(
                decl(
                    "convert_photo_to_notes",
                    "Convert OCR text from a whiteboard/notes photo into Markdown study notes.",
                    props = mapOf("photo_query" to prop("string", "Photo name, id, or keyword")),
                    required = listOf("photo_query")
                )
            )
            add(
                decl(
                    "inspect_photo_exif",
                    "Inspect photo EXIF metadata (camera, editor tag, GPS leak check).",
                    props = mapOf("photo_query" to prop("string", "Photo name, id, or keyword")),
                    required = listOf("photo_query")
                )
            )
            add(
                decl(
                    "strip_and_share_photo",
                    "Strip GPS/device EXIF metadata from a photo and open share sheet.",
                    props = mapOf("photo_query" to prop("string", "Photo name, id, or keyword")),
                    required = listOf("photo_query")
                )
            )
            add(
                decl(
                    "get_monthly_receipts",
                    "Summarize extracted payment receipts & bills from the local expense ledger.",
                    props = mapOf("month" to prop("string", "Optional month label"))
                )
            )

            // --- v9.9 Autonomous Storage Brain & Optimizer ---
            add(decl("analyze_storage", "Analyze device free/used storage breakdown and forecast days until low space."))
            add(decl("plan_safe_cleanup", "Build a confirm-gated safe cleanup plan (APKs, exact duplicates, junk, old downloads)."))
            add(
                decl(
                    "execute_cleanup",
                    "Execute a safe cleanup category. STRICTLY requires user_confirmed=true.",
                    props = mapOf(
                        "category" to prop("string", "Cleanup category name"),
                        "user_confirmed" to prop("boolean", "MUST be true only after explicit user confirmation")
                    ),
                    required = listOf("category")
                )
            )
            add(decl("find_cold_apps", "Rank large user apps unused for 30+ days (Storage ROI)."))
            add(decl("find_dev_junk", "Scan leftover .apk, .log, .tmp, and partial download junk safely."))

            // --- v10.0 Unified Action-Based Meta-Tools & Cross-Brain Pipelines ---
            add(
                decl(
                    "manage_files",
                    "Unified file/archive tool (action: create_folder|zip|unzip|preview_zip|copy|move|rename|delete|organize|quarantine).",
                    props = mapOf(
                        "action" to prop("string", "File action", listOf("create_folder", "zip", "unzip", "preview_zip", "copy", "move", "rename", "delete", "organize", "quarantine")),
                        "targets" to stringArrayProp("File names or paths"),
                        "destination" to prop("string", "Destination folder or archive name"),
                        "name" to prop("string", "New name for rename/folder"),
                        "preview_only" to prop("boolean", "Dry-run preview flag (default: true)"),
                        "user_confirmed" to prop("boolean", "MUST be true for delete/quarantine/overwrite")
                    ),
                    required = listOf("action")
                )
            )
            add(
                decl(
                    "manage_gallery",
                    "Unified gallery tool (action: search|cleanup|to_notes|exif|strip_share|receipts).",
                    props = mapOf(
                        "action" to prop("string", "Gallery action", listOf("search", "cleanup", "to_notes", "exif", "strip_share", "receipts")),
                        "query" to prop("string", "Photo query or keyword"),
                        "limit" to prop("integer", "Max results (default: 6)")
                    ),
                    required = listOf("action")
                )
            )
            add(
                decl(
                    "manage_storage",
                    "Unified storage tool (action: analyze|plan|cleanup|cold_apps|dev_junk).",
                    props = mapOf(
                        "action" to prop("string", "Storage action", listOf("analyze", "plan", "cleanup", "cold_apps", "dev_junk")),
                        "category" to prop("string", "Cleanup category name"),
                        "user_confirmed" to prop("boolean", "MUST be true for cleanup")
                    ),
                    required = listOf("action")
                )
            )
            add(
                decl(
                    "inspect_dropped_file",
                    "Cross-Brain security check for a dropped .apk/.zip (double-extension & Zip-Slip preview without extracting).",
                    props = mapOf("target" to prop("string", "File name or path")),
                    required = listOf("target")
                )
            )
            add(
                decl(
                    "run_ui_chain",
                    "Run fast Skydive local UI action chain (max 4 steps) with BlockedApps guard, destructive-label guard, ScreenInspector diffing, and Vision stall fallback.",
                    props = mapOf(
                        "goal" to prop("string", "High-level UI goal"),
                        "steps" to stringArrayProp("Ordered step commands: tap:<label>, type:<label>=<text>, scroll:up|down, back, home (max 4)"),
                        "steps_hint" to stringArrayProp("Alias for steps (backward-compatible)"),
                        "target_package" to prop("string", "Optional target app package to verify or launch"),
                        "allow_vision_fallback" to prop("boolean", "Escalate to low-res Vision after 2 stalls (default: true)"),
                        "user_confirmed" to prop("boolean", "MUST be true before tapping destructive/payment labels (Pay, Place Order, Checkout, Delete, Uninstall, Send, ₹)")
                    ),
                    required = listOf("goal")
                )
            )
            // --- v10.2 Autonomous Commerce & Smart Payment Router ---
            add(
                decl(
                    "order_food",
                    "Compare Zomato vs Swiggy cart & coupons for a food query; strictly stops at CheckoutApprovalSheet.",
                    props = mapOf(
                        "query" to prop("string", "Dish or restaurant query"),
                        "platform" to prop("string", "compare, zomato, or swiggy", listOf("compare", "zomato", "swiggy")),
                        "user_confirmed" to prop("boolean", "True only after Boss approves checkout")
                    ),
                    required = listOf("query")
                )
            )
            add(
                decl(
                    "shop_product",
                    "Find best Amazon/Flipkart/Blinkit deal with rating filter & price-history check; stops at CheckoutApprovalSheet.",
                    props = mapOf(
                        "query" to prop("string", "Product name/model"),
                        "platform" to prop("string", "compare, amazon, flipkart, or blinkit", listOf("compare", "amazon", "flipkart", "blinkit")),
                        "max_price" to prop("number", "Optional max price in INR"),
                        "min_rating" to prop("number", "Minimum star rating (default: 4.0)"),
                        "user_confirmed" to prop("boolean", "True only after Boss approves checkout")
                    ),
                    required = listOf("query")
                )
            )
            add(
                decl(
                    "recommend_payment",
                    "Recommend smartest payment method (offers, amount tier, trust posture & COD safety).",
                    props = mapOf(
                        "merchant" to prop("string", "Merchant name"),
                        "amount" to prop("number", "Order total in INR"),
                        "available_offers" to prop("string", "Optional comma-separated offers e.g. 'GPay:50, HDFC Card:200'")
                    ),
                    required = listOf("merchant", "amount")
                )
            )
            // --- v10.4 Autonomous Reply & Communication Brain ---
            add(
                decl(
                    "set_autoreply_mode",
                    "Configure autonomous reply mode, allowed context modes (DRIVING/STUDY/SLEEP), and AUTO_SAFE toggle.",
                    props = mapOf(
                        "enabled" to prop("boolean", "Enable/disable auto-reply brain"),
                        "allowed_modes" to stringArrayProp("Modes allowing AUTO_SAFE (default: DRIVING, STUDY, SLEEP)"),
                        "allow_auto_safe" to prop("boolean", "Allow routine whitelisted pings")
                    ),
                    required = listOf("enabled")
                )
            )
            add(
                decl(
                    "draft_reply",
                    "Create a tone-matched reply draft for a contact/thread with safety tiering and action hints.",
                    props = mapOf(
                        "contact_or_thread" to prop("string", "Contact name or thread key"),
                        "incoming_text" to prop("string", "Incoming message text"),
                        "instruction" to prop("string", "Optional custom reply instruction")
                    ),
                    required = listOf("contact_or_thread")
                )
            )
            add(
                decl(
                    "send_approved_reply",
                    "Approve and dispatch a pending reply draft. STRICTLY requires user_confirmed=true for DRAFT_CONFIRM/BLOCK_MANUAL.",
                    props = mapOf(
                        "draft_id" to prop("string", "Draft ID to send"),
                        "user_confirmed" to prop("boolean", "MUST be true after Boss confirms")
                    ),
                    required = listOf("draft_id")
                )
            )
            add(decl("list_pending_replies", "List pending reply drafts and urgent VIP breakthroughs."))
            // --- v11.0 Adaptive Autonomous AI Brain ---
            add(decl("v11_cognitive_status", "Report v11.0 operating mode, battery/thermal/RAM status, diagnostics, and predicted next action."))
            add(
                decl(
                    "v11_set_mode",
                    "Switch F.R.I.D.A.Y. operating mode (ECO, BALANCED, ADVANCED, GUARDIAN, AUTONOMOUS).",
                    props = mapOf("mode" to prop("string", "Operating mode", listOf("ECO", "BALANCED", "ADVANCED", "GUARDIAN", "AUTONOMOUS"))),
                    required = listOf("mode")
                )
            )
            add(
                decl(
                    "v11_route_query",
                    "Run v11.0 CognitiveCore intent analysis + IntelligentToolRouter local-first routing plan.",
                    props = mapOf("query" to prop("string", "User request to analyze")),
                    required = listOf("query")
                )
            )
            add(decl("v11_run_diagnostics", "Run self-diagnostic health check across Accessibility, API key, Battery/Thermal, and Storage."))
            // --- v12.0 Adaptive Personal Intelligence System ---
            add(decl("v12_situation_frame", "Capture unified situational snapshot combining ContextMode, OperatingMode, Trust score, battery/thermal, and active app."))
            add(
                decl(
                    "v12_coordinate_goal",
                    "Delegate a high-level goal through SupervisorCoordinator to specialist roles (RESEARCH, SECURITY, AUTOMATION, MEMORY, PLANNING).",
                    props = mapOf("goal" to prop("string", "Goal or task to coordinate")),
                    required = listOf("goal")
                )
            )
            add(decl("v12_improvement_report", "Generate top-3 continuous improvement recommendations from SelfLearningEngine failures and live diagnostics."))
            // --- v14.0 Cognitive Singularity Core ---
            add(
                decl(
                    "v14_set_thinking_mode",
                    "Switch v14.0 Cognitive Thinking Mode (QUICK, DEEP_THINK, INVESTIGATE, STRATEGIST, GUARDIAN, PREDICTIVE, AUTONOMOUS).",
                    props = mapOf("mode" to prop("string", "Thinking mode", listOf("QUICK", "DEEP_THINK", "INVESTIGATE", "STRATEGIST", "GUARDIAN", "PREDICTIVE", "AUTONOMOUS"))),
                    required = listOf("mode")
                )
            )
            add(decl("v14_cognitive_brief", "Return active v14.0 thinking mode, active mission ExecutionStatus, and live situational frame."))
            add(decl("v14_evolution_report", "Generate read-only Controlled Self-Evolution recommendations (never modifies code silently)."))
            // --- PROJECT PHANTOM (Public-Source Professional OSINT) ---
            add(
                decl(
                    "phantom_investigate",
                    "Run a bounded public-source professional OSINT investigation (no private dossiers, no face ID). Requires consent_confirmed=true.",
                    props = mapOf(
                        "full_name" to prop("string", "Full name of public professional or organization"),
                        "organization" to prop("string", "Company or organization for disambiguation"),
                        "role" to prop("string", "Role or title"),
                        "profile_url" to prop("string", "Optional public profile URL"),
                        "depth" to prop("string", "Scan depth", listOf("QUICK_SCAN", "STANDARD", "DEEP_INVESTIGATION")),
                        "consent_confirmed" to prop("boolean", "MUST be true after explicit user confirmation")
                    ),
                    required = listOf("full_name", "consent_confirmed")
                )
            )
            add(decl("phantom_list", "List saved PROJECT PHANTOM investigations."))
            add(
                decl(
                    "phantom_ask",
                    "Answer a question grounded strictly in a saved PROJECT PHANTOM investigation dossier.",
                    props = mapOf(
                        "investigation_id" to prop("string", "Saved investigation ID"),
                        "question" to prop("string", "Question to answer from saved evidence")
                    ),
                    required = listOf("investigation_id", "question")
                )
            )
            add(
                decl(
                    "phantom_export_pdf",
                    "Export the 23-section PROJECT PHANTOM public-source OSINT PDF report.",
                    props = mapOf("investigation_id" to prop("string", "Saved investigation ID")),
                    required = listOf("investigation_id")
                )
            )
            add(
                decl(
                    "phantom_delete",
                    "Permanently delete a saved PROJECT PHANTOM investigation. Requires user_confirmed=true.",
                    props = mapOf(
                        "investigation_id" to prop("string", "Investigation ID to delete"),
                        "user_confirmed" to prop("boolean", "MUST be true after Boss confirmation")
                    ),
                    required = listOf("investigation_id", "user_confirmed")
                )
            )

            add(
                decl(
                    "get_active_context_mode",
                    "Report the current Smart Context mode (NORMAL, HOME, STUDY, WORK, DRIVING, FOCUS, MEDIA), last trigger source, and active Geo-Fence / Bluetooth rule counts."
                )
            )

            add(
                decl(
                    "reset_context_mode",
                    "Override the active Geo-Fence or Bluetooth context mode back to NORMAL and turn off DND if permitted."
                )
            )

            add(decl("lock_phone", "Lock the device screen via Accessibility (keeps fingerprint/face unlock active)."))
            add(
                decl(
                    "control_music",
                    "Control Spotify or inbuilt Music app even with the screen off: play, pause, toggle, next, previous, stop, exact seek_to, relative seek_relative, or status.",
                    props = mapOf(
                        "action" to prop("string", "Action to perform", listOf("play", "pause", "toggle", "next", "previous", "stop", "seek_to", "seek_relative", "status", "search_play")),
                        "app" to prop("string", "Optional player name: spotify or default"),
                        "position_seconds" to prop("number", "Exact seek position in seconds (e.g., 90 for dedh minute)"),
                        "delta_seconds" to prop("number", "Relative seek delta in seconds (e.g., -15 or 30)"),
                        "query" to prop("string", "Optional song/artist query for cold-launch playback")
                    ),
                    required = listOf("action")
                )
            )
            add(
                decl(
                    "run_swarm",
                    "Decompose a complex multi-part request (3-5 tasks) into a parallel DAG and run independent sub-agents concurrently.",
                    props = mapOf("command" to prop("string", "Full multi-part user command to decompose and execute")),
                    required = listOf("command")
                )
            )
            add(
                decl(
                    "run_agentic_goal",
                    "Run an autonomous multi-step PLAN -> ACT -> VERIFY -> RECOVER workflow for dependent cross-app goals (e.g., find email PDF, summarize, draft WhatsApp).",
                    props = mapOf("goal" to prop("string", "Natural-language multi-step goal for the autonomous agentic brain")),
                    required = listOf("goal")
                )
            )
            add(
                decl(
                    "get_triage_briefing",
                    "Get zero-token triaged notification briefing (VIP/URGENT/CHAT; mutes promos, redacts OTPs).",
                    props = mapOf("limit" to prop("integer", "Max recent notifications (default 12)"))
                )
            )
            add(decl("rag_index_now", "Index saved notes and Documents/FRIDAY text files offline into SQLite RAG chunks."))
            add(
                decl(
                    "rag_search",
                    "Search offline Personal Knowledge RAG and return top 3 compact chunks (0 API tokens).",
                    props = mapOf(
                        "query" to prop("string", "Topic or question keywords"),
                        "top_k" to prop("integer", "Chunks to return (1-5, default 3)")
                    ),
                    required = listOf("query")
                )
            )
            add(decl("habit_suggestions", "List repeated habit patterns (3+ hits) suggested as reusable skills."))
            add(
                decl(
                    "run_workflow_template",
                    "Run a pre-built cross-app workflow template (morning_command, college_focus, research_to_whatsapp, meeting_prep).",
                    props = mapOf(
                        "template_id" to prop("string", "Template ID", listOf("morning_command", "college_focus", "research_to_whatsapp", "meeting_prep")),
                        "param" to prop("string", "Optional topic or person name")
                    ),
                    required = listOf("template_id")
                )
            )
            add(
                decl(
                    "analyze_screenshot_text",
                    "Extract amounts, order IDs, OTP flags, and phishing URL risks from screenshot/clipboard text locally.",
                    props = mapOf("text" to prop("string", "Extracted text to analyze")),
                    required = listOf("text")
                )
            )
            add(
                decl(
                    "log_expense",
                    "Log an expense locally in SQLite (no banking app access). Accepts amount_inr or debit/receipt text.",
                    props = mapOf(
                        "amount_inr" to prop("number", "Expense amount in INR"),
                        "merchant" to prop("string", "Merchant or description"),
                        "category" to prop("string", "Optional category (Food, Travel, Shopping, Bills, Study, Other)"),
                        "text" to prop("string", "Optional SMS/receipt text to parse"),
                        "note" to prop("string", "Optional short note")
                    )
                )
            )
            add(decl("expense_summary", "Get current month's local expense total and top spending category."))
            add(decl("get_weekly_report", "Get zero-API/cache savings percentage, Eco Mode state, RAG chunk count, and habit count."))
            add(
                decl(
                    "set_eco_mode",
                    "Toggle manual Eco Mode (prioritizes zero-token cache and low-cost routing).",
                    props = mapOf("enabled" to prop("boolean", "true to force Eco Mode ON, false for AUTO")),
                    required = listOf("enabled")
                )
            )
            add(
                decl(
                    "arm_sentry_guard",
                    "Arm anti-touch Sentry Guard with an 8-second grace countdown (use when Boss says 'charge mein rakh raha hoon dhyaan rakhna', 'watch my phone', etc.)."
                )
            )
            add(
                decl(
                    "disarm_sentry_guard",
                    "Disarm Sentry Guard and return a summary of any intruder events recorded while Boss was away."
                )
            )
            add(
                decl(
                    "sentry_status",
                    "Check current Sentry Guard state (DISARMED/ARMING_GRACE/ARMED/TRIGGERED) and intruder event count."
                )
            )
            add(
                decl(
                    "run_screen_macro",
                    "Run a deterministic zero-token local screen macro (back, home, recents, notifications, quick settings, dismiss popup, scroll top, scroll bottom).",
                    props = mapOf("command" to prop("string", "Macro command name")),
                    required = listOf("command")
                )
            )
            add(
                decl(
                    "prepare_ride",
                    "Prepare a pre-filled Uber, Ola, or Rapido ride (never confirms final booking or payment).",
                    props = mapOf(
                        "provider" to prop("string", "uber, ola, rapido, or auto_best", listOf("uber", "ola", "rapido", "auto_best")),
                        "pickup" to prop("string", "Pickup location label or my_location"),
                        "destination" to prop("string", "Drop location name or saved zone"),
                        "compare_prices" to prop("boolean", "Attempt fare comparison when asked for cheapest ride"),
                        "user_confirmed" to prop("boolean", "True after Boss confirms in CAUTION mode or after external data")
                    ),
                    required = listOf("destination")
                )
            )
            add(
                decl(
                    "gmail_read",
                    "Read and summarize unread or searched Gmail messages (untrusted external data only).",
                    props = mapOf(
                        "query" to prop("string", "Gmail search query, default is:unread"),
                        "max_results" to prop("integer", "Maximum emails to fetch (1-15)")
                    )
                )
            )
            add(
                decl(
                    "gmail_draft_send",
                    "Draft an email and send via Gmail API ONLY after explicit confirmation (user_confirmed=true).",
                    props = mapOf(
                        "to" to prop("string", "Recipient email address"),
                        "subject" to prop("string", "Email subject"),
                        "body" to prop("string", "Plain text body"),
                        "user_confirmed" to prop("boolean", "Must be true only after explicit user confirmation")
                    ),
                    required = listOf("to", "subject", "body")
                )
            )
            add(
                decl(
                    "drive_search",
                    "Search files inside the user's connected Google Drive.",
                    props = mapOf(
                        "query" to prop("string", "Filename keyword to search"),
                        "max_results" to prop("integer", "Max results (1-20)")
                    ),
                    required = listOf("query")
                )
            )
            add(
                decl(
                    "drive_upload_file",
                    "Upload a local file into the FRIDAY folder in Google Drive.",
                    props = mapOf(
                        "local_path" to prop("string", "Absolute path to local file"),
                        "mime_type" to prop("string", "Optional MIME type"),
                        "user_confirmed" to prop("boolean", "True after Boss confirms in CAUTION mode")
                    ),
                    required = listOf("local_path")
                )
            )
            add(
                decl(
                    "calendar_list_events",
                    "List upcoming events from connected Google Calendar.",
                    props = mapOf("days_ahead" to prop("integer", "Days ahead to inspect (1-30)"))
                )
            )
            add(
                decl(
                    "calendar_create_event",
                    "Create a new event inside connected Google Calendar.",
                    props = mapOf(
                        "title" to prop("string", "Event title"),
                        "start_iso" to prop("string", "ISO-8601 start dateTime"),
                        "end_iso" to prop("string", "ISO-8601 end dateTime"),
                        "description" to prop("string", "Optional description")
                    ),
                    required = listOf("title", "start_iso", "end_iso")
                )
            )
            add(
                decl(
                    "find_local_file",
                    "Smart fuzzy search across device PDFs, docs, spreadsheets, audio, images, videos, APKs, folders, and installed apps.",
                    props = mapOf(
                        "query" to prop("string", "Natural search query"),
                        "category" to prop("string", "Optional category: pdf, document, spreadsheet, text, audio_music, image, video, apk, folder, app, any"),
                        "recency_hint" to prop("string", "Optional recency hint like aaj, kal, latest")
                    ),
                    required = listOf("query")
                )
            )
            add(
                decl(
                    "open_local_item",
                    "Open a local file URI or launch an installed app package found via find_local_file.",
                    props = mapOf(
                        "uri_or_package" to prop("string", "File URI or app package name"),
                        "mime_type" to prop("string", "Optional MIME type")
                    ),
                    required = listOf("uri_or_package")
                )
            )
            add(
                decl(
                    "find_and_send_whatsapp",
                    "Find a local file and resolve a WhatsApp recipient in parallel, then share via FileProvider ONLY after explicit confirmation (user_confirmed=true).",
                    props = mapOf(
                        "query" to prop("string", "File search query"),
                        "category" to prop("string", "Optional category filter"),
                        "recipient_name" to prop("string", "Contact name or alias"),
                        "user_confirmed" to prop("boolean", "Must be true only after confirming exact filename, size, and recipient")
                    ),
                    required = listOf("query", "recipient_name")
                )
            )

            add(
                decl(
                    "task_done",
                    "Mark the multi-step phone task complete and reset the step budget.",
                    props = mapOf("summary" to prop("string", "Short plain-English summary")),
                    required = listOf("summary")
                )
            )
        }
    }

    private fun decl(
        name: String,
        description: String,
        props: Map<String, JsonObject> = emptyMap(),
        required: List<String> = emptyList()
    ): JsonObject {
        return JsonObject().apply {
            addProperty("name", name)
            addProperty("description", description)
            if (props.isNotEmpty()) {
                val params = JsonObject().apply {
                    addProperty("type", "object")
                    val propObj = JsonObject()
                    for ((k, v) in props) propObj.add(k, v)
                    add("properties", propObj)
                    if (required.isNotEmpty()) {
                        val reqArr = JsonArray()
                        required.forEach { reqArr.add(it) }
                        add("required", reqArr)
                    }
                }
                add("parameters", params)
            }
        }
    }

    private fun prop(
        type: String,
        description: String,
        enumValues: List<String>? = null
    ): JsonObject {
        return JsonObject().apply {
            addProperty("type", type)
            addProperty("description", description)
            if (!enumValues.isNullOrEmpty()) {
                val arr = JsonArray()
                enumValues.forEach { arr.add(it) }
                add("enum", arr)
            }
        }
    }

    private fun stringArrayProp(description: String): JsonObject {
        return JsonObject().apply {
            addProperty("type", "array")
            addProperty("description", description)
            add("items", JsonObject().apply { addProperty("type", "string") })
        }
    }
}
