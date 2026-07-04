package com.poc.behavioralfraud.data.study

import com.poc.behavioralfraud.data.model.SessionMetadata
import com.poc.behavioralfraud.data.model.SessionType
import com.poc.behavioralfraud.data.model.StudyCondition
import com.poc.behavioralfraud.ui.screens.transfer.PipelineBranch
import com.poc.behavioralfraud.ui.screens.transfer.selectPipelineBranch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TASK-036 — study routing rules:
 *  - StudySessionConfig is ONE-SHOT: labels can never leak to a second session
 *  - enroll-vs-verify branches on sessionType in study mode, on local profile
 *    presence in production mode
 */
class StudySessionRoutingTest {

    private fun spec(type: SessionType, operator: String = "P02", target: String = "P01") =
        StudySessionSpec(
            operatorId = operator,
            targetProfileUserId = target,
            sessionType = type,
            conditions = listOf(StudyCondition.SITTING),
        )

    @After
    fun teardown() {
        StudySessionConfig.clear()
    }

    // ── One-shot semantics ──────────────────────────────────────────────

    @Test
    fun `consume returns the armed spec exactly once`() {
        val armed = spec(SessionType.IMPOSTOR_TRIAL)
        StudySessionConfig.arm(armed)

        assertEquals(armed, StudySessionConfig.consume())
        assertNull("second session must NOT inherit the labels", StudySessionConfig.consume())
    }

    @Test
    fun `peek shows armed state without consuming`() {
        val armed = spec(SessionType.GENUINE_ENROLL, operator = "P01", target = "P01")
        StudySessionConfig.arm(armed)

        assertEquals(armed, StudySessionConfig.peek())
        assertEquals("peek must not consume", armed, StudySessionConfig.consume())
    }

    @Test
    fun `unarmed config yields null`() {
        assertNull(StudySessionConfig.consume())
    }

    // ── Pipeline branch selection ───────────────────────────────────────

    @Test
    fun `study GENUINE_ENROLL routes to study enrollment regardless of local profile`() {
        val s = spec(SessionType.GENUINE_ENROLL, operator = "P01", target = "P01")
        assertEquals(PipelineBranch.STUDY_ENROLL, selectPipelineBranch(s, hasLocalProfile = false))
        assertEquals(PipelineBranch.STUDY_ENROLL, selectPipelineBranch(s, hasLocalProfile = true))
    }

    @Test
    fun `study non-enroll types route to study verify regardless of local profile`() {
        for (type in listOf(
            SessionType.GENUINE_VERIFY, SessionType.IMPOSTOR_TRIAL, SessionType.ATTACK_SCRIPT,
        )) {
            val s = spec(type)
            assertEquals(PipelineBranch.STUDY_VERIFY, selectPipelineBranch(s, hasLocalProfile = false))
            assertEquals(PipelineBranch.STUDY_VERIFY, selectPipelineBranch(s, hasLocalProfile = true))
        }
    }

    @Test
    fun `production branches on local profile presence`() {
        assertEquals(PipelineBranch.PROD_ENROLL, selectPipelineBranch(null, hasLocalProfile = false))
        assertEquals(PipelineBranch.PROD_VERIFY, selectPipelineBranch(null, hasLocalProfile = true))
    }

    // ── Participant ID canonicalization (Codex finding 3) ───────────────

    /** Build the metadata the pipeline would derive from a spec. */
    private fun metadataFor(spec: StudySessionSpec) = SessionMetadata(
        sessionId = "s", schemaVersion = 2, sessionType = spec.sessionType,
        operatorId = spec.operatorId, targetProfileUserId = spec.targetProfileUserId,
        conditions = spec.conditions, appVersion = "", deviceModel = "",
        screenDensityDpi = 0, eventCounts = emptyMap(),
    )

    @Test
    fun `factory canonicalizes casing so same participant is not labeled impostor`() {
        // Operator "p01" and target "P01" are the same person typed differently.
        val spec = StudySessionSpec.of("p01", "P01", SessionType.GENUINE_ENROLL, emptyList())

        assertEquals("P01", spec.operatorId)
        assertEquals("P01", spec.targetProfileUserId)
        assertFalse(
            "same participant must NOT derive an impostor label",
            metadataFor(spec).isImpostorLabel,
        )
    }

    @Test
    fun `factory trims surrounding whitespace before comparison`() {
        val spec = StudySessionSpec.of("  P02 ", "P01", SessionType.IMPOSTOR_TRIAL, emptyList())

        assertEquals("P02", spec.operatorId)
        assertTrue(
            "distinct participants still derive an impostor label",
            metadataFor(spec).isImpostorLabel,
        )
    }
}
