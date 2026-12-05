package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.CleEcoute
import com.lmelp.mobile.data.ecoute.ErreurEcoute
import com.lmelp.mobile.data.ecoute.EvenementLecteur
import com.lmelp.mobile.data.ecoute.LecteurAudio
import com.lmelp.mobile.data.ecoute.MESSAGE_SANS_CLE
import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.data.ecoute.RequetePassage
import com.lmelp.mobile.viewmodel.EtatLecture
import com.lmelp.mobile.viewmodel.LecteurPassageViewModel
import com.lmelp.mobile.viewmodel.LecteurUiState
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Lecteur factice : enregistre les ordres reçus, l'évènement est envoyé par le test. */
private class FakeLecteurAudio : LecteurAudio {
    val lectures = mutableListOf<Pair<RequetePassage, Long>>()
    var pauses = 0
    var reprises = 0
    var arrets = 0
    val sauts = mutableListOf<Long>()
    override var positionMs: Long = 0
    private var ecouteur: (EvenementLecteur) -> Unit = {}

    override fun definirEcouteur(ecouteur: (EvenementLecteur) -> Unit) { this.ecouteur = ecouteur }
    override fun lire(requete: RequetePassage, positionMs: Long) { lectures += requete to positionMs }
    override fun pause() { pauses++ }
    override fun reprendre() { reprises++ }
    override fun arreter() { arrets++ }
    override fun allerA(positionMs: Long) { sauts += positionMs; this.positionMs = positionMs }
    override fun liberer() {}

    fun emettre(evenement: EvenementLecteur) = ecouteur(evenement)
}

/** Issue #199 : lecteur de Passage fixé en bas d'écran (chargement, lecture, erreurs). */
@OptIn(ExperimentalCoroutinesApi::class)
class LecteurPassageViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val cle = CleEcoute("https://lmelp-streaming.exemple.fr", "cle-de-test") // pragma: allowlist secret
    private val cleFlow = MutableStateFlow<CleEcoute?>(cle)
    private val lecteur = FakeLecteurAudio()
    private val passage = PassageEcoute(
        episodeId = "ep1", livreId = "l1", debutMs = 2_508_000, finMs = 2_571_000,
        audioRelFilename = "2026/ep1.m4a", livreTitre = "Le Livre", emissionTitre = "L'émission"
    )

    private fun viewModel() = LecteurPassageViewModel(
        lecteur = lecteur,
        cleEcoute = cleFlow,
        delaisReessaiMs = listOf(1_000L, 2_000L)
    )

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `ecouter lance la lecture du Passage avec la cle et ses bornes`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()

        vm.ecouter(passage)

        val (requete, position) = lecteur.lectures.single()
        assertEquals("https://lmelp-streaming.exemple.fr/audios/2026/ep1.m4a", requete.url)
        assertEquals("cle-de-test", requete.enTetes["X-Lmelp-Cle"])
        assertEquals(2_508_000L to 2_571_000L, requete.debutMs to requete.finMs)
        assertEquals(0L, position)
        assertEquals(passage, vm.uiState.value.passage)
        assertEquals(EtatLecture.Chargement, vm.uiState.value.etat)
    }

    @Test
    fun `en lecture, la position dans le Passage avance`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage)
        lecteur.emettre(EvenementLecteur.EnLecture)
        assertEquals(EtatLecture.Lecture, vm.uiState.value.etat)

        lecteur.positionMs = 12_000
        advanceTimeBy(600)
        assertEquals(12_000L, vm.uiState.value.positionMs)
        vm.fermer()
    }

    @Test
    fun `lecture pause bascule entre pause et reprise`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage)
        lecteur.emettre(EvenementLecteur.EnLecture)

        vm.basculerLecture()
        assertEquals(1, lecteur.pauses)
        lecteur.emettre(EvenementLecteur.EnPause)
        assertEquals(EtatLecture.Pause, vm.uiState.value.etat)

        vm.basculerLecture()
        assertEquals(1, lecteur.reprises)
        vm.fermer()
    }

    @Test
    fun `cle refusee affiche le message sans reessayer`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage)

        lecteur.emettre(EvenementLecteur.Erreur(ErreurEcoute.CleRefusee))
        advanceTimeBy(10_000)

        assertEquals(EtatLecture.Erreur("Clé d'écoute refusée, rescannez le QR code"), vm.uiState.value.etat)
        assertEquals(1, lecteur.lectures.size)
    }

    @Test
    fun `debit depasse, reessaie apres une courte attente a la position atteinte`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage)
        lecteur.positionMs = 5_000

        lecteur.emettre(EvenementLecteur.Erreur(ErreurEcoute.DebitDepasse))
        assertEquals(EtatLecture.Chargement, vm.uiState.value.etat)
        advanceTimeBy(1_001)
        assertEquals(2, lecteur.lectures.size)
        assertEquals(5_000L, lecteur.lectures.last().second)

        lecteur.emettre(EvenementLecteur.Erreur(ErreurEcoute.DebitDepasse))
        advanceTimeBy(2_001)
        assertEquals(3, lecteur.lectures.size)

        lecteur.emettre(EvenementLecteur.Erreur(ErreurEcoute.DebitDepasse))
        advanceTimeBy(10_000)
        assertEquals(3, lecteur.lectures.size)
        assertEquals(EtatLecture.Erreur(ErreurEcoute.DebitDepasse.message), vm.uiState.value.etat)
    }

    @Test
    fun `debit depasse alors que la cle a disparu, message sans cle et pas de chargement sans fin`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage)
        cleFlow.value = null
        runCurrent()

        lecteur.emettre(EvenementLecteur.Erreur(ErreurEcoute.DebitDepasse))
        advanceTimeBy(10_000)

        assertEquals(EtatLecture.Erreur(MESSAGE_SANS_CLE), vm.uiState.value.etat)
        assertEquals(1, lecteur.lectures.size)
    }

    @Test
    fun `apres une erreur, lecture relance le Passage`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage)
        lecteur.emettre(EvenementLecteur.Erreur(ErreurEcoute.ServeurIndisponible))

        vm.basculerLecture()

        assertEquals(2, lecteur.lectures.size)
        assertEquals(EtatLecture.Chargement, vm.uiState.value.etat)
    }

    @Test
    fun `fin du Passage, lecture le reprend du debut`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage)
        lecteur.emettre(EvenementLecteur.EnLecture)

        lecteur.emettre(EvenementLecteur.Termine)
        assertEquals(EtatLecture.Termine, vm.uiState.value.etat)
        assertEquals(passage.dureeMs, vm.uiState.value.positionMs)

        vm.basculerLecture()
        assertEquals(0L, lecteur.lectures.last().second)
        assertEquals(2, lecteur.lectures.size)
    }

    @Test
    fun `fermer arrete la lecture et cache le lecteur`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage)
        lecteur.emettre(EvenementLecteur.EnLecture)

        vm.fermer()

        assertEquals(1, lecteur.arrets)
        assertNull(vm.uiState.value.passage)
    }

    @Test
    fun `ferme depuis la notification, le lecteur disparait de l'appli`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage)
        lecteur.emettre(EvenementLecteur.EnLecture)

        lecteur.emettre(EvenementLecteur.Ferme)
        advanceTimeBy(10_000)

        assertNull(vm.uiState.value.passage)
        assertEquals(0L, vm.uiState.value.positionMs)
        assertTrue(vm.uiState.value.cleConfiguree)
    }

    @Test
    fun `sans cle d'ecoute, rien n'est lu`() = runTest(dispatcher) {
        cleFlow.value = null
        val vm = viewModel()
        runCurrent()
        assertFalse(vm.uiState.value.cleConfiguree)

        vm.ecouter(passage)

        assertTrue(lecteur.lectures.isEmpty())
        assertTrue(vm.uiState.value.etat is EtatLecture.Erreur)
    }

    @Test
    fun `fin du Passage, le suivant de l'emission est propose sans etre enchaine`() = runTest(dispatcher) {
        val suivant = passage.copy(livreId = "l2", debutMs = 2_600_000, finMs = 2_700_000, livreTitre = "Le Suivant")
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage, passagesEmission = listOf(suivant, passage))
        lecteur.emettre(EvenementLecteur.EnLecture)

        lecteur.emettre(EvenementLecteur.Termine)
        advanceTimeBy(10_000)

        assertEquals(suivant, vm.uiState.value.suivant)
        assertEquals(1, lecteur.lectures.size)
    }

    @Test
    fun `ecouter le suivant lance sa lecture et propose celui d'apres`() = runTest(dispatcher) {
        val deuxieme = passage.copy(livreId = "l2", debutMs = 2_600_000, finMs = 2_700_000)
        val troisieme = passage.copy(livreId = "l3", debutMs = 2_800_000, finMs = 2_900_000)
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage, passagesEmission = listOf(passage, deuxieme, troisieme))
        lecteur.emettre(EvenementLecteur.Termine)

        vm.ecouterSuivant()

        assertEquals(deuxieme, vm.uiState.value.passage)
        assertEquals(2_600_000L, lecteur.lectures.last().first.debutMs)
        assertEquals(0L, vm.uiState.value.positionMs)
        assertEquals(troisieme, vm.uiState.value.suivant)

        lecteur.emettre(EvenementLecteur.Termine)
        vm.ecouterSuivant()
        assertEquals(troisieme, vm.uiState.value.passage)
        assertNull(vm.uiState.value.suivant)
    }

    @Test
    fun `depuis la fiche livre, pas de Passage suivant`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage)
        lecteur.emettre(EvenementLecteur.Termine)

        assertNull(vm.uiState.value.suivant)
        vm.ecouterSuivant()
        assertEquals(1, lecteur.lectures.size)
    }

    @Test
    fun `cle configuree connue du lecteur`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        assertTrue(vm.uiState.value.cleConfiguree)
    }

    @Test
    fun `en lecture, avancer et reculer de 10 s deplacent la position`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage)
        lecteur.emettre(EvenementLecteur.EnLecture)
        lecteur.positionMs = 30_000

        vm.avancer()
        assertEquals(listOf(40_000L), lecteur.sauts)
        assertEquals(40_000L, vm.uiState.value.positionMs)
        assertEquals(EtatLecture.Lecture, vm.uiState.value.etat)

        vm.reculer()
        assertEquals(listOf(40_000L, 30_000L), lecteur.sauts)
        assertEquals(30_000L, vm.uiState.value.positionMs)
        vm.fermer()
    }

    @Test
    fun `en pause, reculer pres du debut ramene a 0 00 et reste en pause`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage)
        lecteur.emettre(EvenementLecteur.EnLecture)
        lecteur.positionMs = 4_000
        lecteur.emettre(EvenementLecteur.EnPause)

        vm.reculer()

        assertEquals(listOf(0L), lecteur.sauts)
        assertEquals(0L, vm.uiState.value.positionMs)
        assertEquals(EtatLecture.Pause, vm.uiState.value.etat)
    }

    @Test
    fun `avancer au-dela de la fin termine le Passage et propose le suivant`() = runTest(dispatcher) {
        val suivant = passage.copy(livreId = "l2", debutMs = 2_600_000, finMs = 2_700_000, livreTitre = "Le Suivant")
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage, passagesEmission = listOf(passage, suivant))
        lecteur.emettre(EvenementLecteur.EnLecture)
        lecteur.positionMs = 58_000

        vm.avancer()

        assertEquals(listOf(passage.dureeMs), lecteur.sauts)
        assertEquals(EtatLecture.Termine, vm.uiState.value.etat)
        assertEquals(passage.dureeMs, vm.uiState.value.positionMs)
        assertEquals(suivant, vm.uiState.value.suivant)
        // La fin atteinte par le lecteur ne change rien.
        lecteur.emettre(EvenementLecteur.Termine)
        assertEquals(EtatLecture.Termine, vm.uiState.value.etat)
    }

    @Test
    fun `apres avancer au-dela de la fin, le Termine du lecteur ne change pas l'etat`() = runTest(dispatcher) {
        val suivant = passage.copy(livreId = "l2", debutMs = 2_600_000, finMs = 2_700_000, livreTitre = "Le Suivant")
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage, passagesEmission = listOf(passage, suivant))
        lecteur.emettre(EvenementLecteur.EnLecture)
        lecteur.positionMs = 58_000
        vm.avancer()
        val apresSaut = vm.uiState.value

        // Le lecteur réel, amené en fin de clip par allerA, confirme la fin un peu plus tard.
        lecteur.positionMs = 0
        lecteur.emettre(EvenementLecteur.Termine)
        advanceTimeBy(2_000)

        assertEquals(
            LecteurUiState(
                passage = passage, etat = EtatLecture.Termine, positionMs = passage.dureeMs,
                cleConfiguree = true, suivant = suivant
            ),
            apresSaut
        )
        assertEquals(apresSaut, vm.uiState.value)
    }

    @Test
    fun `pendant le chargement et en erreur, avancer et reculer ne font rien`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouter(passage)
        vm.avancer()
        vm.reculer()
        lecteur.emettre(EvenementLecteur.Erreur(ErreurEcoute.PasDeReseau))
        vm.avancer()
        vm.reculer()

        assertTrue(lecteur.sauts.isEmpty())
    }

    // --- Issue #214 : le rond d'un livre dans une liste enchaîne ses Passages ---

    private val long = passage.copy(episodeId = "ep-long", debutMs = 0, finMs = 900_000)
    private val moyen = passage.copy(episodeId = "ep-moyen", debutMs = 500, finMs = 300_500)
    private val court = passage.copy(episodeId = "ep-court", debutMs = 900, finMs = 60_900)

    @Test
    fun `ecouter un livre joue son premier Passage et propose le deuxieme`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()

        vm.ecouterLivre(listOf(long, moyen, court))

        assertEquals(long, vm.uiState.value.passage)
        assertEquals(moyen, vm.uiState.value.suivant)
        assertEquals(1, lecteur.lectures.size)
    }

    @Test
    fun `le suivant du livre n'est pas enchaine, l'auditeur le choisit`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouterLivre(listOf(long, moyen))
        lecteur.emettre(EvenementLecteur.EnLecture)

        lecteur.emettre(EvenementLecteur.Termine)
        advanceTimeBy(10_000)

        assertEquals(1, lecteur.lectures.size)
        assertEquals(moyen, vm.uiState.value.suivant)
    }

    @Test
    fun `ecouter le suivant parcourt les Passages du livre jusqu'au dernier`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouterLivre(listOf(long, moyen, court))

        vm.ecouterSuivant()
        assertEquals(moyen, vm.uiState.value.passage)
        assertEquals(court, vm.uiState.value.suivant)

        vm.ecouterSuivant()
        assertEquals(court, vm.uiState.value.passage)
        assertNull(vm.uiState.value.suivant)
        assertEquals(listOf(0L, 500L, 900L), lecteur.lectures.map { it.first.debutMs })
    }

    @Test
    fun `un livre a un seul Passage n'a pas de suivant`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()

        vm.ecouterLivre(listOf(long))

        assertEquals(long, vm.uiState.value.passage)
        assertNull(vm.uiState.value.suivant)
    }

    @Test
    fun `une liste vide ne lance rien`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()

        vm.ecouterLivre(emptyList())

        assertTrue(lecteur.lectures.isEmpty())
        assertNull(vm.uiState.value.passage)
    }

    @Test
    fun `la fiche emission garde sa regle du suivant apres avoir ecoute un livre`() = runTest(dispatcher) {
        val suivantEmission = passage.copy(livreId = "l2", debutMs = 2_600_000, finMs = 2_700_000)
        val vm = viewModel()
        runCurrent()
        vm.ecouterLivre(listOf(long, moyen))

        vm.ecouter(passage, passagesEmission = listOf(passage, suivantEmission))

        assertEquals(suivantEmission, vm.uiState.value.suivant)
    }

    @Test
    fun `la regle du livre ne survit pas a un Passage lance depuis une fiche livre`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouterLivre(listOf(long, moyen))

        vm.ecouter(passage)

        assertNull(vm.uiState.value.suivant)
    }

    // --- Issue #217 : deux Passages d'un livre dans une émission, enchaînés depuis la fiche livre ---

    private val electrochocs1 = passage.copy(debutMs = 100_000, finMs = 160_000)
    private val electrochocs2 = passage.copy(debutMs = 900_000, finMs = 990_000)

    @Test
    fun `depuis la fiche livre, le second Passage de l'emission demarre a la fin du premier`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouterEmissionDuLivre(listOf(electrochocs2, electrochocs1))
        assertEquals(electrochocs1, vm.uiState.value.passage)
        assertEquals(electrochocs2, vm.uiState.value.suivant)
        lecteur.emettre(EvenementLecteur.EnLecture)

        lecteur.emettre(EvenementLecteur.Termine)

        assertEquals(2, lecteur.lectures.size)
        val (requete, position) = lecteur.lectures.last()
        assertEquals(900_000L to 990_000L, requete.debutMs to requete.finMs)
        assertEquals(0L, position)
        assertEquals(electrochocs2, vm.uiState.value.passage)
        assertEquals(0L, vm.uiState.value.positionMs)
        assertEquals(EtatLecture.Chargement, vm.uiState.value.etat)
        assertNull(vm.uiState.value.suivant)
        vm.fermer()
    }

    @Test
    fun `apres le dernier Passage de l'emission, la lecture se termine`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouterEmissionDuLivre(listOf(electrochocs1, electrochocs2))
        lecteur.emettre(EvenementLecteur.Termine)

        lecteur.emettre(EvenementLecteur.Termine)

        assertEquals(2, lecteur.lectures.size)
        assertEquals(EtatLecture.Termine, vm.uiState.value.etat)
        assertEquals(electrochocs2, vm.uiState.value.passage)
    }

    @Test
    fun `avancer au-dela de la fin du premier Passage passe au second sans le terminer deux fois`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouterEmissionDuLivre(listOf(electrochocs1, electrochocs2))
        lecteur.emettre(EvenementLecteur.EnLecture)
        lecteur.positionMs = electrochocs1.dureeMs - 3_000

        vm.avancer()

        assertEquals(electrochocs2, vm.uiState.value.passage)
        assertEquals(2, lecteur.lectures.size)
        assertTrue(lecteur.sauts.isEmpty())
        vm.fermer()
    }

    @Test
    fun `un seul Passage dans l'emission, ou une liste vide, rien a enchainer`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouterEmissionDuLivre(emptyList())
        assertTrue(lecteur.lectures.isEmpty())

        vm.ecouterEmissionDuLivre(listOf(electrochocs1))
        lecteur.emettre(EvenementLecteur.Termine)

        assertEquals(1, lecteur.lectures.size)
        assertEquals(EtatLecture.Termine, vm.uiState.value.etat)
    }

    @Test
    fun `depuis la fiche emission, le Passage suivant reste propose et n'est pas enchaine`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouter(electrochocs1, listOf(electrochocs1, electrochocs2))
        assertEquals(electrochocs2, vm.uiState.value.suivant)

        lecteur.emettre(EvenementLecteur.Termine)

        assertEquals(1, lecteur.lectures.size)
        assertEquals(EtatLecture.Termine, vm.uiState.value.etat)
    }

    @Test
    fun `un Passage lance ensuite depuis une autre fiche n'est pas enchaine`() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        vm.ecouterEmissionDuLivre(listOf(electrochocs1, electrochocs2))
        vm.ecouter(passage)

        lecteur.emettre(EvenementLecteur.Termine)

        assertEquals(2, lecteur.lectures.size)
        assertEquals(EtatLecture.Termine, vm.uiState.value.etat)
    }
}
