package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.ui.lecteur.ActionRond
import com.lmelp.mobile.ui.lecteur.AffichageRond
import com.lmelp.mobile.ui.lecteur.etatRondLivre
import com.lmelp.mobile.ui.lecteur.toucherRondLivre
import com.lmelp.mobile.viewmodel.EtatLecture
import com.lmelp.mobile.viewmodel.LecteurUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue #214 : dans une liste, un rond représente un livre, donc tous ses Passages. Il suit le
 * Lecteur de Passages dès que celui-ci joue n'importe lequel d'entre eux.
 */
class RondEcouteLivreTest {

    private fun passage(episodeId: String, livreId: String = "l1", verifie: Boolean = false) = PassageEcoute(
        episodeId = episodeId, livreId = livreId, debutMs = 0, finMs = 60_000,
        audioRelFilename = "$episodeId.m4a", livreTitre = "Livre $livreId",
        emissionTitre = "Émission $episodeId", verifie = verifie
    )

    private val deuxPassages = listOf(passage("ep-long"), passage("ep-court"))

    private fun lecteurJouant(passage: PassageEcoute?, etat: EtatLecture) =
        LecteurUiState(passage = passage, etat = etat)

    @Test
    fun `lecteur ferme, le rond propose d'ecouter`() {
        val etat = etatRondLivre(deuxPassages, LecteurUiState())

        assertEquals(AffichageRond.Ecouter, etat.affichage)
        assertEquals(ActionRond.Ecouter, etat.action)
    }

    @Test
    fun `lecteur sur un autre livre, le rond propose d'ecouter`() {
        val etat = etatRondLivre(deuxPassages, lecteurJouant(passage("ep-x", livreId = "l2"), EtatLecture.Lecture))

        assertEquals(AffichageRond.Ecouter, etat.affichage)
        assertEquals(ActionRond.Ecouter, etat.action)
    }

    @Test
    fun `n'importe quel Passage du livre en lecture fait afficher pause, meme le second`() {
        listOf("ep-long", "ep-court").forEach { episode ->
            val etat = etatRondLivre(deuxPassages, lecteurJouant(passage(episode), EtatLecture.Lecture))

            assertEquals(AffichageRond.Pause, etat.affichage)
            assertEquals(ActionRond.BasculerLecture, etat.action)
        }
    }

    @Test
    fun `un Passage du livre joue depuis une fiche emission compte aussi`() {
        val depuisFiche = passage("ep-ailleurs")

        val etat = etatRondLivre(deuxPassages, lecteurJouant(depuisFiche, EtatLecture.Lecture))

        assertEquals(AffichageRond.Pause, etat.affichage)
    }

    @Test
    fun `chargement affiche le spinner`() {
        val etat = etatRondLivre(deuxPassages, lecteurJouant(passage("ep-long"), EtatLecture.Chargement))

        assertEquals(AffichageRond.Chargement, etat.affichage)
        assertEquals(ActionRond.BasculerLecture, etat.action)
    }

    @Test
    fun `en pause, a la fin ou en erreur le rond propose de reprendre`() {
        listOf(EtatLecture.Pause, EtatLecture.Termine, EtatLecture.Erreur("boom")).forEach { etatLecture ->
            val etat = etatRondLivre(deuxPassages, lecteurJouant(passage("ep-long"), etatLecture))

            assertEquals(AffichageRond.Ecouter, etat.affichage)
            assertEquals(ActionRond.BasculerLecture, etat.action)
        }
    }

    @Test
    fun `dore seulement si tous les Passages du livre sont verifies`() {
        val tousVerifies = listOf(passage("a", verifie = true), passage("b", verifie = true))
        val unSeul = listOf(passage("a", verifie = true), passage("b"))
        val aucun = listOf(passage("a"), passage("b"))

        assertTrue(etatRondLivre(tousVerifies, LecteurUiState()).verifie)
        assertFalse(etatRondLivre(unSeul, LecteurUiState()).verifie)
        assertFalse(etatRondLivre(aucun, LecteurUiState()).verifie)
    }

    @Test
    fun `le statut verifie ne depend pas du lecteur`() {
        val verifies = listOf(passage("a", verifie = true))

        val etat = etatRondLivre(verifies, lecteurJouant(passage("a", verifie = true), EtatLecture.Lecture))

        assertTrue(etat.verifie)
    }

    @Test
    fun `tap avec le lecteur ailleurs lance la liste complete du livre`() {
        var lancee: List<PassageEcoute>? = null
        var bascule = 0

        toucherRondLivre(deuxPassages, LecteurUiState(), ecouter = { lancee = it }, basculerLecture = { bascule++ })

        assertEquals(deuxPassages, lancee)
        assertEquals(0, bascule)
    }

    @Test
    fun `tap pendant que le lecteur joue le livre met en pause sans relancer`() {
        var lancee: List<PassageEcoute>? = null
        var bascule = 0

        toucherRondLivre(
            deuxPassages, lecteurJouant(passage("ep-court"), EtatLecture.Lecture),
            ecouter = { lancee = it }, basculerLecture = { bascule++ }
        )

        assertEquals(null, lancee)
        assertEquals(1, bascule)
    }
}
