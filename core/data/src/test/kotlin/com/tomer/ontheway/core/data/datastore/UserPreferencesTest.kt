package com.tomer.ontheway.core.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class UserPreferencesTest {
    private val store = InMemoryDataStore()
    private val preferences = UserPreferences(store)

    private suspend fun userId() = preferences.userId.first()
    private suspend fun email() = preferences.signedInEmail.first()

    @Test
    fun `there is no user before onboarding`() = runTest {
        assertThat(userId()).isNull()
    }

    @Test
    fun `an install from before Gmail was optional keeps its address as the user`() = runTest {
        store.edit { it[stringPreferencesKey("signed_in_email")] = "a@example.com" }

        assertThat(userId()).isEqualTo("a@example.com")
    }

    @Test
    fun `packages added without Gmail stay with the user once Gmail is connected`() = runTest {
        preferences.disconnectGmail()
        val before = userId()
        preferences.connectGmail("a@example.com")

        assertThat(before).isNotNull()
        assertThat(userId()).isEqualTo(before)
        assertThat(email()).isEqualTo("a@example.com")
    }

    @Test
    fun `disconnecting and reconnecting the same mailbox keeps the user and the scan position`() = runTest {
        val historyId = stringPreferencesKey("gmail_history_id_a@example.com")
        store.edit {
            it[stringPreferencesKey("signed_in_email")] = "a@example.com"
            it[historyId] = "123"
        }

        preferences.disconnectGmail()
        assertThat(email()).isNull()
        assertThat(userId()).isEqualTo("a@example.com")

        preferences.connectGmail("a@example.com")
        assertThat(userId()).isEqualTo("a@example.com")
        assertThat(store.data.first()[historyId]).isEqualTo("123")
    }

    @Test
    fun `a different mailbox keeps the user but starts its scan from the beginning`() = runTest {
        val historyId = stringPreferencesKey("gmail_history_id_a@example.com")
        preferences.connectGmail("a@example.com")
        store.edit { it[historyId] = "123" }

        preferences.connectGmail("b@example.com")

        assertThat(userId()).isEqualTo("a@example.com")
        assertThat(store.data.first()[historyId]).isNull()
    }

    private class InMemoryDataStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }
}
