package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.CleEcoute
import com.lmelp.mobile.data.ecoute.EvenementLecteur
import com.lmelp.mobile.data.ecoute.LecteurAudio
import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.data.ecoute.RequetePassage
import com.lmelp.mobile.ui.lecteur.toucherRondEmissionLivre
import com.lmelp.mobile.viewmodel.EtatLecture
import com.lmelp.mobile.viewmodel.LecteurPassageViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Lecteur factice : enregistre les ordres reçus, l'évènement est envoyé par le test. */
private class LecteurAudioEnregistreur : LecteurAudio {
    val lectures = mutableListOf<Pair<RequetePassage, Long>>()
    var pauses = 0
    var reprises = 0
    override var positionMs: Long = 0
    private var ecouteur: (EvenementLecteur) -> Unit = {}

    override fun definirEcouteur(ecouteur: (EvenementLecteur) -> Unit) { this.ecouteur = ecouteur }
    override fun lire(requete: RequetePassage, positionMs: Long) { lectures += requete to positionMs }
    override fun pause() { pauses++ }
    override fun reprendre() { reprises++ }
    override fun allerA(positionMs: Long) { this.positionMs = positionMs }
    override fun arreter() {}
    override fun liberer() {}

    fun emettre(evenement: EvenementLecteur) = ecouteur(evenement)
}

/** Issue #210 : un tap sur le rond d'une fiche pilote le Lecteur de Passages. */
@OptIn(ExperimentalCoroutinesApi::class)
class RondEcouteLecteurTest {

    private val dispatcher = StandardTestDispatcher()
    private val lecteur = LecteurAudioEnregistreur()
    private val passage = PassageEcoute(
        episodeId = "ep1", livreId = "l1", debutMs = 2_508_000, finMs = 2_571_000,
        audioRelFilename = "2026/ep1.m4a", livreTitre = "Le Livre", emissionTitre = "L'émission"
    )

    private fun viewModel() = LecteurPassageViewModel(
        lecteur = lecteur,
        cleEcoute = MutableStateFlow(CleEcoute("https://lmelp-streaming.exemple.fr", "cle-de-test")) // pragma: allowlist secret
    )

    private fun LecteurPassageViewModel.toucher(p: PassageEcoute) =
        toucherRondEmissionLivre(
            listOf(p), uiState.value, ecouter = { ecouter(it.first()) }, basculerLecture = ::basculerLecture
        )

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `en lecture, un tap met en pause et un second reprend a la meme position`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.toucher(passage)
        lecteur.emettre(EvenementLecteur.EnLecture)
        lecteur.positionMs = 12_000
        advanceTimeBy(600)

        vm.toucher(passage)
        assertEquals(1, lecteur.pauses)
        lecteur.emettre(EvenementLecteur.EnPause)
        assertEquals(EtatLecture.Pause, vm.uiState.value.etat)
        assertEquals(12_000L, vm.uiState.value.positionMs)

        vm.toucher(passage)
        assertEquals(1, lecteur.reprises)
        // Pas de relance depuis 0 : une seule lecture demandée, celle du premier tap
        assertEquals(1, lecteur.lectures.size)
        vm.fermer()
    }

    @Test
    fun `un tap sur le rond d'un autre Passage le lance depuis 0`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.toucher(passage)
        lecteur.emettre(EvenementLecteur.EnLecture)

        val autre = passage.copy(livreId = "l2", livreTitre = "Autre livre")
        vm.toucher(autre)

        assertEquals(0, lecteur.pauses)
        assertEquals(2, lecteur.lectures.size)
        assertEquals(0L, lecteur.lectures.last().second)
        assertEquals(autre, vm.uiState.value.passage)
        vm.fermer()
    }
}
