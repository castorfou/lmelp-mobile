package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.CleEcoute
import com.lmelp.mobile.data.ecoute.CleEcouteStorage
import com.lmelp.mobile.viewmodel.CleEcouteViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

private class FakeCleEcouteStorage(initiale: CleEcoute? = null) : CleEcouteStorage {
    val valeur = MutableStateFlow(initiale)
    override val cleEcoute: Flow<CleEcoute?> = valeur
    override suspend fun enregistrerCleEcoute(cleEcoute: CleEcoute) { valeur.value = cleEcoute }
    override suspend fun oublierCleEcoute() { valeur.value = null }
}

/** Issue #198 : réception du lien du QR code, confirmation, saisie manuelle et oubli. */
@OptIn(ExperimentalCoroutinesApi::class)
class CleEcouteViewModelTest {

    private val base = "https://lmelp-streaming.exemple.fr"
    private val cle = "Q3xk9_aZ-0pLmN4rT8vW2yB6dF1hJ5sU" // pragma: allowlist secret (fausse clé de test)
    private val lien = "lmelp://ecoute?base=https%3A%2F%2Flmelp-streaming.exemple.fr&cle=$cle"

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `affiche la cle deja enregistree`() {
        val vm = CleEcouteViewModel(FakeCleEcouteStorage(CleEcoute(base, cle)))
        assertEquals(CleEcoute(base, cle), vm.uiState.value.cleEnregistree)
    }

    @Test
    fun `lien recu demande une confirmation sans rien enregistrer`() {
        val storage = FakeCleEcouteStorage()
        val vm = CleEcouteViewModel(storage)
        vm.onLienRecu(lien)
        assertEquals(CleEcoute(base, cle), vm.uiState.value.lienAConfirmer)
        assertNull(storage.valeur.value)
    }

    @Test
    fun `confirmation enregistre la cle du lien`() {
        val storage = FakeCleEcouteStorage()
        val vm = CleEcouteViewModel(storage)
        vm.onLienRecu(lien)
        vm.confirmerLien()
        assertEquals(CleEcoute(base, cle), storage.valeur.value)
        assertEquals(CleEcoute(base, cle), vm.uiState.value.cleEnregistree)
        assertNull(vm.uiState.value.lienAConfirmer)
    }

    @Test
    fun `refus garde l'ancienne cle`() {
        val ancienne = CleEcoute("https://ancienne.exemple.fr", "ancienne")
        val storage = FakeCleEcouteStorage(ancienne)
        val vm = CleEcouteViewModel(storage)
        vm.onLienRecu(lien)
        vm.refuserLien()
        assertEquals(ancienne, storage.valeur.value)
        assertNull(vm.uiState.value.lienAConfirmer)
    }

    @Test
    fun `lien invalide affiche une erreur sans confirmation`() {
        val vm = CleEcouteViewModel(FakeCleEcouteStorage())
        vm.onLienRecu("lmelp://ecoute?base=http%3A%2F%2Fx.fr&cle=$cle")
        assertEquals("L'adresse doit commencer par https://", vm.uiState.value.erreurLien)
        assertNull(vm.uiState.value.lienAConfirmer)
    }

    @Test
    fun `autre lien ignore`() {
        val vm = CleEcouteViewModel(FakeCleEcouteStorage())
        vm.onLienRecu("https://exemple.fr")
        assertNull(vm.uiState.value.erreurLien)
        assertNull(vm.uiState.value.lienAConfirmer)
    }

    @Test
    fun `saisie manuelle valide enregistre`() {
        val storage = FakeCleEcouteStorage()
        val vm = CleEcouteViewModel(storage)
        vm.enregistrerSaisie("$base/", " $cle ")
        assertEquals(CleEcoute(base, cle), storage.valeur.value)
        assertNull(vm.uiState.value.erreurSaisie)
    }

    @Test
    fun `saisie manuelle invalide affiche le motif`() {
        val storage = FakeCleEcouteStorage()
        val vm = CleEcouteViewModel(storage)
        vm.enregistrerSaisie(base, "")
        assertEquals("Clé manquante", vm.uiState.value.erreurSaisie)
        assertNull(storage.valeur.value)
    }

    @Test
    fun `oubli efface la cle`() {
        val storage = FakeCleEcouteStorage(CleEcoute(base, cle))
        val vm = CleEcouteViewModel(storage)
        assertNotNull(vm.uiState.value.cleEnregistree)
        vm.oublier()
        assertNull(storage.valeur.value)
        assertNull(vm.uiState.value.cleEnregistree)
    }

    @Test
    fun `annuler la saisie efface l'erreur`() {
        val vm = CleEcouteViewModel(FakeCleEcouteStorage())
        vm.enregistrerSaisie(base, "")
        vm.annulerSaisie()
        assertNull(vm.uiState.value.erreurSaisie)
    }
}
