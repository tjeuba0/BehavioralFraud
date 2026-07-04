package com.poc.behavioralfraud.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import android.util.Log
import com.poc.behavioralfraud.data.model.BehavioralFeatures
import com.poc.behavioralfraud.data.model.BehavioralProfile
import com.poc.behavioralfraud.data.model.FEATURE_SCHEMA_VERSION

/**
 * Repository for storing and retrieving behavioral profiles.
 * Uses SharedPreferences for simplicity in POC.
 */
class ProfileRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("behavioral_profiles", Context.MODE_PRIVATE)
    private val gson = Gson()

    companion object {
        private const val TAG = "ProfileRepository"
        private const val KEY_PROFILE = "user_profile"
        private const val KEY_ENROLLMENT_FEATURES = "enrollment_features"
        private const val KEY_VERIFICATION_HISTORY = "verification_history"
        private const val KEY_SCHEMA_VERSION = "schema_version"
        private const val MAX_HISTORY_ENTRIES = 100
    }

    init {
        // TASK-033 schema guard — profiles/enrollments stored under an older
        // feature schema (e.g. v1 px units) must never be compared against
        // sessions computed under the current one (v2 dp units). Wipe on
        // mismatch; harmless on fresh installs (prefs already empty).
        val stored = prefs.getInt(KEY_SCHEMA_VERSION, -1)
        if (stored != FEATURE_SCHEMA_VERSION) {
            if (stored != -1 || prefs.contains(KEY_PROFILE) || prefs.contains(KEY_ENROLLMENT_FEATURES)) {
                Log.w(TAG, "Feature schema changed ($stored → $FEATURE_SCHEMA_VERSION) — clearing stored profile data")
            }
            prefs.edit()
                .clear()
                .putInt(KEY_SCHEMA_VERSION, FEATURE_SCHEMA_VERSION)
                .apply()
        }
    }

    /**
     * Verification history entry — one per transfer with backend risk result.
     *
     * Stored locally for Dev Menu inspection (TASK-024). NOT shown to user on
     * Success screen — production-feel rule.
     */
    data class VerificationRecord(
        val timestampMs: Long,
        val riskScore: Int,
        val reasoning: String,
        val txSummary: String,  // brief: amount + recipient
        val source: String,     // "backend" | "local-fallback"
    )

    fun addVerificationRecord(record: VerificationRecord) {
        val existing = getVerificationHistory().toMutableList()
        existing.add(0, record) // newest first
        if (existing.size > MAX_HISTORY_ENTRIES) {
            existing.subList(MAX_HISTORY_ENTRIES, existing.size).clear()
        }
        prefs.edit()
            .putString(KEY_VERIFICATION_HISTORY, gson.toJson(existing))
            .apply()
    }

    fun getVerificationHistory(): List<VerificationRecord> {
        val json = prefs.getString(KEY_VERIFICATION_HISTORY, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<VerificationRecord>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Save behavioral profile
     */
    fun saveProfile(profile: BehavioralProfile) {
        prefs.edit()
            .putString(KEY_PROFILE, gson.toJson(profile))
            .apply()
    }

    /**
     * Get stored behavioral profile
     */
    fun getProfile(): BehavioralProfile? {
        val json = prefs.getString(KEY_PROFILE, null) ?: return null
        return try {
            gson.fromJson(json, BehavioralProfile::class.java)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Save enrollment features for averaging
     */
    fun addEnrollmentFeatures(features: BehavioralFeatures) {
        val existing = getEnrollmentFeaturesList().toMutableList()
        existing.add(features)
        val json = gson.toJson(existing)
        prefs.edit().putString(KEY_ENROLLMENT_FEATURES, json).apply()
    }

    /**
     * Get all enrollment features
     */
    fun getEnrollmentFeaturesList(): List<BehavioralFeatures> {
        val json = prefs.getString(KEY_ENROLLMENT_FEATURES, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<BehavioralFeatures>>() {}.type
            gson.fromJson(json, type)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Get enrollment count
     */
    fun getEnrollmentCount(): Int {
        return getEnrollmentFeaturesList().size
    }

    /**
     * Build averaged profile from enrollment features
     */
    fun buildAveragedProfile(llmSummary: String): BehavioralProfile {
        val featuresList = getEnrollmentFeaturesList()
        if (featuresList.isEmpty()) {
            return BehavioralProfile(
                userId = "default_user",
                enrollmentCount = 0,
                avgSessionDuration = 0.0,
                avgInterCharDelay = 0.0,
                stdInterCharDelay = 0.0,
                avgTouchSize = 0.0,
                avgTouchDuration = 0.0,
                avgGyroStabilityX = 0.0,
                avgGyroStabilityY = 0.0,
                avgGyroStabilityZ = 0.0,
                avgAccelStabilityX = 0.0,
                avgAccelStabilityY = 0.0,
                avgAccelStabilityZ = 0.0,
                avgSwipeVelocity = 0.0,
                avgPasteCount = 0.0,
                avgTimeToFirstInput = 0.0,
                avgTimeFromLastInputToConfirm = 0.0,
                typicalFieldFocusSequence = "",
                avgTouchPressure = 0.0,
                avgInterFieldPause = 0.0,
                avgDeletionRatio = 0.0,
                profileSummary = "No enrollment data"
            )
        }

        // Find most common field focus sequence
        val focusSequences = featuresList.map { it.fieldFocusSequence }
        val typicalSequence = focusSequences.groupBy { it }
            .maxByOrNull { it.value.size }?.key ?: ""

        return BehavioralProfile(
            userId = "default_user",
            enrollmentCount = featuresList.size,
            avgSessionDuration = featuresList.map { it.sessionDurationMs.toDouble() }.average(),
            avgInterCharDelay = featuresList.map { it.avgInterCharDelayMs }.average(),
            stdInterCharDelay = featuresList.map { it.stdInterCharDelayMs }.average(),
            avgTouchSize = featuresList.map { it.avgTouchSize }.average(),
            avgTouchDuration = featuresList.map { it.avgTouchDurationMs }.average(),
            avgGyroStabilityX = featuresList.map { it.gyroStabilityX }.average(),
            avgGyroStabilityY = featuresList.map { it.gyroStabilityY }.average(),
            avgGyroStabilityZ = featuresList.map { it.gyroStabilityZ }.average(),
            avgAccelStabilityX = featuresList.map { it.accelStabilityX }.average(),
            avgAccelStabilityY = featuresList.map { it.accelStabilityY }.average(),
            avgAccelStabilityZ = featuresList.map { it.accelStabilityZ }.average(),
            avgSwipeVelocity = featuresList.map { it.avgSwipeVelocity }.average(),
            avgPasteCount = featuresList.map { it.pasteCount.toDouble() }.average(),
            avgTimeToFirstInput = featuresList.map { it.timeToFirstInput.toDouble() }.average(),
            avgTimeFromLastInputToConfirm = featuresList.map { it.timeFromLastInputToConfirm.toDouble() }.average(),
            typicalFieldFocusSequence = typicalSequence,
            avgTouchPressure = featuresList.map { it.avgTouchPressure }.average(),
            avgInterFieldPause = featuresList.map { it.avgInterFieldPauseMs }.average(),
            avgDeletionRatio = featuresList.map { it.deletionRatio }.average(),
            profileSummary = llmSummary
        )
    }

    /**
     * Clear all data (reset).
     *
     * Re-stamps the current schema version after clearing: otherwise data
     * re-enrolled in the same process (before an app restart) is stored
     * without a schema_version key, and the next ProfileRepository init would
     * read -1, treat it as a schema mismatch, and wipe the fresh data.
     */
    fun clearAll() {
        prefs.edit()
            .clear()
            .putInt(KEY_SCHEMA_VERSION, FEATURE_SCHEMA_VERSION)
            .apply()
    }
}
