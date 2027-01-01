package com.hiroshi.bonchosu.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

/** files/datastore/settings.preferences_pb, as before. */
val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")
