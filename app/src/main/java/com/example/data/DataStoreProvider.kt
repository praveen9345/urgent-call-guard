package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

private val Context.urgentCallGuardDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "urgent_call_guard_prefs"
)

object DataStoreProvider {
    fun get(context: Context): DataStore<Preferences> =
        context.applicationContext.urgentCallGuardDataStore
}
