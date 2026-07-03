package com.poc.behavioralfraud.data.study

import android.content.Context
import android.util.Log
import com.google.gson.FieldNamingPolicy
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.poc.behavioralfraud.data.model.BehavioralSession
import com.poc.behavioralfraud.data.model.SessionMetadata
import com.poc.behavioralfraud.data.model.TransactionInfo
import com.poc.behavioralfraud.network.BackendClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream

/**
 * TASK-035 — study flavor: persists every raw behavioral session and ships it
 * to `POST /session/{sessionId}/raw`.
 *
 * Spool-first: the gzipped payload is written to disk BEFORE the upload
 * attempt. Study data is collected once and cannot be reproduced — a failed
 * upload (venue wifi, backend down) must never lose the session. Files are
 * deleted only after a 2xx response; [retryPending] re-drives leftovers and
 * is wired to the Study screen's Sync action (TASK-036).
 *
 * Privacy: [TransactionInfo] is redacted before serialization — raw payloads
 * carry event streams (timings, coordinates, lengths), never typed content.
 */
class RawSessionSink(
    private val context: Context,
    private val backendClient: BackendClient,
) {

    private val gson = GsonBuilder()
        .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
        .create()

    private fun spoolDir(): File =
        File(context.filesDir, SPOOL_DIR_NAME).apply { mkdirs() }

    suspend fun submit(
        session: BehavioralSession,
        metadata: SessionMetadata,
    ): Unit = withContext(Dispatchers.IO) {
        val redacted = session.copy(transaction = TransactionInfo("", "", ""))
        val payload = JsonObject().apply {
            addProperty("session_id", session.sessionId)
            add("metadata", gson.toJsonTree(metadata))
            add("session", gson.toJsonTree(redacted))
        }
        val bytes = gzip(gson.toJson(payload))

        // Spool BEFORE upload — the same bytes are the file and the body.
        val file = File(spoolDir(), "${session.sessionId}$SPOOL_EXT")
        file.writeBytes(bytes)
        Log.d(TAG, "Raw session spooled: ${file.name} (${bytes.size} bytes)")

        uploadSpoolFile(file)
    }

    /** Re-attempt every spooled session; returns how many remain unsent. */
    suspend fun retryPending(): Int = withContext(Dispatchers.IO) {
        listSpool().forEach { uploadSpoolFile(it) }
        pendingCount()
    }

    fun pendingCount(): Int = listSpool().size

    private fun listSpool(): List<File> =
        spoolDir().listFiles { f -> f.name.endsWith(SPOOL_EXT) }?.toList() ?: emptyList()

    private suspend fun uploadSpoolFile(file: File) {
        val sessionId = file.name.removeSuffix(SPOOL_EXT)
        try {
            backendClient.uploadRawSession(sessionId, file.readBytes())
            file.delete()
            Log.d(TAG, "Raw session uploaded + spool cleared: $sessionId")
        } catch (e: Exception) {
            // Keep the file — retryPending() / Sync button will re-drive it.
            Log.w(TAG, "Raw upload failed — kept in spool: ${file.name} (${e.message})")
        }
    }

    private fun gzip(json: String): ByteArray = ByteArrayOutputStream().use { bos ->
        GZIPOutputStream(bos).use { it.write(json.toByteArray(Charsets.UTF_8)) }
        bos.toByteArray()
    }

    private companion object {
        const val TAG = "RawSessionSink"
        const val SPOOL_DIR_NAME = "raw_sessions"
        const val SPOOL_EXT = ".json.gz"
    }
}
