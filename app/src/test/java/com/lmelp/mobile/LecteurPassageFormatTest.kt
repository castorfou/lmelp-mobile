package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.data.ecoute.passageEcoute
import com.lmelp.mobile.data.model.PassageUi
import com.lmelp.mobile.ui.lecteur.formatPositionPassage
import com.lmelp.mobile.ui.lecteur.libelleSuivant
import com.lmelp.mobile.viewmodel.EtatLecture
import com.lmelp.mobile.viewmodel.LecteurUiState
import com.lmelp.mobile.viewmodel.sautsActifs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Issue #199 : affichage du lecteur et Passage écoutable depuis les fiches. */
class LecteurPassageFormatTest {

    @Test
    fun `position et duree du Passage en minutes secondes`() {
        assertEquals("0:12 / 1:03", formatPositionPassage(12_400, 63_000))
        assertEquals("10:05 / 11:00", formatPositionPassage(605_000, 660_000))
    }

    @Test
    fun `position negative ou au dela de la fin ramenee dans le Passage`() {
        assertEquals("0:00 / 1:00", formatPositionPassage(-5, 60_000))
        assertEquals("1:00 / 1:00", formatPositionPassage(61_000, 60_000))
    }

    @Test
    fun `Passage d'une fiche ecoutable seulement si son audio est connu`() {
        val ui = PassageUi("ep1", "l1", 1_000, 61_000, audioRelFilename = "2026/ep1.m4a")
        assertEquals(
            PassageEcoute("ep1", "l1", 1_000, 61_000, "2026/ep1.m4a", "Le Livre", "L'émission"),
            passageEcoute(ui, livreTitre = "Le Livre", emissionTitre = "L'émission")
        )
        assertNull(passageEcoute(ui.copy(audioRelFilename = null), "Le Livre", "L'émission"))
    }

    @Test
    fun `le Passage suivant n'est propose qu'a la fin du Passage (issue 200)`() {
        val courant = PassageEcoute("ep1", "l1", 1_000, 61_000, "2026/ep1.m4a", "Le Livre", "L'émission")
        val suivant = courant.copy(livreId = "l2", debutMs = 70_000, finMs = 90_000, livreTitre = "Le Suivant")
        val enLecture = LecteurUiState(passage = courant, etat = EtatLecture.Lecture, suivant = suivant)

        assertNull(libelleSuivant(enLecture))
        assertEquals("Suivant : Le Suivant", libelleSuivant(enLecture.copy(etat = EtatLecture.Termine)))
        assertNull(libelleSuivant(enLecture.copy(etat = EtatLecture.Termine, suivant = null)))
    }

    @Test
    fun `reculer et avancer actifs en lecture et en pause seulement (issue 208)`() {
        assertTrue(sautsActifs(EtatLecture.Lecture))
        assertTrue(sautsActifs(EtatLecture.Pause))
        assertFalse(sautsActifs(EtatLecture.Chargement))
        assertFalse(sautsActifs(EtatLecture.Erreur("Pas de réseau")))
        assertFalse(sautsActifs(EtatLecture.Termine))
    }
}
