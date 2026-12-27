package com.tomer.ontheway.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tomer.ontheway.domain.repository.SyncStateRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

class DataStoreSyncStateRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : SyncStateRepository {

    override suspend fun getLastHistoryId(userId: String): String? =
        dataStore.data.first()[historyIdKey(userId)]

    override suspend fun setLastHistoryId(userId: String, historyId: String) {
        dataStore.edit { it[historyIdKey(userId)] = historyId }
    }

    override suspend fun getLastSyncAtEpochMillis(userId: String): Long? =
        dataStore.data.first()[lastSyncAtKey(userId)]

    override suspend fun setLastSyncAtEpochMillis(userId: String, epochMillis: Long) {
        dataStore.edit { it[lastSyncAtKey(userId)] = epochMillis }
    }

    private fun historyIdKey(userId: String) = stringPreferencesKey("gmail_history_id_$userId")
    private fun lastSyncAtKey(userId: String) = longPreferencesKey("last_sync_at_$userId")
}
