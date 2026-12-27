package com.tomer.ontheway.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tomer.ontheway.domain.repository.ScanProgressRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject

class DataStoreScanProgressRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val json: Json,
) : ScanProgressRepository {

    override suspend fun getPendingMessageIds(userId: String): List<String> {
        val raw = dataStore.data.first()[pendingIdsKey(userId)] ?: return emptyList()
        return runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    override suspend fun setPendingMessageIds(userId: String, ids: List<String>) {
        dataStore.edit { it[pendingIdsKey(userId)] = json.encodeToString(ids) }
    }

    override suspend fun removePendingMessageId(userId: String, id: String) {
        dataStore.edit { prefs ->
            val key = pendingIdsKey(userId)
            val current = prefs[key]?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrDefault(emptyList()) } ?: emptyList()
            prefs[key] = json.encodeToString(current - id)
        }
    }

    override suspend fun getTotalCount(userId: String): Int = dataStore.data.first()[totalCountKey(userId)] ?: 0

    override suspend fun setTotalCount(userId: String, total: Int) {
        dataStore.edit { it[totalCountKey(userId)] = total }
    }

    override suspend fun clear(userId: String) {
        dataStore.edit {
            it.remove(pendingIdsKey(userId))
            it.remove(totalCountKey(userId))
        }
    }

    private fun pendingIdsKey(userId: String) = stringPreferencesKey("scan_pending_ids_$userId")
    private fun totalCountKey(userId: String) = intPreferencesKey("scan_total_count_$userId")
}
