package com.lmelp.mobile

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.lmelp.mobile.data.ecoute.CleEcoute
import com.lmelp.mobile.data.repository.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Issue #198 : la clé d'écoute est gardée localement (DataStore), et peut être oubliée. */
class CleEcouteStorageTest {

    @get:Rule
    val dossier = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @After
    fun fermer() = scope.cancel()

    private fun stockage(nom: String = "prefs") = UserPreferencesRepository(
        PreferenceDataStoreFactory.create(scope = scope) { dossier.root.resolve("$nom.preferences_pb") }
    )

    private val cle = CleEcoute("https://lmelp-streaming.exemple.fr", "Q3xk9_aZ-0pLmN4rT8vW2yB6dF1hJ5sU")

    @Test
    fun `aucune cle au depart`() = runBlocking {
        assertNull(stockage().cleEcoute.first())
    }

    @Test
    fun `cle enregistree puis relue`() = runBlocking {
        val stockage = stockage()
        stockage.enregistrerCleEcoute(cle)
        assertEquals(cle, stockage.cleEcoute.first())
    }

    @Test
    fun `nouvelle cle remplace l'ancienne`() = runBlocking {
        val stockage = stockage()
        stockage.enregistrerCleEcoute(cle)
        val nouvelle = CleEcoute("https://autre.exemple.fr", "nouvelle")
        stockage.enregistrerCleEcoute(nouvelle)
        assertEquals(nouvelle, stockage.cleEcoute.first())
    }

    @Test
    fun `cle oubliee`() = runBlocking {
        val stockage = stockage()
        stockage.enregistrerCleEcoute(cle)
        stockage.oublierCleEcoute()
        assertNull(stockage.cleEcoute.first())
    }
}
