package com.example

import com.example.androidnative.accessibility.WindowStateTracker
import com.example.androidnative.privileged.PrivilegedToolRegistry
import com.example.core.security.SensitiveDataRedactor
import com.example.execution.ActionAuthorizationEngine
import com.example.execution.RiskLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentSubsystemUnitTest {

    @Test
    fun sensitiveDataRedactor_masksApiKeysTokensAndSensitiveFields() {
        val redacted = SensitiveDataRedactor.redactMap(
            mapOf(
                "api_key" to "sk-test-secret-1234567890",
                "password" to "hunter2",
                "message" to "Bearer eyJhbGciOiJIUzI1NiJ9.abc.def"
            )
        )
        assertEquals("[REDACTED]", redacted["api_key"])
        assertEquals("[REDACTED]", redacted["password"])
        assertTrue(redacted["message"].toString().contains("[REDACTED]"))
        assertFalse(redacted["message"].toString().contains("eyJhbGciOiJIUzI1NiJ9"))
    }

    @Test
    fun windowStateTracker_invalidatesStaleScreenIdAfterWindowChange() {
        val tracker = WindowStateTracker()
        val first = tracker.onWindowChanged("com.android.settings", "SettingsActivity")
        assertTrue(tracker.isScreenIdFresh(first.screenId))

        val second = tracker.onWindowChanged("com.android.chrome", "Main")
        assertFalse(tracker.isScreenIdFresh(first.screenId))
        assertTrue(tracker.isScreenIdFresh(second.screenId))
        assertTrue(second.version > first.version)
    }

    @Test
    fun actionAuthorizationEngine_requiresConfirmationForConsequentialActions() {
        val engine = ActionAuthorizationEngine()
        assertEquals(RiskLevel.LOW, engine.classifyRisk("get_battery_status"))
        assertEquals(RiskLevel.HIGH, engine.classifyRisk("send_message"))
        assertEquals(RiskLevel.HIGH, engine.classifyRisk("tap", "confirm purchase now"))
        assertEquals(RiskLevel.MEDIUM, engine.classifyRisk("open_app_settings"))
    }

    @Test
    fun privilegedToolRegistry_neverIncludesArbitraryShellExecution() {
        assertFalse(PrivilegedToolRegistry.ALLOWED_OPERATIONS.any { it.contains("shell") || it.contains("exec") })
        assertTrue(PrivilegedToolRegistry.ALLOWED_OPERATIONS.contains("get_device_security_posture"))
    }
}
