package com.poc.behavioralfraud.data.repository

import android.content.SharedPreferences

/**
 * Minimal in-memory [SharedPreferences] for unit tests.
 *
 * The project has no Robolectric, and the existing collector tests only mock
 * SharedPreferences with relaxed stubs (which return defaults and hold no
 * state). ProfileRepository's schema-guard behaviour is inherently stateful —
 * it depends on what a prior write left behind and what a fresh instance reads
 * on the same store — so it needs a fake that actually persists values.
 *
 * Implements Android's clear-then-put editor semantics: within a single
 * editor, clear() wipes the store before staged puts are applied, so
 * `edit().clear().putInt(k, v)` keeps `v`.
 */
class FakeSharedPreferences(
    private val store: MutableMap<String, Any?> = mutableMapOf(),
) : SharedPreferences {

    override fun getAll(): MutableMap<String, *> = HashMap(store)

    override fun getString(key: String?, defValue: String?): String? =
        (store[key] as? String) ?: defValue

    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        (store[key] as? MutableSet<String>) ?: defValues

    override fun getInt(key: String?, defValue: Int): Int = (store[key] as? Int) ?: defValue

    override fun getLong(key: String?, defValue: Long): Long = (store[key] as? Long) ?: defValue

    override fun getFloat(key: String?, defValue: Float): Float = (store[key] as? Float) ?: defValue

    override fun getBoolean(key: String?, defValue: Boolean): Boolean =
        (store[key] as? Boolean) ?: defValue

    override fun contains(key: String?): Boolean = store.containsKey(key)

    override fun edit(): SharedPreferences.Editor = FakeEditor()

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?,
    ) = Unit

    private inner class FakeEditor : SharedPreferences.Editor {
        private val staged = LinkedHashMap<String, Any?>()
        private val removed = mutableSetOf<String>()
        private var clearRequested = false

        private fun put(key: String?, value: Any?): SharedPreferences.Editor {
            if (key != null) {
                staged[key] = value
                removed.remove(key)
            }
            return this
        }

        override fun putString(key: String?, value: String?) = put(key, value)
        override fun putStringSet(key: String?, values: MutableSet<String>?) = put(key, values)
        override fun putInt(key: String?, value: Int) = put(key, value)
        override fun putLong(key: String?, value: Long) = put(key, value)
        override fun putFloat(key: String?, value: Float) = put(key, value)
        override fun putBoolean(key: String?, value: Boolean) = put(key, value)

        override fun remove(key: String?): SharedPreferences.Editor {
            if (key != null) {
                removed.add(key)
                staged.remove(key)
            }
            return this
        }

        override fun clear(): SharedPreferences.Editor {
            clearRequested = true
            return this
        }

        override fun commit(): Boolean {
            if (clearRequested) store.clear()
            removed.forEach { store.remove(it) }
            store.putAll(staged)
            return true
        }

        override fun apply() {
            commit()
        }
    }
}
