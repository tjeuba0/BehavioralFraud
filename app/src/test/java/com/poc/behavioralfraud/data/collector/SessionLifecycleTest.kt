package com.poc.behavioralfraud.data.collector

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Resources
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.BatteryManager
import android.util.DisplayMetrics
import com.poc.behavioralfraud.data.model.TransactionInfo
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Regression tests for the session end-timestamp lifecycle (Codex review
 * finding 1).
 *
 * Two invariants:
 *  1. After stopSession, the on-device feature vector and the raw session
 *     (getSession) agree on the session's end time → sessionDurationMs parity,
 *     which the server-side raw-recompute contract depends on.
 *  2. A second session in the SAME collector instance must not inherit the
 *     first session's end timestamp — otherwise sessionDurationMs goes
 *     negative on every transfer after the first without an app restart.
 */
class SessionLifecycleTest {

    private lateinit var collector: BehavioralCollector

    private companion object {
        const val ACTION_DOWN = 0
        const val ACTION_UP = 1
    }

    @Before
    fun setup() {
        val mockSensorManager = mockk<SensorManager>(relaxed = true)
        val mockAudioManager = mockk<AudioManager>(relaxed = true)
        val mockBatteryManager = mockk<BatteryManager>(relaxed = true)
        val mockPrefs = mockk<SharedPreferences>(relaxed = true)
        val mockPrefsEditor = mockk<SharedPreferences.Editor>(relaxed = true)
        val mockResources = mockk<Resources>(relaxed = true)
        every { mockResources.displayMetrics } returns DisplayMetrics().apply {
            widthPixels = 1080; heightPixels = 2340; density = 2.75f
        }

        val mockContext = mockk<Context>(relaxed = true)
        every { mockContext.getSystemService(Context.SENSOR_SERVICE) } returns mockSensorManager
        every { mockContext.getSystemService(Context.AUDIO_SERVICE) } returns mockAudioManager
        every { mockContext.getSystemService(Context.BATTERY_SERVICE) } returns mockBatteryManager
        every { mockContext.resources } returns mockResources
        every { mockContext.getSharedPreferences(any(), any()) } returns mockPrefs
        every { mockPrefs.edit() } returns mockPrefsEditor
        every { mockPrefsEditor.putLong(any(), any()) } returns mockPrefsEditor
        every { mockAudioManager.mode } returns AudioManager.MODE_NORMAL
        every { mockPrefs.getLong("lastSessionEndTimestamp", -1L) } returns -1L

        collector = BehavioralCollector(mockContext)
    }

    private fun tap(x: Float = 300f, y: Float = 800f) {
        val now = System.currentTimeMillis()
        collector.onTouchEvent(ACTION_DOWN, x, y, 0.5f, 10f, now, now)
        collector.onTouchEvent(ACTION_UP, x, y, 0.5f, 10f, now, now + 30)
    }

    @Test
    fun `features and raw session agree on end time after stopSession`() {
        collector.startSession()
        collector.onTextChanged("accountNumber", 0, 1)
        tap()
        collector.stopSession()

        val features = collector.extractFeatures()
        val raw = collector.getSession(TransactionInfo("", "", ""))

        // Parity contract: the duration the backend recomputes from the raw
        // stream must match the on-device feature vector.
        assertEquals(
            "features vs raw endTime mismatch",
            features.sessionDurationMs,
            raw.endTime - raw.startTime,
        )
    }

    @Test
    fun `second session does not inherit first session end time`() {
        // Session 1 completes and stamps sessionEndTime.
        collector.startSession()
        tap()
        collector.stopSession()

        // Session 2 starts fresh but is extracted BEFORE stopSession (the order
        // the pipeline used to use). Without the startSession reset this reads
        // session 1's stale end time → a negative duration.
        collector.startSession()
        tap()
        val features = collector.extractFeatures()

        assertTrue(
            "session 2 duration must be non-negative, got ${features.sessionDurationMs}",
            features.sessionDurationMs >= 0,
        )
    }

    @Test
    fun `touch eventTimeNanos derives from MotionEvent eventTime not processing clock`() {
        // TASK-038 / Codex finding 4: nanos must reflect the event's own time
        // (eventTime), so server recompute matches the on-device features which
        // use eventTime — not the clock read at handler-processing time.
        collector.startSession()
        val eventTimeMs = 123_456L
        collector.onTouchEvent(ACTION_DOWN, 100f, 200f, 0.5f, 10f, eventTimeMs, eventTimeMs)
        collector.stopSession()

        val touch = collector.getSession(TransactionInfo("", "", "")).touchEvents.first()
        assertEquals(eventTimeMs * 1_000_000L, touch.eventTimeNanos)
    }

    @Test
    fun `repeated start-stop cycles keep duration non-negative`() {
        repeat(3) {
            collector.startSession()
            tap()
            collector.stopSession()
            val features = collector.extractFeatures()
            assertTrue(
                "duration must be non-negative across cycles, got ${features.sessionDurationMs}",
                features.sessionDurationMs >= 0,
            )
        }
    }
}
