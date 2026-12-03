package com.lmelp.mobile

import androidx.compose.ui.graphics.Color
import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.ui.lecteur.ActionRond
import com.lmelp.mobile.ui.lecteur.AffichageRond
import com.lmelp.mobile.ui.lecteur.EtatRondEcoute
import com.lmelp.mobile.ui.lecteur.BLEU_PASSAGE_VERIFIE
import com.lmelp.mobile.ui.lecteur.OR_PASSAGE_VERIFIE
import com.lmelp.mobile.ui.lecteur.etatRondEcoute
import com.lmelp.mobile.ui.lecteur.styleRondEcoute
import com.lmelp.mobile.viewmodel.EtatLecture
import com.lmelp.mobile.viewmodel.LecteurUiState
import org.junit.Assert.assertEquals
import org.junit.Test

/** Issue #210 : le rond ▶ d'un Passage reflète l'état du Lecteur de Passages. */
class RondEcouteTest {

    private val passage = PassageEcoute(
        episodeId = "ep1", livreId = "l1", debutMs = 1_000, finMs = 61_000,
        audioRelFilename = "2026/ep1.m4a", livreTitre = "Le Livre", emissionTitre = "L'émission"
    )

    private val ecouter = EtatRondEcoute(AffichageRond.Ecouter, ActionRond.Ecouter)

    private fun rond(etat: EtatLecture) =
        etatRondEcoute("ep1", "l1", LecteurUiState(passage = passage, etat = etat))

    @Test
    fun `lecteur ferme, le rond lance le Passage`() {
        assertEquals(ecouter, etatRondEcoute("ep1", "l1", LecteurUiState(passage = null)))
    }

    @Test
    fun `un autre Passage en lecture, le rond lance le sien`() {
        val lecteur = LecteurUiState(passage = passage, etat = EtatLecture.Lecture)
        assertEquals(ecouter, etatRondEcoute("ep1", "l2", lecteur))
        assertEquals(ecouter, etatRondEcoute("ep2", "l1", lecteur))
    }

    @Test
    fun `Passage en lecture, le rond met en pause`() {
        assertEquals(EtatRondEcoute(AffichageRond.Pause, ActionRond.BasculerLecture), rond(EtatLecture.Lecture))
    }

    @Test
    fun `Passage en pause, le rond reprend`() {
        assertEquals(EtatRondEcoute(AffichageRond.Ecouter, ActionRond.BasculerLecture), rond(EtatLecture.Pause))
    }

    @Test
    fun `Passage en chargement, le rond affiche un spinner`() {
        assertEquals(
            EtatRondEcoute(AffichageRond.Chargement, ActionRond.BasculerLecture),
            rond(EtatLecture.Chargement)
        )
    }

    @Test
    fun `Passage termine, le rond le relance via le lecteur`() {
        assertEquals(EtatRondEcoute(AffichageRond.Ecouter, ActionRond.BasculerLecture), rond(EtatLecture.Termine))
    }

    @Test
    fun `Passage en erreur, le rond le relance a la position de l'erreur`() {
        assertEquals(
            EtatRondEcoute(AffichageRond.Ecouter, ActionRond.BasculerLecture),
            rond(EtatLecture.Erreur("Audio indisponible"))
        )
    }

    @Test
    fun `le Passage en cours n'est reconnu que par episodeId et livreId`() {
        val autreCopie = passage.copy(livreTitre = "Autre titre", emissionTitre = "Autre émission", verifie = true)
        val lecteur = LecteurUiState(passage = autreCopie, etat = EtatLecture.Lecture)
        assertEquals(
            EtatRondEcoute(AffichageRond.Pause, ActionRond.BasculerLecture),
            etatRondEcoute(passage.episodeId, passage.livreId, lecteur)
        )
    }

    @Test
    fun `rond d'un Passage verifie en lecture garde l'or et le bleu, description de pause`() {
        val style = styleRondEcoute(
            verifie = true, primaire = Color.Red, surPrimaire = Color.White, affichage = AffichageRond.Pause
        )
        assertEquals(OR_PASSAGE_VERIFIE, style.fond)
        assertEquals(BLEU_PASSAGE_VERIFIE, style.bord)
        assertEquals(BLEU_PASSAGE_VERIFIE, style.icone)
        assertEquals("Mettre en pause le Passage — Passage vérifié", style.description)
    }

    @Test
    fun `rond d'un Passage non verifie en lecture, description de pause`() {
        val style = styleRondEcoute(
            verifie = false, primaire = Color.Red, surPrimaire = Color.White, affichage = AffichageRond.Pause
        )
        assertEquals(Color.Red, style.fond)
        assertEquals("Mettre en pause le Passage", style.description)
    }
}
