package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.CleEcoute
import com.lmelp.mobile.data.ecoute.CleEcouteStorage
import com.lmelp.mobile.data.ecoute.ResultatScan
import com.lmelp.mobile.data.ecoute.ScannerQrCode
import com.lmelp.mobile.viewmodel.CleEcouteViewModel
import kotlinx.coroutines.CompletableDeferred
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

private class FakeScanner(private val resultat: ResultatScan) : ScannerQrCode {
    override suspend fun scanner(): ResultatScan = resultat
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

    // Issue #209 : bouton « Scanner le QR code »

    @Test
    fun `QR code scanne valide demande une confirmation sans rien enregistrer`() {
        val storage = FakeCleEcouteStorage()
        val vm = CleEcouteViewModel(storage)
        vm.scannerQrCode(FakeScanner(ResultatScan.Lu(lien)))
        assertEquals(CleEcoute(base, cle), vm.uiState.value.lienAConfirmer)
        assertNull(vm.uiState.value.erreurLien)
        assertNull(storage.valeur.value)
    }

    @Test
    fun `QR code d'une cle invalide affiche le motif`() {
        val vm = CleEcouteViewModel(FakeCleEcouteStorage())
        vm.scannerQrCode(FakeScanner(ResultatScan.Lu("lmelp://ecoute?base=http%3A%2F%2Fx.fr&cle=$cle")))
        assertEquals("L'adresse doit commencer par https://", vm.uiState.value.erreurLien)
        assertNull(vm.uiState.value.lienAConfirmer)
    }

    @Test
    fun `QR code qui n'est pas un lien de cle d'ecoute affiche une erreur`() {
        val vm = CleEcouteViewModel(FakeCleEcouteStorage())
        vm.scannerQrCode(FakeScanner(ResultatScan.Lu("https://exemple.fr")))
        assertEquals(
            "Ce QR code n'est pas celui de la page « Configuration mobile » de lmelp.",
            vm.uiState.value.erreurLien
        )
        assertNull(vm.uiState.value.lienAConfirmer)
    }

    @Test
    fun `scan annule ne change rien`() {
        val vm = CleEcouteViewModel(FakeCleEcouteStorage())
        val avant = vm.uiState.value
        vm.scannerQrCode(FakeScanner(ResultatScan.Annule))
        assertEquals(avant, vm.uiState.value)
    }

    @Test
    fun `double tap sur Scanner ne lance qu'un scan`() {
        val vm = CleEcouteViewModel(FakeCleEcouteStorage())
        val scanEnCours = CompletableDeferred<ResultatScan>()
        var scansLances = 0
        val scanner = ScannerQrCode { scansLances++; scanEnCours.await() }
        vm.scannerQrCode(scanner)
        vm.scannerQrCode(scanner)
        assertEquals(1, scansLances)
        scanEnCours.complete(ResultatScan.Lu(lien))
        assertEquals(CleEcoute(base, cle), vm.uiState.value.lienAConfirmer)
    }

    @Test
    fun `apres un scan termine, un nouveau scan est possible`() {
        val vm = CleEcouteViewModel(FakeCleEcouteStorage())
        var scansLances = 0
        val scanner = ScannerQrCode { scansLances++; ResultatScan.Annule }
        vm.scannerQrCode(scanner)
        vm.scannerQrCode(scanner)
        assertEquals(2, scansLances)
    }

    @Test
    fun `scanner indisponible renvoie a la saisie a la main`() {
        val vm = CleEcouteViewModel(FakeCleEcouteStorage())
        vm.scannerQrCode(FakeScanner(ResultatScan.Indisponible))
        assertEquals(
            "Le scanner de QR code n'est pas disponible sur ce téléphone (services Google Play). " +
                "Saisissez l'adresse et la clé à la main.",
            vm.uiState.value.erreurLien
        )
        assertNull(vm.uiState.value.lienAConfirmer)
    }
}
