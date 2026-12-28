package pt.aguiarvieira.vigilum.account

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/** The account registry, kept as JSON in a DataStore. */
class AccountRepository(
    private val store: DataStore<Preferences>,
    private val json: Json,
) {
    val registry: Flow<AccountRegistry> = store.data.map { prefs ->
        prefs[KEY]?.let { runCatching { json.decodeFromString(AccountRegistry.serializer(), it) }.getOrNull() } ?: AccountRegistry()
    }

    suspend fun current(): Account? = registry.first().current

    /** Adds [account] (replacing one with the same id) and makes it current. */
    suspend fun add(account: Account) = update { reg ->
        reg.copy(accounts = reg.accounts.filterNot { it.id == account.id } + account, currentId = account.id)
    }

    /** Removes an account; another one, if any, becomes current. */
    suspend fun remove(id: String) = update { reg ->
        val rest = reg.accounts.filterNot { it.id == id }
        reg.copy(accounts = rest, currentId = if (reg.currentId == id) rest.firstOrNull()?.id else reg.currentId)
    }

    private suspend fun update(change: (AccountRegistry) -> AccountRegistry) {
        store.edit { prefs ->
            val reg = prefs[KEY]?.let { runCatching { json.decodeFromString(AccountRegistry.serializer(), it) }.getOrNull() } ?: AccountRegistry()
            prefs[KEY] = json.encodeToString(AccountRegistry.serializer(), change(reg))
        }
    }

    private companion object {
        val KEY = stringPreferencesKey("registry")
    }
}
