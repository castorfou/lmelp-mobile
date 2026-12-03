package com.lmelp.mobile

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.graphics.Color
import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.ui.lecteur.ActionRond
import com.lmelp.mobile.ui.lecteur.AffichageRond
import com.lmelp.mobile.ui.lecteur.EtatRondEcoute
import com.lmelp.mobile.ui.lecteur.BLEU_PASSAGE_VERIFIE
import com.lmelp.mobile.ui.lecteur.OR_PASSAGE_VERIFIE
import com.lmelp.mobile.ui.lecteur.affichageRondPassage
import com.lmelp.mobile.ui.lecteur.etatRondEcoute
import com.lmelp.mobile.ui.lecteur.styleRondEcoute
import com.lmelp.mobile.viewmodel.EtatLecture
import com.lmelp.mobile.viewmodel.LecteurUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    // Icône et description du rond : une seule table, hors du composable

    private fun style(affichage: AffichageRond, verifie: Boolean = false) =
        styleRondEcoute(verifie = verifie, primaire = Color.Red, surPrimaire = Color.White, affichage = affichage)

    @Test
    fun `rond a l'arret, icone lecture`() {
        assertEquals(Icons.Filled.PlayArrow, style(AffichageRond.Ecouter).symbole)
        assertEquals("Écouter le Passage", style(AffichageRond.Ecouter).description)
    }

    @Test
    fun `rond en lecture, icone pause`() {
        assertEquals(Icons.Filled.Pause, style(AffichageRond.Pause).symbole)
    }

    @Test
    fun `rond en chargement, pas d'icone mais un spinner decrit`() {
        assertNull(style(AffichageRond.Chargement).symbole)
        assertEquals("Chargement du Passage", style(AffichageRond.Chargement).description)
    }

    @Test
    fun `rond d'un Passage verifie en chargement garde le suffixe`() {
        assertEquals(
            "Chargement du Passage — Passage vérifié",
            style(AffichageRond.Chargement, verifie = true).description
        )
    }

    // Fiches livre et émission : rond d'un Passage éventuel

    @Test
    fun `pas de Passage, rond a l'arret`() {
        assertEquals(AffichageRond.Ecouter, affichageRondPassage(null, LecteurUiState(passage = passage, etat = EtatLecture.Lecture)))
    }

    @Test
    fun `Passage du lecteur en lecture, rond en pause`() {
        assertEquals(AffichageRond.Pause, affichageRondPassage(passage, LecteurUiState(passage = passage, etat = EtatLecture.Lecture)))
    }
}
