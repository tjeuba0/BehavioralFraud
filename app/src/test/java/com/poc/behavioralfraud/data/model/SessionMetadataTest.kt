package com.poc.behavioralfraud.data.model

import com.google.gson.FieldNamingPolicy
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import com.poc.behavioralfraud.integration.E2ETestFixtures
import com.poc.behavioralfraud.network.BackendClient
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * TASK-032 — SessionMetadata model + backend payload tests.
 *
 * The impostor label must be a logical consequence of operatorId vs
 * targetProfileUserId (never a hand-filled boolean), and every enroll/verify
 * payload must carry session_id + metadata in snake_case.
 */
class SessionMetadataTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var client: BackendClient

    private val gson = GsonBuilder()
        .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
        .create()

    private fun metadata(
        operatorId: String = "P01",
        targetProfileUserId: String = "P01",
        sessionType: SessionType = SessionType.GENUINE_VERIFY,
    ) = SessionMetadata(
        sessionId = "123e4567-e89b-12d3-a456-426614174000",
        schemaVersion = FEATURE_SCHEMA_VERSION,
        sessionType = sessionType,
        operatorId = operatorId,
        targetProfileUserId = targetProfileUserId,
        conditions = listOf(StudyCondition.SITTING, StudyCondition.ONE_HANDED),
        appVersion = "1.0-POC",
        deviceModel = "Pixel 8",
        screenDensityDpi = 420,
        eventCounts = mapOf("touch" to 47, "sensor" to 4200),
    )

    @Before
    fun setup() {
        mockWebServer = MockWebServer()
        mockWebServer.start()
        client = BackendClient(baseUrl = mockWebServer.url("/").toString())
    }

    @After
    fun teardown() {
        mockWebServer.shutdown()
    }

    // ── Label derivation ────────────────────────────────────────────────

    @Test
    fun `impostor label is true when operator differs from target profile`() {
        assertTrue(metadata(operatorId = "P02", targetProfileUserId = "P01").isImpostorLabel)
    }

    @Test
    fun `impostor label is false when operator matches target profile`() {
        assertFalse(metadata(operatorId = "P01", targetProfileUserId = "P01").isImpostorLabel)
    }

    // ── Serialization contract ──────────────────────────────────────────

    @Test
    fun `metadata serializes to snake_case with enum names`() {
        val json = JsonParser.parseString(gson.toJson(metadata())).asJsonObject

        assertEquals("123e4567-e89b-12d3-a456-426614174000", json.get("session_id").asString)
        assertEquals(FEATURE_SCHEMA_VERSION, json.get("schema_version").asInt)
        assertEquals("GENUINE_VERIFY", json.get("session_type").asString)
        assertEquals("P01", json.get("operator_id").asString)
        assertEquals("P01", json.get("target_profile_user_id").asString)
        assertEquals("SITTING", json.getAsJsonArray("conditions")[0].asString)
        assertEquals(420, json.get("screen_density_dpi").asInt)
        assertEquals(47, json.getAsJsonObject("event_counts").get("touch").asInt)
        // Derived label has no backing field — must NOT leak into the payload.
        assertFalse(json.has("is_impostor_label"))
    }

    // ── Backend payload wiring ──────────────────────────────────────────

    @Test
    fun `enrollSession payload carries session_id and metadata`() = runTest {
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"status":"pending","enrollment_count":1,"remaining":2}""")
        )

        client.enrollSession(E2ETestFixtures.TEST_USER_ID, E2ETestFixtures.enrollmentSession1, metadata())

        val body = JsonParser.parseString(mockWebServer.takeRequest().body.readUtf8()).asJsonObject
        assertEquals("123e4567-e89b-12d3-a456-426614174000", body.get("session_id").asString)
        assertEquals("P01", body.getAsJsonObject("metadata").get("operator_id").asString)
        assertTrue(body.has("session_features"))
    }

    @Test
    fun `verifyTransaction payload carries session_id and metadata`() = runTest {
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200)
                .setBody(
                    """{"risk_score":12,"risk_level":"LOW","anomalies":[],
                       "explanation":"ok","recommendation":"APPROVE"}"""
                )
        )

        client.verifyTransaction(
            E2ETestFixtures.TEST_USER_ID,
            E2ETestFixtures.samePersonVerification,
            E2ETestFixtures.baselineProfile,
            metadata(operatorId = "P02", targetProfileUserId = "P01"),
        )

        val body = JsonParser.parseString(mockWebServer.takeRequest().body.readUtf8()).asJsonObject
        assertTrue(body.has("session_id"))
        val meta = body.getAsJsonObject("metadata")
        assertEquals("P02", meta.get("operator_id").asString)
        assertEquals("P01", meta.get("target_profile_user_id").asString)
    }

    @Test
    fun `payload without metadata stays backward compatible`() = runTest {
        mockWebServer.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"status":"pending","enrollment_count":1,"remaining":2}""")
        )

        client.enrollSession(E2ETestFixtures.TEST_USER_ID, E2ETestFixtures.enrollmentSession1)

        val body = JsonParser.parseString(mockWebServer.takeRequest().body.readUtf8()).asJsonObject
        assertFalse(body.has("session_id"))
        assertFalse(body.has("metadata"))
        assertTrue(body.has("session_features"))
    }
}
