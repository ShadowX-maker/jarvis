package com.jarvis.assistant

import com.google.gson.JsonObject
import com.jarvis.assistant.tools.ToolRetryEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolRetryEngineTest {

    @Test
    fun retriesTransientReadToolTimeout() {
        val err = JsonObject().apply {
            addProperty("ok", false)
            addProperty("error", "timeout")
        }
        assertTrue(ToolRetryEngine.shouldRetry("get_weather", err))
    }

    @Test
    fun neverRetriesSensitiveCallOrSms() {
        val err = JsonObject().apply {
            addProperty("ok", false)
            addProperty("error", "timeout")
        }
        assertFalse(ToolRetryEngine.shouldRetry("call_contact", err))
        assertFalse(ToolRetryEngine.shouldRetry("send_sms", err))
        assertFalse(ToolRetryEngine.shouldRetry("send_whatsapp_message", err))
    }

    @Test
    fun enrichesAppNotFoundWithRecoveryHint() {
        val err = JsonObject().apply {
            addProperty("ok", false)
            addProperty("error", "app_not_found")
        }
        val enriched = ToolRetryEngine.enrichFailure("open_app", err, retried = false)
        assertTrue(enriched.has("recovery_hint"))
    }
}
