package com.poc.behavioralfraud.fixtures

import com.google.gson.FieldNamingPolicy
import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.poc.behavioralfraud.data.collector.computeBaseFeatures
import com.poc.behavioralfraud.data.collector.computeCognitiveAdvanced
import com.poc.behavioralfraud.data.collector.computeExtendedSensorFeatures
import com.poc.behavioralfraud.data.collector.computeHesitationCategory
import com.poc.behavioralfraud.data.collector.computeKeystrokeEnhanced
import com.poc.behavioralfraud.data.collector.computeMotionAdvanced
import com.poc.behavioralfraud.data.collector.computeMotionEnhanced
import com.poc.behavioralfraud.data.collector.computeNavigationEnhanced
import com.poc.behavioralfraud.data.collector.computeTouchEnhanced
import com.poc.behavioralfraud.data.collector.computeTouchMicroBiometrics
import com.poc.behavioralfraud.data.collector.stdDev
import com.poc.behavioralfraud.data.model.BehavioralFeatures
import com.poc.behavioralfraud.data.model.FEATURE_SCHEMA_VERSION
import com.poc.behavioralfraud.data.model.NavigationEvent
import com.poc.behavioralfraud.data.model.SensorEvent
import com.poc.behavioralfraud.data.model.TextChangeEvent
import com.poc.behavioralfraud.data.model.TouchEvent
import com.poc.behavioralfraud.data.scorer.LocalScoreRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * TASK-037 — Golden fixtures: the executable specification handed to the AI
 * team. Each scenario is a deterministic raw event stream (`fixtures/
 * raw_events_<name>.json`) with the exact feature vector this Kotlin client
 * computes from it (`fixtures/expected_features_<name>.json`).
 *
 * A server-side (Python) reimplementation is correct iff it maps every raw
 * fixture to its expected vector. This test keeps the Kotlin side honest:
 * whenever feature computation changes, parity fails here and regenerating
 * the fixtures becomes an explicit, reviewed act.
 *
 * Regeneration: delete the files under `fixtures/` and run this test once —
 * missing fixtures are (re)generated from the scenario builders below, then
 * subsequent runs verify. Commit the regenerated files together with a
 * FEATURE_SCHEMA_VERSION bump if semantics changed.
 */
class FixtureParityTest {

    private val gson = GsonBuilder()
        .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
        .setPrettyPrinting()
        .create()

    // ─────────────────────────────────────────────────────────────────────
    // Raw fixture format — what the AI team parses
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Session-level inputs + raw event streams. `density`/`screenWidthPx` are
     * required inputs of the dp normalization (schema v2); hour/dayOfWeek are
     * wall-time context the collector captures at session start.
     */
    private data class RawFixture(
        val schemaVersion: Int,
        val density: Float,
        val screenWidthPx: Int,
        val sessionStartTime: Long,
        val sessionEndTime: Long,
        val sessionHourOfDay: Int,
        val sessionDayOfWeek: Int,
        val touchEvents: List<TouchEvent>,
        val textChangeEvents: List<TextChangeEvent>,
        val sensorEvents: List<SensorEvent>,
        val navigationEvents: List<NavigationEvent>,
    )

    /**
     * Pure re-assembly of the feature vector — mirrors the pure part of
     * [com.poc.behavioralfraud.data.collector.BehavioralCollector.extractFeatures].
     * Runtime/device Phase-2 signals (call state, background switches,
     * battery, model) are not derivable from the raw stream and stay at
     * their zero-defaults; hesitation category without a profile is UNKNOWN.
     */
    private fun computeFeatures(fx: RawFixture): BehavioralFeatures {
        val base = computeBaseFeatures(
            fx.textChangeEvents, fx.touchEvents, fx.sensorEvents, fx.navigationEvents,
            fx.sessionStartTime, fx.sessionEndTime, fx.density,
        )
        val keystroke = computeKeystrokeEnhanced(base.sortedTextEvents, base.interCharDelays, base.perFieldAvgDelay)
        val touchEnh = computeTouchEnhanced(base.downEvents, base.moveEvents, base.touchDurations, fx.density)
        val motion = computeMotionEnhanced(base.accelEvents)
        val navEnh = computeNavigationEnhanced(fx.touchEvents, fx.textChangeEvents, fx.navigationEvents, fx.sessionEndTime)
        val motionAdv = computeMotionAdvanced(
            base.downEvents, fx.touchEvents, base.accelEvents, base.gyroEvents,
            fx.sessionStartTime, fx.sessionEndTime,
        )
        val cognitiveAdv = computeCognitiveAdvanced(base.sortedTextEvents)
        val extSensors = computeExtendedSensorFeatures(fx.sensorEvents)
        val touchMicro = computeTouchMicroBiometrics(
            fx.touchEvents, fx.density, touchEnh.touchCentroidX, fx.screenWidthPx,
        )

        return BehavioralFeatures(
            sessionDurationMs = fx.sessionEndTime - fx.sessionStartTime,
            avgInterCharDelayMs = base.avgInterChar,
            stdInterCharDelayMs = base.stdInterChar,
            maxInterCharDelayMs = base.interCharDelays.maxOrNull() ?: 0L,
            minInterCharDelayMs = base.interCharDelays.minOrNull() ?: 0L,
            totalTextChanges = fx.textChangeEvents.size,
            pasteCount = fx.textChangeEvents.count { it.isPaste },
            totalTouchEvents = fx.touchEvents.size,
            avgTouchSize = if (base.touchSizes.isNotEmpty()) base.touchSizes.average() else 0.0,
            avgTouchDurationMs = if (base.touchDurations.isNotEmpty()) base.touchDurations.average() else 0.0,
            avgSwipeVelocity = if (base.velocities.isNotEmpty()) base.velocities.average() else 0.0,
            gyroStabilityX = stdDev(base.gyroEvents.map { it.x }),
            gyroStabilityY = stdDev(base.gyroEvents.map { it.y }),
            gyroStabilityZ = stdDev(base.gyroEvents.map { it.z }),
            accelStabilityX = stdDev(base.accelEvents.map { it.x }),
            accelStabilityY = stdDev(base.accelEvents.map { it.y }),
            accelStabilityZ = stdDev(base.accelEvents.map { it.z }),
            avgTouchPressure = base.avgTouchPressure,
            perFieldAvgDelay = base.perFieldAvgDelay,
            avgInterFieldPauseMs = base.avgInterFieldPause,
            deletionCount = base.deletionCount,
            deletionRatio = base.deletionRatio,
            fieldFocusSequence = base.fieldFocusSequence,
            timeToFirstInput = base.timeToFirstInput,
            timeFromLastInputToConfirm = base.timeFromLastInputToConfirm,
            typingSpeedTrend = keystroke.typingSpeedTrend,
            typingSpeedVariance = keystroke.typingSpeedVariance,
            memoryVsReferenceRatio = keystroke.memoryVsReferenceRatio,
            burstCount = keystroke.burstCount,
            avgBurstLength = keystroke.avgBurstLength,
            touchCentroidX = touchEnh.touchCentroidX,
            touchCentroidY = touchEnh.touchCentroidY,
            touchSpreadX = touchEnh.touchSpreadX,
            touchSpreadY = touchEnh.touchSpreadY,
            dominantSwipeDirection = touchEnh.dominantSwipeDirection,
            avgSwipeLength = touchEnh.avgSwipeLength,
            touchDurationStdDev = touchEnh.touchDurationStdDev,
            longPressRatio = touchEnh.longPressRatio,
            avgPitch = motion.avgPitch,
            avgRoll = motion.avgRoll,
            pitchStdDev = motion.pitchStdDev,
            rollStdDev = motion.rollStdDev,
            orientationChangeRate = motion.orientationChangeRate,
            maxOrientationShift = motion.maxOrientationShift,
            inactivityGapCount = navEnh.inactivityGapCount,
            maxInactivityGapMs = navEnh.maxInactivityGapMs,
            totalInactivityMs = navEnh.totalInactivityMs,
            fieldRevisitCount = navEnh.fieldRevisitCount,
            hasBacktracking = navEnh.hasBacktracking,
            timePerField = navEnh.timePerField,
            preSubmitHesitationCategory = computeHesitationCategory(
                base.timeFromLastInputToConfirm, null, emptyList(),
            ),
            sessionHourOfDay = fx.sessionHourOfDay,
            sessionDayOfWeek = fx.sessionDayOfWeek,
            avgTapAccelSpike = motionAdv.avgTapAccelSpike,
            avgTapRecoveryMs = motionAdv.avgTapRecoveryMs,
            idleGyroRMS = motionAdv.idleGyroRMS,
            idleAccelJitter = motionAdv.idleAccelJitter,
            correctionSameCount = cognitiveAdv.correctionSameCount,
            correctionDifferentCount = cognitiveAdv.correctionDifferentCount,
            magnetometerStabilityX = extSensors.magnetometerStabilityX,
            magnetometerStabilityY = extSensors.magnetometerStabilityY,
            magnetometerStabilityZ = extSensors.magnetometerStabilityZ,
            magnetometerMagnitudeAvg = extSensors.magnetometerMagnitudeAvg,
            lightAvgLux = extSensors.lightAvgLux,
            lightStdDevLux = extSensors.lightStdDevLux,
            proximityNearRatio = extSensors.proximityNearRatio,
            linearAccelStabilityX = extSensors.linearAccelStabilityX,
            linearAccelStabilityY = extSensors.linearAccelStabilityY,
            linearAccelStabilityZ = extSensors.linearAccelStabilityZ,
            rotationVectorPitchStdDev = extSensors.rotationVectorPitchStdDev,
            rotationVectorRollStdDev = extSensors.rotationVectorRollStdDev,
            avgTapPrecisionOffsetDp = touchMicro.avgTapPrecisionOffsetDp,
            tapPrecisionStdDev = touchMicro.tapPrecisionStdDev,
            avgInterTapVelocityDpPerMs = touchMicro.avgInterTapVelocityDpPerMs,
            interTapVelocityStdDev = touchMicro.interTapVelocityStdDev,
            dominantHandSide = touchMicro.dominantHandSide,
            tapJitterPostDownMs = touchMicro.tapJitterPostDownMs,
        )
    }

    // ─────────────────────────────────────────────────────────────────────
    // Scenario builders — fully deterministic, no clocks, no randomness
    // ─────────────────────────────────────────────────────────────────────

    private companion object {
        const val DENSITY = 2.75f
        const val SCREEN_WIDTH_PX = 1080
        const val ACTION_DOWN = 0
        const val ACTION_UP = 1
        const val ACTION_MOVE = 2
    }

    private fun nanos(ms: Long): Long = ms * 1_000_000L

    private fun tap(t: Long, x: Float, y: Float, durationMs: Long = 90L): List<TouchEvent> = listOf(
        TouchEvent(t, ACTION_DOWN, x, y, 0.15f, 0.30f, downTime = t, eventTime = t, eventTimeNanos = nanos(t)),
        TouchEvent(
            t + durationMs, ACTION_UP, x, y, 0.15f, 0.30f,
            downTime = t, eventTime = t + durationMs, eventTimeNanos = nanos(t + durationMs),
        ),
    )

    private fun swipe(startT: Long, x: Float, startY: Float, stepY: Float): List<TouchEvent> =
        (0 until 5).map { i ->
            val t = startT + i * 20L
            TouchEvent(
                t, ACTION_MOVE, x, startY + i * stepY, 0.12f, 0.25f,
                downTime = startT, eventTime = t, eventTimeNanos = nanos(t),
            )
        }

    private fun textEvent(t: Long, field: String, prevLen: Int, delta: Int): TextChangeEvent =
        TextChangeEvent(
            timestamp = t, fieldName = field, previousLength = prevLen,
            newLength = prevLen + delta, lengthDelta = delta,
            isPaste = delta >= 3, isDeletion = delta < 0, eventTimeNanos = nanos(t),
        )

    private fun typing(startT: Long, field: String, delays: List<Long>, startLen: Int = 0): List<TextChangeEvent> {
        var t = startT
        var len = startLen
        return delays.mapIndexed { i, d ->
            if (i > 0) t += d
            textEvent(t, field, len, +1).also { len += 1 }
        }
    }

    private fun focus(t: Long, field: String) =
        NavigationEvent(t, "field_focus", field, eventTimeNanos = nanos(t))

    private fun motionSensors(startT: Long, count: Int, stepMs: Long): List<SensorEvent> =
        (0 until count).flatMap { i ->
            val t = startT + i * stepMs
            listOf(
                SensorEvent(t, "accelerometer", 0.10f * ((i % 3) - 1), 9.75f + 0.05f * ((i % 5) - 2), 0.30f * ((i % 4) - 1), nanos(t)),
                SensorEvent(t, "gyroscope", 0.010f * ((i % 3) - 1), 0.008f * ((i % 4) - 1), 0.006f * ((i % 5) - 2), nanos(t)),
                SensorEvent(t, "magnetometer", 22f + 0.4f * (i % 3), -14f + 0.3f * (i % 4), 41f + 0.2f * (i % 5), nanos(t)),
                SensorEvent(t, "linear_acceleration", 0.05f * ((i % 3) - 1), 0.04f * ((i % 4) - 1), 0.03f * ((i % 5) - 2), nanos(t)),
                SensorEvent(t, "rotation_vector", 0.30f + 0.01f * (i % 3), 0.10f + 0.008f * (i % 4), 1.5f, nanos(t)),
            )
        }

    private fun ambientSensors(startT: Long, count: Int, stepMs: Long, lux: Float): List<SensorEvent> =
        (0 until count).flatMap { i ->
            val t = startT + i * stepMs
            listOf(
                SensorEvent(t, "light", lux + 5f * (i % 3), 0f, 0f, nanos(t)),
                SensorEvent(t, "proximity", 8.0f, 0f, 0f, nanos(t)),
            )
        }

    /** Human-paced typing across three fields, one typo fix, taps + swipes. */
    private fun normalScenario(): RawFixture {
        val base = 1_000_000L
        val text =
            typing(base + 2_500, "accountNumber", listOf(0, 150, 180, 120, 200, 160, 140, 170, 130, 190)) +
                typing(base + 16_000, "amount", listOf(0, 100, 110, 120, 105, 115)) +
                typing(base + 26_000, "note", listOf(0, 200, 180, 220, 160, 240, 170, 210), startLen = 0) +
                // typo fix in note: delete 1 char then retype within 1000ms → correctionSame
                listOf(
                    textEvent(base + 29_000, "note", 8, -1),
                    textEvent(base + 29_400, "note", 7, +1),
                )
        val touch =
            tap(base + 2_000, 300f, 800f) + tap(base + 8_000, 540f, 1200f, durationMs = 110L) +
                tap(base + 15_500, 700f, 950f, durationMs = 80L) + tap(base + 20_000, 350f, 1600f) +
                tap(base + 25_500, 620f, 700f, durationMs = 120L) + tap(base + 31_000, 480f, 1900f) +
                swipe(base + 11_000, 540f, 1500f, -30f) + swipe(base + 22_000, 500f, 1700f, -25f)
        val nav = listOf(
            focus(base + 2_000, "accountNumber"),
            focus(base + 15_500, "amount"),
            focus(base + 25_500, "note"),
        )
        val sensors = motionSensors(base + 1_000, count = 40, stepMs = 25L) +
            ambientSensors(base + 1_000, count = 8, stepMs = 4_000L, lux = 300f)
        return RawFixture(
            schemaVersion = FEATURE_SCHEMA_VERSION, density = DENSITY, screenWidthPx = SCREEN_WIDTH_PX,
            sessionStartTime = base, sessionEndTime = base + 33_000,
            sessionHourOfDay = 14, sessionDayOfWeek = 3,
            touchEvents = touch, textChangeEvents = text, sensorEvents = sensors, navigationEvents = nav,
        )
    }

    /** Fraud-style input: pastes instead of typing + a content replacement. */
    private fun pasteHeavyScenario(): RawFixture {
        val base = 3_000_000L
        val text =
            typing(base + 1_500, "accountNumber", listOf(0, 90, 95, 100)) +
                listOf(
                    textEvent(base + 2_200, "accountNumber", 4, +12),   // paste
                    textEvent(base + 4_000, "amount", 0, +8),           // paste
                    textEvent(base + 6_000, "note", 0, +3),
                    // content replacement: big delete then big insert after >500ms
                    textEvent(base + 7_000, "note", 3, -5),
                    textEvent(base + 7_800, "note", 0, +6),
                    textEvent(base + 9_000, "note", 6, +15),            // paste
                )
        val touch = tap(base + 1_000, 320f, 780f) + tap(base + 3_500, 560f, 1150f) +
            tap(base + 5_500, 680f, 900f) + tap(base + 8_500, 420f, 1400f) +
            tap(base + 9_500, 500f, 1000f)
        val nav = listOf(
            focus(base + 1_000, "accountNumber"),
            focus(base + 3_500, "amount"),
            focus(base + 5_500, "note"),
        )
        val sensors = motionSensors(base + 800, count = 25, stepMs = 25L) +
            ambientSensors(base + 800, count = 5, stepMs = 2_000L, lux = 250f)
        return RawFixture(
            schemaVersion = FEATURE_SCHEMA_VERSION, density = DENSITY, screenWidthPx = SCREEN_WIDTH_PX,
            sessionStartTime = base, sessionEndTime = base + 11_000,
            sessionHourOfDay = 10, sessionDayOfWeek = 5,
            touchEvents = touch, textChangeEvents = text, sensorEvents = sensors, navigationEvents = nav,
        )
    }

    /**
     * Scripted-input signature: taps land ~dead-center of the 50dp grid with
     * zero inter-tap velocity variance. Must trigger the bot-tap-precision AND
     * synthetic-velocity rules of TASK-033's dp thresholds.
     */
    private fun botLikeScenario(): RawFixture {
        val base = 2_000_000L
        // cellPx = 50dp * 2.75 = 137.5px; x slightly under the half-cell line
        // so round() lands on the adjacent center → offset ≈ 0.014px ≈ 0.005dp.
        val botXY = 206.24f
        val touch = (0 until 6).flatMap { i ->
            tap(base + 1_000 + i * 500L, botXY, botXY, durationMs = 50L)
        }
        val text = typing(base + 4_500, "accountNumber", List(10) { if (it == 0) 0L else 100L })
        val nav = listOf(focus(base + 900, "accountNumber"))
        val sensors = motionSensors(base + 800, count = 20, stepMs = 25L) +
            ambientSensors(base + 800, count = 5, stepMs = 1_500L, lux = 300f)
        return RawFixture(
            schemaVersion = FEATURE_SCHEMA_VERSION, density = DENSITY, screenWidthPx = SCREEN_WIDTH_PX,
            sessionStartTime = base, sessionEndTime = base + 7_000,
            sessionHourOfDay = 14, sessionDayOfWeek = 2,
            touchEvents = touch, textChangeEvents = text, sensorEvents = sensors, navigationEvents = nav,
        )
    }

    private val scenarios = mapOf(
        "normal" to ::normalScenario,
        "paste_heavy" to ::pasteHeavyScenario,
        "bot_like" to ::botLikeScenario,
    )

    // ─────────────────────────────────────────────────────────────────────
    // Fixture IO + parity
    // ─────────────────────────────────────────────────────────────────────

    private fun repoRoot(): File =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").exists() }
            ?: throw IllegalStateException("repo root not found from ${File("").absolutePath}")

    private fun fixturesDir(): File = File(repoRoot(), "fixtures").apply { mkdirs() }

    /** Generate-if-missing, verify-if-present. */
    private fun checkParity(name: String) {
        val builder = scenarios.getValue(name)
        val fixture = builder()
        val rawFile = File(fixturesDir(), "raw_events_$name.json")
        val expectedFile = File(fixturesDir(), "expected_features_$name.json")

        if (!rawFile.exists() || !expectedFile.exists()) {
            rawFile.writeText(gson.toJson(fixture))
            expectedFile.writeText(gson.toJson(computeFeatures(fixture)))
            println("Generated fixtures for '$name' — commit fixtures/ and re-run to verify parity")
            return
        }

        // Parse the raw fixture back from disk (the file is the spec, not the
        // in-memory builder) and recompute.
        val parsed = gson.fromJson(rawFile.readText(), RawFixture::class.java)
        val computed = JsonParser.parseString(gson.toJson(computeFeatures(parsed))).asJsonObject
        val expected = JsonParser.parseString(expectedFile.readText()).asJsonObject

        assertJsonEquals("$name:", expected, computed)
    }

    private fun assertJsonEquals(path: String, expected: JsonObject, actual: JsonObject) {
        assertEquals("$path key set mismatch", expected.keySet(), actual.keySet())
        for (key in expected.keySet()) {
            assertJsonValueEquals("$path$key", expected.get(key), actual.get(key))
        }
    }

    private fun assertJsonValueEquals(path: String, expected: JsonElement, actual: JsonElement) {
        when {
            expected.isJsonObject -> assertJsonEquals("$path.", expected.asJsonObject, actual.asJsonObject)
            expected.isJsonPrimitive && expected.asJsonPrimitive.isNumber ->
                assertTrue(
                    "$path expected=${expected.asDouble} actual=${actual.asDouble}",
                    abs(expected.asDouble - actual.asDouble) < 1e-6,
                )
            else -> assertEquals(path, expected, actual)
        }
    }

    // ─────────────────────────────────────────────────────────────────────
    // Tests
    // ─────────────────────────────────────────────────────────────────────

    @Test
    fun `normal fixture parity`() = checkParity("normal")

    @Test
    fun `paste_heavy fixture parity`() = checkParity("paste_heavy")

    @Test
    fun `bot_like fixture parity`() = checkParity("bot_like")

    @Test
    fun `raw fixtures pin the current schema version`() {
        scenarios.values.forEach { builder ->
            assertEquals(FEATURE_SCHEMA_VERSION, builder().schemaVersion)
        }
    }

    @Test
    fun `paste_heavy scenario actually contains pastes and a content replacement`() {
        val features = computeFeatures(pasteHeavyScenario())
        assertTrue("expected ≥3 pastes, got ${features.pasteCount}", features.pasteCount >= 3)
        assertTrue(
            "expected a correctionDifferent event",
            features.correctionDifferentCount >= 1,
        )
    }

    @Test
    fun `bot_like scenario fires bot precision and synthetic velocity rules`() {
        val features = computeFeatures(botLikeScenario())
        val result = LocalScoreRules.evaluate(features)

        assertTrue(
            "offset ${features.avgTapPrecisionOffsetDp}dp must be < ${LocalScoreRules.TAP_PRECISION_OFFSET_MAX_DP}",
            features.avgTapPrecisionOffsetDp < LocalScoreRules.TAP_PRECISION_OFFSET_MAX_DP,
        )
        assertTrue(
            "velocity std ${features.interTapVelocityStdDev} must be < ${LocalScoreRules.VELOCITY_STD_MAX_DP_PER_MS}",
            features.interTapVelocityStdDev < LocalScoreRules.VELOCITY_STD_MAX_DP_PER_MS,
        )
        assertEquals(
            "bot precision (25) + synthetic velocity (20) must fire",
            LocalScoreRules.WEIGHT_BOT_TAP_PRECISION + LocalScoreRules.WEIGHT_SYNTHETIC_VELOCITY,
            result.score,
        )
    }
}
