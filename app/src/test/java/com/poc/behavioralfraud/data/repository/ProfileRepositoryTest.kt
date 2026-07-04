package com.poc.behavioralfraud.data.repository

import android.content.Context
import com.poc.behavioralfraud.data.model.FEATURE_SCHEMA_VERSION
import com.poc.behavioralfraud.integration.E2ETestFixtures
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * TASK-033 schema guard + Codex review finding 2.
 *
 * The guard must wipe stored data whose feature schema differs from the
 * current one, but must NOT wipe data that was re-enrolled after a manual
 * clear: clearAll() must leave a current schema_version behind so a fresh
 * ProfileRepository (next app launch) does not treat the re-enrolled data as
 * a schema mismatch.
 */
class ProfileRepositoryTest {

    private lateinit var prefs: FakeSharedPreferences
    private lateinit var context: Context

    private companion object {
        const val KEY_SCHEMA_VERSION = "schema_version"
    }

    @Before
    fun setup() {
        prefs = FakeSharedPreferences()
        context = mockk(relaxed = true)
        every { context.getSharedPreferences(any(), any()) } returns prefs
    }

    /** A fresh repository on the SAME store — simulates the next app launch. */
    private fun newRepo() = ProfileRepository(context)

    @Test
    fun `clearAll leaves the current schema version behind`() {
        val repo = newRepo()
        repo.addEnrollmentFeatures(E2ETestFixtures.enrollmentSession1)

        repo.clearAll()

        assertEquals(FEATURE_SCHEMA_VERSION, prefs.getInt(KEY_SCHEMA_VERSION, -1))
    }

    @Test
    fun `re-enrollment after clear survives an app restart`() {
        val repo = newRepo()
        repo.addEnrollmentFeatures(E2ETestFixtures.enrollmentSession1)

        // User taps "Clear ALL" then re-enrolls in the same process.
        repo.clearAll()
        repo.addEnrollmentFeatures(E2ETestFixtures.enrollmentSession2)

        // Next launch: a fresh repository must NOT wipe the re-enrolled data.
        val afterRestart = newRepo()
        assertEquals(1, afterRestart.getEnrollmentCount())
    }

    @Test
    fun `guard still wipes data stored under an older schema version`() {
        // Enroll normally (store now holds data + current schema version)...
        newRepo().addEnrollmentFeatures(E2ETestFixtures.enrollmentSession1)
        // ...then simulate that it was actually written under the OLD schema.
        prefs.edit().putInt(KEY_SCHEMA_VERSION, FEATURE_SCHEMA_VERSION - 1).apply()

        // Next launch: the guard sees the mismatch and wipes the stale data.
        val afterUpgrade = newRepo()

        assertEquals(0, afterUpgrade.getEnrollmentCount())
        assertEquals(FEATURE_SCHEMA_VERSION, prefs.getInt(KEY_SCHEMA_VERSION, -1))
    }

    @Test
    fun `fresh install stamps the current schema version without noise`() {
        newRepo()
        assertEquals(FEATURE_SCHEMA_VERSION, prefs.getInt(KEY_SCHEMA_VERSION, -1))
    }
}
