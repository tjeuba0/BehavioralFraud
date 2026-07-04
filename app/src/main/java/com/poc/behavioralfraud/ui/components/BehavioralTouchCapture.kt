package com.poc.behavioralfraud.ui.components

import android.view.MotionEvent
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInteropFilter
import com.poc.behavioralfraud.data.collector.BehavioralCollector

/**
 * TASK-038 — feeds raw touch events into the [BehavioralCollector] for the
 * production-feel transfer flow (Recipient / Form / Otp).
 *
 * Reuses the exact mechanism the legacy TransferScreen uses: an interop filter
 * that observes each MotionEvent and returns `false` so the event is NOT
 * consumed — text fields, buttons and scrolling keep working unchanged.
 *
 * Without this, sessions collected through the main flow have empty
 * touch_events, so every touch / micro-biometric feature (and the raw-recompute
 * fixtures) would be zero — the flow only wired onTextChanged / onFieldFocus.
 *
 * No-op when [collector] is null so screens with an optional collector stay
 * safe in previews.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.behavioralTouchCapture(collector: BehavioralCollector?): Modifier =
    if (collector == null) {
        this
    } else {
        this.pointerInteropFilter { event ->
            collector.onTouchEvent(
                action = event.action and MotionEvent.ACTION_MASK,
                x = event.x,
                y = event.y,
                size = event.size,
                touchMajor = event.touchMajor,
                downTime = event.downTime,
                eventTime = event.eventTime,
                pointerCount = event.pointerCount,
            )
            false // observe only — never consume
        }
    }
