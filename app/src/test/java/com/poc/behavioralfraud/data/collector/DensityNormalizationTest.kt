package com.poc.behavioralfraud.data.collector

import com.poc.behavioralfraud.data.model.TouchEvent
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * TASK-033 / schema v2 — screen-length features must be density-normalized
 * (px → dp) so vectors are comparable across devices. These tests pin the
 * scaling contract directly on the pure computation functions:
 * value(density = d) == value(density = 1) / d.
 */
class DensityNormalizationTest {

    private companion object {
        const val DELTA = 1e-9
        const val ACTION_DOWN = 0
        const val ACTION_MOVE = 2
    }

    private fun down(t: Long, x: Float, y: Float) =
        TouchEvent(timestamp = t, action = ACTION_DOWN, x = x, y = y, size = 0.1f,
            touchMajor = 0.1f, downTime = t, eventTime = t)

    private fun move(t: Long, x: Float, y: Float, downTime: Long) =
        TouchEvent(timestamp = t, action = ACTION_MOVE, x = x, y = y, size = 0.1f,
            touchMajor = 0.1f, downTime = downTime, eventTime = t)

    private val downs = listOf(down(0L, 100f, 200f), down(300L, 300f, 600f))
    private val moves = listOf(move(10L, 100f, 200f, 0L), move(60L, 200f, 300f, 0L))

    @Test
    fun `touch centroid and spread scale inversely with density`() {
        val atOne = computeTouchEnhanced(downs, moves, emptyList(), density = 1f)
        val atTwo = computeTouchEnhanced(downs, moves, emptyList(), density = 2f)

        assertEquals(atOne.touchCentroidX / 2.0, atTwo.touchCentroidX, DELTA)
        assertEquals(atOne.touchCentroidY / 2.0, atTwo.touchCentroidY, DELTA)
        assertEquals(atOne.touchSpreadX / 2.0, atTwo.touchSpreadX, DELTA)
        assertEquals(atOne.touchSpreadY / 2.0, atTwo.touchSpreadY, DELTA)
        assertEquals(atOne.avgSwipeLength / 2.0, atTwo.avgSwipeLength, DELTA)
    }

    @Test
    fun `swipe velocity scales inversely with density`() {
        val atOne = computeBaseFeatures(
            emptyList(), moves, emptyList(), emptyList(), 0L, 1000L, density = 1f)
        val atTwo = computeBaseFeatures(
            emptyList(), moves, emptyList(), emptyList(), 0L, 1000L, density = 2f)

        assertEquals(atOne.velocities.average() / 2.0, atTwo.velocities.average(), DELTA)
    }

    @Test
    fun `tap precision offset and inter-tap velocity are reported in dp`() {
        // Grid cell is 50dp * density, so px offsets grow with density while
        // the dp-normalized outputs of identical *dp-space* gestures match.
        // Here: same events, so outputs must scale by exactly 1/density after
        // accounting for the density-scaled grid — pin against hand-computed dp.
        val eventsAtTwo = listOf(down(0L, 150f, 150f), down(200L, 350f, 350f))
        val result = computeTouchMicroBiometrics(
            touchEvents = eventsAtTwo, density = 2f, touchCentroidX = 125.0, screenWidthPx = 1000)

        // density 2 → cell = 100px; centers at (x*100)+50. 150px → offset 0px.
        // 350px → nearest center 350+... round(350/100)=4 → 450px center? No:
        // (round(3.5)=4)*100+50 = 450 → dx=-100... px offset = sqrt(2*100^2).
        // Assert via the scaling law instead of hand-arithmetic:
        val resultAtOne = computeTouchMicroBiometrics(
            touchEvents = listOf(down(0L, 75f, 75f), down(200L, 175f, 175f)),
            density = 1f, touchCentroidX = 125.0, screenWidthPx = 500)
        // Same gesture in dp-space (px halved with density halved) → identical dp features.
        assertEquals(resultAtOne.avgTapPrecisionOffsetDp, result.avgTapPrecisionOffsetDp, DELTA)
        assertEquals(resultAtOne.avgInterTapVelocityDpPerMs, result.avgInterTapVelocityDpPerMs, DELTA)
    }

    @Test
    fun `hand dominance is unaffected by density normalization`() {
        // Centroid at 80% of screen width → RIGHT regardless of density.
        val events = listOf(down(0L, 800f, 500f), down(200L, 800f, 700f))
        val atOne = computeTouchMicroBiometrics(events, 1f, touchCentroidX = 800.0, screenWidthPx = 1000)
        val atThree = computeTouchMicroBiometrics(events, 3f, touchCentroidX = 800.0 / 3.0, screenWidthPx = 1000)

        assertEquals("RIGHT", atOne.dominantHandSide)
        assertEquals("RIGHT", atThree.dominantHandSide)
    }

    @Test
    fun `zero density degrades to identity instead of dividing by zero`() {
        val result = computeTouchEnhanced(downs, moves, emptyList(), density = 0f)
        val identity = computeTouchEnhanced(downs, moves, emptyList(), density = 1f)
        assertEquals(identity.touchCentroidX, result.touchCentroidX, DELTA)
    }
}
