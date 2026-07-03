package com.poc.behavioralfraud.data.study

import android.content.Context
import com.google.gson.JsonParser
import com.poc.behavioralfraud.data.model.BehavioralSession
import com.poc.behavioralfraud.data.model.FEATURE_SCHEMA_VERSION
import com.poc.behavioralfraud.data.model.SessionMetadata
import com.poc.behavioralfraud.data.model.SessionType
import com.poc.behavioralfraud.data.model.TouchEvent
import com.poc.behavioralfraud.data.model.TransactionInfo
import com.poc.behavioralfraud.network.BackendClient
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.GZIPInputStream

/**
 * TASK-035 — study-flavor RawSessionSink: spool-first upload of gzipped raw
 * sessions. Study data is one-shot; a failed upload must keep the file, a 2xx
 * must clear it, and the payload must never contain transaction content.
 */
class RawSessionSinkTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var mockWebServer: MockWebServer
    private lateinit var sink: RawSessionSink

    private val session = BehavioralSession(
        sessionId = "session-abc",
        startTime = 100L,
        endTime = 90_100L,
        touchEvents = listOf(TouchEvent(150L, 0, 10f, 20f, 0.1f, 0.1f, 150L, 150L, 1_000L)),
        textChangeEvents = emptyList(),
        sensorEvents = emptyList(),
        navigationEvents = emptyList(),
        transaction = TransactionInfo("9704229999999", "5000000", "chuyen tien an trua"),
        startTimeNanos = 500L,
        endTimeNanos = 900L,
    )

    private val metadata = SessionMetadata(
        sessionId = "session-abc",
        schemaVersion = FEATURE_SCHEMA_VERSION,
        sessionType = SessionType.IMPOSTOR_TRIAL,
        operatorId = "P02",
        targetProfileUserId = "P01",
        conditions = emptyList(),
        appVersion = "1.0-POC-study",
        deviceModel = "Pixel 8",
        screenDensityDpi = 420,
        eventCounts = mapOf("touch" to 1),
    )

    @Before
    fun setup() {
        mockWebServer = MockWebServer()
        mockWebServer.start()

        val mockContext = mockk<Context>(relaxed = true)
        every { mockContext.filesDir } returns tempFolder.root

        sink = RawSessionSink(
            context = mockContext,
            backendClient = BackendClient(baseUrl = mockWebServer.url("/").toString()),
        )
    }

    @After
    fun teardown() {
        mockWebServer.shutdown()
    }

    @Test
    fun `successful upload clears the spool`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        sink.submit(session, metadata)

        assertEquals(0, sink.pendingCount())
        val request = mockWebServer.takeRequest()
        assertEquals("/session/session-abc/raw", request.path)
        assertEquals("gzip", request.getHeader("Content-Encoding"))
    }

    @Test
    fun `failed upload keeps the session spooled and retry re-drives it`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(500))

        sink.submit(session, metadata)
        assertEquals("spool must survive a failed upload", 1, sink.pendingCount())

        mockWebServer.takeRequest() // consume failed attempt
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        val remaining = sink.retryPending()

        assertEquals(0, remaining)
        assertEquals(0, sink.pendingCount())
        assertEquals("/session/session-abc/raw", mockWebServer.takeRequest().path)
    }

    @Test
    fun `payload gunzips to raw session with redacted transaction`() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        sink.submit(session, metadata)

        val body = mockWebServer.takeRequest().body.readByteArray()
        val json = GZIPInputStream(body.inputStream()).readBytes().toString(Charsets.UTF_8)
        val payload = JsonParser.parseString(json).asJsonObject

        assertEquals("session-abc", payload.get("session_id").asString)
        assertEquals("P02", payload.getAsJsonObject("metadata").get("operator_id").asString)

        val rawSession = payload.getAsJsonObject("session")
        assertEquals(500L, rawSession.get("start_time_nanos").asLong)
        assertEquals(
            1_000L,
            rawSession.getAsJsonArray("touch_events")[0].asJsonObject.get("event_time_nanos").asLong,
        )
        // Privacy gate: typed content must never reach the raw store.
        val tx = rawSession.getAsJsonObject("transaction")
        assertEquals("", tx.get("account_number").asString)
        assertEquals("", tx.get("amount").asString)
        assertEquals("", tx.get("note").asString)
        assertTrue("no transaction content anywhere in payload",
            !json.contains("9704229999999") && !json.contains("an trua"))
    }
}
