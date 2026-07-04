package com.poc.behavioralfraud.data.study

import com.poc.behavioralfraud.data.model.SessionType
import com.poc.behavioralfraud.data.model.StudyCondition

/**
 * TASK-036 — operator-selected labels for the NEXT behavioral session.
 *
 * Build instances via [of], which canonicalizes the participant IDs. The
 * impostor label is derived case-sensitively downstream
 * (SessionMetadata.isImpostorLabel: operatorId != targetProfileUserId), so raw
 * operator input like "p01" vs "P01" must be normalized at the single entry
 * point — otherwise a GENUINE session could be silently labeled impostor.
 */
data class StudySessionSpec(
    val operatorId: String,
    val targetProfileUserId: String,
    val sessionType: SessionType,
    val conditions: List<StudyCondition>,
) {
    companion object {
        /** Canonicalize participant IDs (trim + uppercase) at construction. */
        fun of(
            operatorId: String,
            targetProfileUserId: String,
            sessionType: SessionType,
            conditions: List<StudyCondition>,
        ): StudySessionSpec = StudySessionSpec(
            operatorId = operatorId.trim().uppercase(),
            targetProfileUserId = targetProfileUserId.trim().uppercase(),
            sessionType = sessionType,
            conditions = conditions,
        )
    }
}

/**
 * One-shot holder wiring the Study Session screen (Dev Menu) to the transfer
 * pipeline. The operator arms a spec, hands the device to the participant,
 * and the next completed transfer consumes it.
 *
 * ONE-SHOT is the labeling-hygiene rule of the study: [consume] clears the
 * spec so a follow-up session can never silently inherit the previous
 * participant's labels — an unarmed session falls back to PRODUCTION.
 *
 * Plain singleton (no DI — POC pattern). @Volatile is enough: single writer
 * (Dev Menu screen) and single reader (pipeline on Dispatchers.IO).
 */
object StudySessionConfig {

    @Volatile
    private var current: StudySessionSpec? = null

    /** Arm the next session with study labels. */
    fun arm(spec: StudySessionSpec) {
        current = spec
    }

    /** Read without consuming — for showing armed state in the Dev Menu. */
    fun peek(): StudySessionSpec? = current

    /** Take the spec for exactly one session; subsequent calls return null. */
    fun consume(): StudySessionSpec? {
        val spec = current
        current = null
        return spec
    }

    fun clear() {
        current = null
    }
}
