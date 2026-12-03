package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.CleEcoute
import com.lmelp.mobile.data.ecoute.MotifSignalement
import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.data.ecoute.ResultatSignalement
import com.lmelp.mobile.data.ecoute.Signalement
import com.lmelp.mobile.data.ecoute.SignalementApi
import com.lmelp.mobile.viewmodel.SignalementViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeSignalementApi : SignalementApi {
    val envois = mutableListOf<Pair<Signalement, CleEcoute>>()
    var reponse = CompletableDeferred<ResultatSignalement>()
    override suspend fun envoyer(signalement: Signalement, cle: CleEcoute): ResultatSignalement {
        envois += signalement to cle
        return reponse.await()
    }
}

/** Issue #202 : dialogue « Signaler » du lecteur (motif, commentaire, envoi, résultat). */
@OptIn(ExperimentalCoroutinesApi::class)
class SignalementViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val cle = CleEcoute("https://lmelp-streaming.exemple.fr", "cle-de-test") // pragma: allowlist secret
    private val cleFlow = MutableStateFlow<CleEcoute?>(cle)
    private val api = FakeSignalementApi()
    private val passage = PassageEcoute(
        episodeId = "ep1", livreId = "l1", debutMs = 2_508_000, finMs = 2_571_000,
        audioRelFilename = "2026/ep1.m4a", livreTitre = "Le Livre", emissionTitre = "L'émission"
    )

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = SignalementViewModel(api, cleFlow)

    @Test
    fun `ouvrir fige le Passage et l'instant du signalement`() = runTest(dispatcher) {
        val vm = vm()
        vm.ouvrir(passage, positionMs = 52_400)

        val etat = vm.uiState.value
        assertEquals(passage, etat.passage)
        assertEquals(52_400L, etat.positionMs)
        assertNull(etat.motif)
        assertFalse(etat.peutEnvoyer)
    }

    @Test
    fun `envoyer transmet le signalement avec la cle, puis affiche le resultat`() = runTest(dispatcher) {
        val vm = vm()
        runCurrent()
        vm.ouvrir(passage, 52_400)
        vm.choisirMotif(MotifSignalement.FIN_TROP_TOT)
        vm.modifierCommentaire("coupé")
        assertTrue(vm.uiState.value.peutEnvoyer)

        vm.envoyer()
        runCurrent()
        assertTrue(vm.uiState.value.envoiEnCours)
        assertFalse(vm.uiState.value.peutEnvoyer)
        val (signalement, cleUtilisee) = api.envois.single()
        assertEquals(2_560_400L, signalement.instantMs)
        assertEquals(MotifSignalement.FIN_TROP_TOT, signalement.motif)
        assertEquals("coupé", signalement.commentaire)
        assertEquals(cle, cleUtilisee)

        api.reponse.complete(ResultatSignalement.Envoye)
        runCurrent()
        assertFalse(vm.uiState.value.envoiEnCours)
        assertEquals(ResultatSignalement.Envoye, vm.uiState.value.resultat)
    }

    @Test
    fun `le commentaire est borne a 500 caracteres`() = runTest(dispatcher) {
        val vm = vm()
        vm.ouvrir(passage, 0)
        vm.modifierCommentaire("a".repeat(501))
        assertEquals(500, vm.uiState.value.commentaire.length)
    }

    @Test
    fun `apres une erreur a reessayer, on peut renvoyer`() = runTest(dispatcher) {
        val vm = vm()
        runCurrent()
        vm.ouvrir(passage, 0)
        vm.choisirMotif(MotifSignalement.AUTRE)
        vm.envoyer()
        api.reponse.complete(ResultatSignalement.AReessayer(503))
        runCurrent()
        assertEquals(ResultatSignalement.AReessayer(503), vm.uiState.value.resultat)
        assertTrue(vm.uiState.value.peutEnvoyer)
    }

    @Test
    fun `sans cle d'ecoute, rien n'est envoye`() = runTest(dispatcher) {
        cleFlow.value = null
        val vm = vm()
        runCurrent()
        vm.ouvrir(passage, 0)
        vm.choisirMotif(MotifSignalement.AUTRE)
        vm.envoyer()
        runCurrent()
        assertTrue(api.envois.isEmpty())
        assertEquals(ResultatSignalement.SansCle, vm.uiState.value.resultat)
        assertEquals("Aucune clé d'écoute : scannez le QR code de lmelp (À propos)", vm.uiState.value.resultat?.message)
    }

    @Test
    fun `a l'ouverture, le message des signalements abandonnes est affiche puis ferme`() = runTest(dispatcher) {
        var appels = 0
        val vm = SignalementViewModel(api, cleFlow, prendreMessageAbandon = {
            appels++
            "1 signalement en attente n'a pas pu être envoyé : Ce Passage n'existe plus"
        })
        runCurrent()
        assertEquals(
            "1 signalement en attente n'a pas pu être envoyé : Ce Passage n'existe plus",
            vm.messageAbandon.value
        )
        vm.ouvrir(passage, 0)
        vm.fermer()
        assertEquals(1, appels)

        vm.fermerMessageAbandon()
        assertNull(vm.messageAbandon.value)
    }

    @Test
    fun `fermer cache le dialogue`() = runTest(dispatcher) {
        val vm = vm()
        vm.ouvrir(passage, 0)
        vm.fermer()
        assertNull(vm.uiState.value.passage)
    }
}
