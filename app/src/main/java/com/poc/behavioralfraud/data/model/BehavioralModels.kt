package com.poc.behavioralfraud.data.model

// TASK-034 — every raw event additionally carries `eventTimeNanos`: a
// monotonic timestamp (SystemClock.elapsedRealtimeNanos for touch/text/nav,
// the hardware SensorEvent.timestamp for sensors — measured at sampling time,
// not handler delivery). Wall-clock `timestamp` (ms) is unchanged and remains
// what on-device feature computation runs on; nanos exist so the backend can
// recompute inter-event features precisely from the raw stream. Default 0L
// keeps all pre-existing call sites and payloads backward compatible.

/**
 * Raw touch event captured from MotionEvent
 */
data class TouchEvent(
    val timestamp: Long,
    val action: Int,        // ACTION_DOWN=0, ACTION_UP=1, ACTION_MOVE=2
    val x: Float,
    val y: Float,
    val size: Float,        // getSize()
    val touchMajor: Float,  // getTouchMajor()
    val downTime: Long,     // getDownTime()
    val eventTime: Long,    // getEventTime()
    val eventTimeNanos: Long = 0L
)

/**
 * Text change event captured from TextField onValueChange
 */
data class TextChangeEvent(
    val timestamp: Long,
    val fieldName: String,      // "accountNumber", "amount", "note"
    val previousLength: Int,
    val newLength: Int,
    val lengthDelta: Int,       // newLength - previousLength
    val isPaste: Boolean,       // lengthDelta >= 3
    val isDeletion: Boolean,    // lengthDelta < 0
    val eventTimeNanos: Long = 0L
)

/**
 * Sensor reading from Accelerometer or Gyroscope
 */
data class SensorEvent(
    val timestamp: Long,
    val type: String,   // "accelerometer" or "gyroscope"
    val x: Float,
    val y: Float,
    val z: Float,
    val eventTimeNanos: Long = 0L   // hardware sampling time, not delivery time
)

/**
 * Navigation event (screen transitions, field focus)
 */
data class NavigationEvent(
    val timestamp: Long,
    val eventType: String,  // "screen_enter", "screen_exit", "field_focus", "confirm_tap"
    val detail: String,     // screen name or field name
    val eventTimeNanos: Long = 0L
)

/**
 * All raw behavioral data collected during a transfer session
 */
data class BehavioralSession(
    val sessionId: String,
    val startTime: Long,
    val endTime: Long,
    val touchEvents: List<TouchEvent>,
    val textChangeEvents: List<TextChangeEvent>,
    val sensorEvents: List<SensorEvent>,
    val navigationEvents: List<NavigationEvent>,
    val transaction: TransactionInfo,
    val startTimeNanos: Long = 0L,
    val endTimeNanos: Long = 0L
)

/**
 * Transaction details
 */
data class TransactionInfo(
    val accountNumber: String,
    val amount: String,
    val note: String
)

/**
 * Version of the feature computation schema. Bump whenever the way a feature
 * is computed changes (units, formula) — analysis must never mix vectors
 * across versions.
 *  - v1: original px-based units.
 *  - v2 (TASK-033): all screen-length features normalized px → dp so vectors
 *    are comparable across devices with different densities.
 */
const val FEATURE_SCHEMA_VERSION = 2

/**
 * How a session was produced — drives the enroll-vs-verify branch in study
 * mode and labels the session for offline analysis.
 */
enum class SessionType {
    GENUINE_ENROLL,     // participant enrolling their own profile
    GENUINE_VERIFY,     // participant verifying against their own profile
    IMPOSTOR_TRIAL,     // operator ≠ target profile (fraud simulation)
    ATTACK_SCRIPT,      // scripted/automated input (bot simulation)
    PRODUCTION,         // normal app usage outside a study
}

/**
 * Physical condition under which a study session was performed. Enum (not
 * free-form string) so two operators can never label the same condition
 * two different ways.
 */
enum class StudyCondition {
    SITTING, STANDING, WALKING, LYING, NON_DOMINANT_HAND, ONE_HANDED, ON_TABLE,
}

/**
 * Session-level metadata attached to every backend payload (TASK-032).
 *
 * The impostor label is a logical consequence of operator/target — never a
 * hand-filled boolean, so it cannot be mislabeled.
 */
data class SessionMetadata(
    val sessionId: String,               // full UUID, generated at startSession
    val schemaVersion: Int,              // FEATURE_SCHEMA_VERSION at collection time
    val sessionType: SessionType,
    val operatorId: String,              // who is physically holding the device
    val targetProfileUserId: String,     // profile the session is compared against
    val conditions: List<StudyCondition>,
    val appVersion: String,
    val deviceModel: String,
    val screenDensityDpi: Int,
    val eventCounts: Map<String, Int>,   // "touch" -> 47, "sensor" -> 4200, ...
) {
    // Not serialized (no backing field) — backend derives the same label.
    val isImpostorLabel: Boolean get() = operatorId != targetProfileUserId
}

/**
 * Extracted features from raw behavioral data (sent to LLM)
 */
data class BehavioralFeatures(
    // Session
    val sessionDurationMs: Long,

    // Text input
    val avgInterCharDelayMs: Double,
    val stdInterCharDelayMs: Double,
    val maxInterCharDelayMs: Long,
    val minInterCharDelayMs: Long,
    val totalTextChanges: Int,
    val pasteCount: Int,

    // Touch
    val totalTouchEvents: Int,
    val avgTouchSize: Double,
    val avgTouchDurationMs: Double,
    val avgSwipeVelocity: Double,   // dp/s since schema v2 (px/s in v1)

    // Sensor - Gyroscope stability
    val gyroStabilityX: Double,
    val gyroStabilityY: Double,
    val gyroStabilityZ: Double,

    // Sensor - Accelerometer stability
    val accelStabilityX: Double,
    val accelStabilityY: Double,
    val accelStabilityZ: Double,

    // Touch pressure
    val avgTouchPressure: Double,

    // Per-field typing rhythm
    val perFieldAvgDelay: Map<String, Double>,

    // Hesitation & deletion patterns
    val avgInterFieldPauseMs: Double,
    val deletionCount: Int,
    val deletionRatio: Double,

    // Navigation
    val fieldFocusSequence: String,
    val timeToFirstInput: Long,
    val timeFromLastInputToConfirm: Long,

    // Phase 1 — Enhanced Keystroke (FR-CL-05)
    val typingSpeedTrend: Double = 0.0,
    val typingSpeedVariance: Double = 0.0,
    val memoryVsReferenceRatio: Double = 0.0,
    val burstCount: Int = 0,
    val avgBurstLength: Double = 0.0,

    // Phase 1 — Enhanced Touch. Schema v2: centroid/spread/length in dp.
    val touchCentroidX: Double = 0.0,
    val touchCentroidY: Double = 0.0,
    val touchSpreadX: Double = 0.0,
    val touchSpreadY: Double = 0.0,
    val dominantSwipeDirection: String = "NONE",
    val avgSwipeLength: Double = 0.0,
    val touchDurationStdDev: Double = 0.0,
    val longPressRatio: Double = 0.0,

    // Phase 1 — Enhanced Motion
    val avgPitch: Double = 0.0,
    val avgRoll: Double = 0.0,
    val pitchStdDev: Double = 0.0,
    val rollStdDev: Double = 0.0,
    val orientationChangeRate: Int = 0,
    val maxOrientationShift: Double = 0.0,

    // Phase 1 — Enhanced Navigation
    val inactivityGapCount: Int = 0,
    val maxInactivityGapMs: Long = 0L,
    val totalInactivityMs: Long = 0L,
    val fieldRevisitCount: Int = 0,
    val hasBacktracking: Boolean = false,
    val timePerField: Map<String, Long> = emptyMap(),

    // Phase 2 — Cognitive / Intent (FR-CL-06)
    val isCallActiveDuringSession: Boolean = false,
    val callStartedDuringSession: Boolean = false,
    val backgroundSwitchCount: Int = 0,
    val totalBackgroundTimeMs: Long = 0L,
    val avgBackgroundDurationMs: Double = 0.0,
    val preSubmitHesitationCategory: String = "UNKNOWN",
    val sessionHourOfDay: Int = 0,
    val sessionDayOfWeek: Int = 1,
    val timeSinceLastSessionMs: Long = -1L,

    // Phase 2 — Device context
    val deviceModel: String = "",
    val screenWidthPx: Int = 0,
    val screenHeightPx: Int = 0,
    val screenDensity: Double = 0.0,
    val batteryLevel: Int = 0,
    val isCharging: Boolean = false,

    // Phase 2 — Touch (minor addition)
    val multiTouchCount: Int = 0,
    val maxPointerCount: Int = 0,

    // Phase 3 — Advanced Motion & Pattern Analysis (FR-CL-07)
    val avgTapAccelSpike: Double = 0.0,
    val avgTapRecoveryMs: Double = 0.0,
    val idleGyroRMS: Double = 0.0,
    val idleAccelJitter: Double = 0.0,
    val correctionSameCount: Int = 0,
    val correctionDifferentCount: Int = 0,
    val screenshotDuringInput: Boolean = false,

    // FR-CL-10 REQ-13 — hesitation when user encounters Napas over-limit warning.
    // Time (ms) from over-limit dialog show to user decision (proceed/cancel).
    // 0 if dialog was never shown in the session.
    val decisionTimeOverLimitMs: Long = 0L,

    // FR-CL-10 REQ-14 — paste detection on OTP entry. False in current iPay
    // implementation because Figma uses DISPLAYED Soft OTP (not user-entered).
    // Field reserved for future SMS-OTP flow where user pastes from messages.
    val otpPasted: Boolean = false,

    // FR-CL-11 REQ-01 — GPS spoofing detection. True if last-known location
    // from any provider has `isFromMockProvider=true`. Returns false if
    // ACCESS_COARSE_LOCATION not granted — signal silently disabled.
    val mockLocationDetected: Boolean = false,

    // FR-CL-12 — Extended sensor coverage (12 features across 5 new sensors).
    // All zero-defaults so backend payload stays backward-compat.
    // Magnetometer (REQ-01..04) — environmental fingerprint
    val magnetometerStabilityX: Double = 0.0,
    val magnetometerStabilityY: Double = 0.0,
    val magnetometerStabilityZ: Double = 0.0,
    val magnetometerMagnitudeAvg: Double = 0.0,
    // Light (REQ-05..06) — ambient anomaly
    val lightAvgLux: Double = 0.0,
    val lightStdDevLux: Double = 0.0,
    // Proximity (REQ-07) — phone hold pose
    val proximityNearRatio: Double = 0.0,
    // Linear acceleration (REQ-08..10) — gravity-removed motion
    val linearAccelStabilityX: Double = 0.0,
    val linearAccelStabilityY: Double = 0.0,
    val linearAccelStabilityZ: Double = 0.0,
    // Rotation vector (REQ-11..12) — quaternion-derived orientation jitter
    val rotationVectorPitchStdDev: Double = 0.0,
    val rotationVectorRollStdDev: Double = 0.0,

    // FR-CL-13 — Touch micro-biometrics (6 features, pure extractor — no new
    // collector / sensor / permission). All zero-defaults for backend
    // backward-compat. Schema v2: dp units (density-normalized).
    val avgTapPrecisionOffsetDp: Double = 0.0,
    val tapPrecisionStdDev: Double = 0.0,        // dp since schema v2
    val avgInterTapVelocityDpPerMs: Double = 0.0,
    val interTapVelocityStdDev: Double = 0.0,    // dp/ms since schema v2
    val dominantHandSide: String = "AMBIGUOUS",
    val tapJitterPostDownMs: Double = 0.0,
)

/**
 * Fraud analysis result from backend
 */
data class FraudAnalysisResult(
    val riskScore: Int,             // 0-100
    val riskLevel: String,          // "LOW", "MEDIUM", "HIGH"
    val anomalies: List<String>,
    val explanation: String,
    val recommendation: String,     // "APPROVE", "STEP_UP_AUTH", "BLOCK"
    val traceId: String = "",       // Backend trace identifier
    val model: String = "",         // LLM model used
    val latencyMs: Int = 0          // Backend processing time (ms)
)

/**
 * Enrollment response from backend
 */
data class EnrollResponse(
    val status: String,             // "pending" or "completed"
    val enrollmentCount: Int,
    val remaining: Int = 0,
    val profile: BehavioralProfile? = null,
    val profileSummary: String? = null
)

/**
 * Stored behavioral profile (baseline from enrollment sessions)
 */
data class BehavioralProfile(
    val userId: String,
    val enrollmentCount: Int,
    val avgSessionDuration: Double,
    val avgInterCharDelay: Double,
    val stdInterCharDelay: Double,
    val avgTouchSize: Double,
    val avgTouchDuration: Double,
    // Per-axis sensor stability (not collapsed)
    val avgGyroStabilityX: Double,
    val avgGyroStabilityY: Double,
    val avgGyroStabilityZ: Double,
    val avgAccelStabilityX: Double,
    val avgAccelStabilityY: Double,
    val avgAccelStabilityZ: Double,
    // Previously extracted but not stored
    val avgSwipeVelocity: Double,
    val avgPasteCount: Double,
    val avgTimeToFirstInput: Double,
    val avgTimeFromLastInputToConfirm: Double,
    val typicalFieldFocusSequence: String,
    // New features from Phase 2
    val avgTouchPressure: Double,
    val avgInterFieldPause: Double,
    val avgDeletionRatio: Double,
    val profileSummary: String      // LLM-generated summary
)
