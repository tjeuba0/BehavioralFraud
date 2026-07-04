package com.poc.behavioralfraud.data.study

import android.content.Context
import com.poc.behavioralfraud.data.model.BehavioralSession
import com.poc.behavioralfraud.data.model.SessionMetadata
import com.poc.behavioralfraud.network.BackendClient

/**
 * TASK-035 — production flavor: raw-session upload does NOT exist in
 * production-feel builds. This no-op keeps the orchestrator wiring identical
 * across flavors while guaranteeing no raw behavioral data ever leaves the
 * device outside a study build (privacy gate by source set, not by flag).
 */
@Suppress("UNUSED_PARAMETER")
class RawSessionSink(context: Context, backendClient: BackendClient) {

    suspend fun submit(session: BehavioralSession, metadata: SessionMetadata) {
        // no-op — production builds never persist or upload raw events
    }

    suspend fun retryPending(): Int = 0

    fun pendingCount(): Int = 0
}
