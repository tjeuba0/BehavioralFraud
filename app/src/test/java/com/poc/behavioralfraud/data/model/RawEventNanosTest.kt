package com.poc.behavioralfraud.data.model

import com.google.gson.FieldNamingPolicy
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * TASK-034 — raw events carry a monotonic `eventTimeNanos` alongside the
 * wall-clock `timestamp`. Defaults must stay 0L (backward compat for all
 * pre-existing call sites) and the field must serialize snake_case for the
 * raw-session upload payload (TASK-035).
 */
class RawEventNanosTest {

    private val gson = GsonBuilder()
        .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
        .create()

    @Test
    fun `nanos default to zero on all event types`() {
        val touch = TouchEvent(1L, 0, 1f, 2f, 0.1f, 0.1f, 1L, 1L)
        val text = TextChangeEvent(1L, "note", 0, 1, 1, false, false)
        val sensor = SensorEvent(1L, "accelerometer", 0f, 0f, 0f)
        val nav = NavigationEvent(1L, "field_focus", "note")

        assertEquals(0L, touch.eventTimeNanos)
        assertEquals(0L, text.eventTimeNanos)
        assertEquals(0L, sensor.eventTimeNanos)
        assertEquals(0L, nav.eventTimeNanos)
    }

    @Test
    fun `nanos serialize snake_case in raw session payload`() {
        val session = BehavioralSession(
            sessionId = "s-1",
            startTime = 100L,
            endTime = 200L,
            touchEvents = listOf(TouchEvent(1L, 0, 1f, 2f, 0.1f, 0.1f, 1L, 1L, eventTimeNanos = 111L)),
            textChangeEvents = emptyList(),
            sensorEvents = listOf(SensorEvent(1L, "gyroscope", 0f, 0f, 0f, eventTimeNanos = 222L)),
            navigationEvents = emptyList(),
            transaction = TransactionInfo("", "", ""),
            startTimeNanos = 1_000L,
            endTimeNanos = 2_000L,
        )

        val json = JsonParser.parseString(gson.toJson(session)).asJsonObject
        assertEquals(1_000L, json.get("start_time_nanos").asLong)
        assertEquals(2_000L, json.get("end_time_nanos").asLong)
        assertEquals(
            111L,
            json.getAsJsonArray("touch_events")[0].asJsonObject.get("event_time_nanos").asLong,
        )
        assertEquals(
            222L,
            json.getAsJsonArray("sensor_events")[0].asJsonObject.get("event_time_nanos").asLong,
        )
    }
}
