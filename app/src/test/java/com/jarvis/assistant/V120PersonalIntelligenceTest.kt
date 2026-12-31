package com.jarvis.assistant

import com.jarvis.assistant.core.v11.CognitiveIntent
import com.jarvis.assistant.core.v12.AutonomousProblemSolver
import com.jarvis.assistant.core.v12.GoalIntelligenceEngine
import com.jarvis.assistant.core.v12.PersonalDigitalTwin
import com.jarvis.assistant.core.v12.SelfLearningEngine
import com.jarvis.assistant.core.v12.SupervisorCoordinator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V120PersonalIntelligenceTest {

    @Test
    fun goalIntelligenceReplansFailedStepAndTracksProgress() {
        var goal = GoalIntelligenceEngine.ManagedGoal(
            goalId = "g1",
            title = "Ship build",
            steps = listOf(
                GoalIntelligenceEngine.GoalStep("s1", "Compile", fallbackTitle = "Clean & rebuild"),
                GoalIntelligenceEngine.GoalStep("s2", "Upload APK")
            )
        )
        assertEquals(0, goal.progressPercent)
        goal = GoalIntelligenceEngine.replanOnObstacle(goal, "s1")
        assertEquals("Clean & rebuild", goal.steps.first().title)
        assertEquals(GoalIntelligenceEngine.StepState.REPLANNED, goal.steps.first().state)

        goal = GoalIntelligenceEngine.markStepDone(goal, "s1")
        assertEquals(50, goal.progressPercent)
        goal = GoalIntelligenceEngine.markStepDone(goal, "s2")
        assertEquals(100, goal.progressPercent)
    }

    @Test
    fun selfLearningDetectsRecurringFailures() {
        SelfLearningEngine.clearForTest()
        SelfLearningEngine.recordOutcome("tap_send", success = false, errorHint = "missing node")
        SelfLearningEngine.recordOutcome("tap_send", success = false, errorHint = "timeout")
        SelfLearningEngine.recordOutcome("open_app", success = true)

        val problems = SelfLearningEngine.getRecurringProblemActions()
        assertEquals(1, problems.size)
        assertTrue(problems.first().contains("tap_send"))
    }

    @Test
    fun supervisorDelegatesAndProblemSolverPrefersLowRisk() {
        val secPlan = SupervisorCoordinator.delegate("Audit APK", CognitiveIntent.SECURITY_CHECK)
        assertEquals(SupervisorCoordinator.SpecialistRole.SECURITY, secPlan.leadAgent)
        assertTrue(secPlan.requiresSafetyReview)

        val picked = AutonomousProblemSolver.selectSafestSolution(
            listOf(
                AutonomousProblemSolver.CandidateSolution("a", "Wipe app data", effectivenessScore = 90, riskLevel = 80),
                AutonomousProblemSolver.CandidateSolution("b", "Retry cache clear", effectivenessScore = 80, riskLevel = 10)
            )
        )
        assertEquals("b", picked?.id)
    }

    @Test
    fun digitalTwinPeakWindowWorks() {
        val profile = PersonalDigitalTwin.TwinProfile(peakWorkStartHour = 18, peakWorkEndHour = 23)
        assertTrue(PersonalDigitalTwin.isInPeakWorkWindow(profile, 20))
        assertFalse(PersonalDigitalTwin.isInPeakWorkWindow(profile, 10))
    }
}
