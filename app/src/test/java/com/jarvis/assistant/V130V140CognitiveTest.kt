package com.jarvis.assistant

import com.jarvis.assistant.accessibility.action.SpeculativeActionRunner
import com.jarvis.assistant.core.v11.SelfVerificationEngine
import com.jarvis.assistant.core.v12.SelfLearningEngine
import com.jarvis.assistant.core.v12.SupervisorCoordinator
import com.jarvis.assistant.core.v13.ExecutionContract
import com.jarvis.assistant.core.v13.ExecutionOutcome
import com.jarvis.assistant.core.v13.ExecutionStatus
import com.jarvis.assistant.core.v13.FailureCategory
import com.jarvis.assistant.core.v14.CognitiveModeController
import com.jarvis.assistant.core.v14.ControlledSelfEvolutionAdvisor
import com.jarvis.assistant.core.v14.FutureSimulationEngine
import com.jarvis.assistant.core.v14.MetacognitionEngine
import com.jarvis.assistant.core.v14.MultiAgentDeliberation
import com.jarvis.assistant.core.v14.ThinkingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V130V140CognitiveTest {

    @Test
    fun executionContract_unknownIsNeverVerifiedSuccess() {
        val unknown = ExecutionOutcome("tap_item", ExecutionStatus.UNKNOWN, "Screen stalled")
        val ok = ExecutionOutcome("tap_item", ExecutionStatus.SUCCEEDED, "Verified")
        assertFalse(unknown.isVerifiedSuccess)
        assertTrue(ok.isVerifiedSuccess)
    }

    @Test
    fun executionContract_classifiesFailuresAccurately() {
        assertEquals(FailureCategory.BLOCKED_APP, ExecutionContract.classifyFailure("Blocked banking app"))
        assertEquals(FailureCategory.PERMISSION_DENIED, ExecutionContract.classifyFailure("user_confirmed required"))
        assertEquals(FailureCategory.TIMEOUT, ExecutionContract.classifyFailure("Request timed out"))
        assertTrue(ExecutionContract.isRetryable(FailureCategory.NETWORK))
        assertFalse(ExecutionContract.isRetryable(FailureCategory.PERMISSION_DENIED))
    }

    @Test
    fun selfVerificationAndSkydive_mapPartialAndStallToUnknown() {
        SelfVerificationEngine.clearForTest()
        val partial = SelfVerificationEngine.verifyAction("test_act", executedOk = true, evidenceConfirmed = false)
        assertEquals(ExecutionStatus.UNKNOWN, partial.executionStatus)

        val chainPause = SpeculativeActionRunner.ChainResult(false, 1, 2, false, true, "Confirmation needed")
        assertEquals(ExecutionStatus.WAITING_APPROVAL, chainPause.executionStatus)

        val chainStall = SpeculativeActionRunner.ChainResult(false, 2, 2, true, false, "Stalled")
        assertEquals(ExecutionStatus.UNKNOWN, chainStall.executionStatus)
    }

    @Test
    fun metacognition_neverManufacturesConfidenceOnContradiction() {
        val noEv = MetacognitionEngine.evaluate(evidenceCount = 0, contradictionCount = 0)
        assertTrue(noEv.shouldAskUser)
        assertTrue(noEv.missingEvidence)

        val contra = MetacognitionEngine.evaluate(evidenceCount = 3, contradictionCount = 2)
        assertTrue(contra.hasContradiction)
        assertTrue(contra.shouldAskUser)
        assertTrue(contra.scorePercent < 55)
    }

    @Test
    fun futureSimulation_prefersSaferReversibleLowCostPlan() {
        val risky = FutureSimulationEngine.PlanOption("p1", "Bulk Delete", 8, 0.4f, 0.8f, false, true)
        val safe = FutureSimulationEngine.PlanOption("p2", "Dry-Run Preview", 1, 0.05f, 0.05f, true, false)
        val res = FutureSimulationEngine.simulate(listOf(risky, safe))
        assertTrue(res.isPredictionOnly)
        assertEquals("p2", res.recommended?.id)
    }

    @Test
    fun multiAgentDeliberation_resolvesByEvidenceNotMajority() {
        val res = MultiAgentDeliberation.resolveByEvidence(
            listOf(
                MultiAgentDeliberation.AgentPosition(SupervisorCoordinator.SpecialistRole.RESEARCH, "Guess A", 2),
                MultiAgentDeliberation.AgentPosition(SupervisorCoordinator.SpecialistRole.SECURITY, "Unsafe", 10, contradictsSafety = true),
                MultiAgentDeliberation.AgentPosition(SupervisorCoordinator.SpecialistRole.MEMORY, "Verified B", 8)
            )
        )
        assertEquals(SupervisorCoordinator.SpecialistRole.MEMORY, res?.role)
    }

    @Test
    fun selfEvolutionAdvisor_neverAutoModifies() {
        SelfLearningEngine.clearForTest()
        SelfLearningEngine.recordOutcome("flaky_tool", false, "timeout")
        SelfLearningEngine.recordOutcome("flaky_tool", false, "timeout")
        val report = ControlledSelfEvolutionAdvisor.buildUpgradeReport()
        assertFalse(report.get("auto_modify_allowed").asBoolean)
        assertTrue(report.get("requires_user_approval").asBoolean)
        assertEquals(1, report.get("recurring_failure_count").asInt)
    }

    @Test
    fun thinkingModeController_switchesCleanly() {
        val m = CognitiveModeController.setMode(ThinkingMode.fromString("STRATEGIST"))
        assertEquals(ThinkingMode.STRATEGIST, m)
        assertTrue(m.allowMultiAgent)
    }
}
