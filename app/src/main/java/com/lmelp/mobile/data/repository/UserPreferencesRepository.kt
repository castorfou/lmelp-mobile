package com.lmelp.mobile.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lmelp.mobile.data.ecoute.CleEcoute
import com.lmelp.mobile.data.ecoute.CleEcouteStorage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_prefs")

/** Interface extraite pour permettre le test unitaire sans Context/DataStore.
 * Au niveau du fichier, pas imbriquée : Kotlin 2.4 refuse qu'une classe implémente
 * sa propre interface imbriquée (issue #158). */
interface PinnedReadingStorage {
    val pinnedReading: Flow<Set<String>>
    suspend fun togglePinnedReading(livreId: String)
    suspend fun removePinned(livreId: String)

    /** Livres dont l'auto-épinglage (progression Calibre/KOReader en cours) a été
     * explicitement refusé par l'utilisateur — voir issue #131. */
    val autoPinDismissed: Flow<Set<String>>
    suspend fun dismissAutoPin(livreId: String)
    suspend fun clearAutoPinDismissed(livreId: String)
}

class UserPreferencesRepository(
    private val dataStore: DataStore<Preferences>
) : PinnedReadingStorage, CleEcouteStorage {

    constructor(context: Context) : this(context.dataStore)

    private val SHOW_HORS_MASQUE = booleanPreferencesKey("show_hors_masque")
    private val PINNED_READING = stringSetPreferencesKey("pinned_reading")
    private val AUTO_PIN_DISMISSED = stringSetPreferencesKey("auto_pin_dismissed")
    private val ECOUTE_BASE = stringPreferencesKey("ecoute_base")
    private val ECOUTE_CLE = stringPreferencesKey("ecoute_cle")

    val showHorsMasque: Flow<Boolean> = dataStore.data
        .map { prefs -> prefs[SHOW_HORS_MASQUE] ?: true }

    override val pinnedReading: Flow<Set<String>> = dataStore.data
        .map { prefs -> prefs[PINNED_READING] ?: emptySet() }

    override val autoPinDismissed: Flow<Set<String>> = dataStore.data
        .map { prefs -> prefs[AUTO_PIN_DISMISSED] ?: emptySet() }

    override val cleEcoute: Flow<CleEcoute?> = dataStore.data.map { prefs ->
        val base = prefs[ECOUTE_BASE]
        val cle = prefs[ECOUTE_CLE]
        if (base != null && cle != null) CleEcoute(base, cle) else null
    }

    override suspend fun enregistrerCleEcoute(cleEcoute: CleEcoute) {
        dataStore.edit { prefs ->
            prefs[ECOUTE_BASE] = cleEcoute.base
            prefs[ECOUTE_CLE] = cleEcoute.cle
        }
    }

    override suspend fun oublierCleEcoute() {
        dataStore.edit { prefs ->
            prefs.remove(ECOUTE_BASE)
            prefs.remove(ECOUTE_CLE)
        }
    }

    suspend fun setShowHorsMasque(show: Boolean) {
        dataStore.edit { prefs ->
            prefs[SHOW_HORS_MASQUE] = show
        }
    }

    override suspend fun togglePinnedReading(livreId: String) {
        dataStore.edit { prefs ->
            val current = prefs[PINNED_READING] ?: emptySet()
            prefs[PINNED_READING] = if (livreId in current) current - livreId else current + livreId
        }
    }

    override suspend fun removePinned(livreId: String) {
        dataStore.edit { prefs ->
            val current = prefs[PINNED_READING] ?: emptySet()
            prefs[PINNED_READING] = current - livreId
        }
    }

    override suspend fun dismissAutoPin(livreId: String) {
        dataStore.edit { prefs ->
            val current = prefs[AUTO_PIN_DISMISSED] ?: emptySet()
            prefs[AUTO_PIN_DISMISSED] = current + livreId
        }
    }

    override suspend fun clearAutoPinDismissed(livreId: String) {
        dataStore.edit { prefs ->
            val current = prefs[AUTO_PIN_DISMISSED] ?: emptySet()
            prefs[AUTO_PIN_DISMISSED] = current - livreId
        }
    }
}
