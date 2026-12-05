package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.ui.lecteur.ActionRond
import com.lmelp.mobile.ui.lecteur.AffichageRond
import com.lmelp.mobile.ui.lecteur.etatRondEmissionLivre
import com.lmelp.mobile.ui.lecteur.toucherRondEmissionLivre
import com.lmelp.mobile.viewmodel.EtatLecture
import com.lmelp.mobile.viewmodel.LecteurUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue #217 : un livre peut avoir deux Passages dans une émission. Il n'a qu'un rond par
 * émission (fiche émission, fiche livre), qui suit le lecteur dès qu'un de ces Passages joue.
 */
class RondEmissionLivreTest {

    private fun passage(
        episodeId: String = "ep1", livreId: String = "l1", debutMs: Long, verifie: Boolean = false
    ) = PassageEcoute(
        episodeId = episodeId, livreId = livreId, debutMs = debutMs, finMs = debutMs + 60_000,
        audioRelFilename = "$episodeId.m4a", livreTitre = "Livre $livreId",
        emissionTitre = "Émission $episodeId", verifie = verifie
    )

    private val premier = passage(debutMs = 100_000)
    private val second = passage(debutMs = 900_000)
    private val deux = listOf(premier, second)

    private fun lecteur(passage: PassageEcoute?, etat: EtatLecture) =
        LecteurUiState(passage = passage, etat = etat)

    @Test
    fun `lecteur ferme, le rond propose d'ecouter`() {
        val etat = etatRondEmissionLivre(deux, LecteurUiState())

        assertEquals(AffichageRond.Ecouter, etat.affichage)
        assertEquals(ActionRond.Ecouter, etat.action)
    }

    @Test
    fun `l'un ou l'autre Passage en lecture fait afficher pause`() {
        deux.forEach { enLecture ->
            val etat = etatRondEmissionLivre(deux, lecteur(enLecture, EtatLecture.Lecture))

            assertEquals(AffichageRond.Pause, etat.affichage)
            assertEquals(ActionRond.BasculerLecture, etat.action)
        }
    }

    @Test
    fun `le meme livre dans une autre emission ne fait pas bouger ce rond`() {
        val ailleurs = passage(episodeId = "ep2", debutMs = 100_000)
        val etat = etatRondEmissionLivre(deux, lecteur(ailleurs, EtatLecture.Lecture))

        assertEquals(AffichageRond.Ecouter, etat.affichage)
        assertEquals(ActionRond.Ecouter, etat.action)
    }

    @Test
    fun `un autre livre de la meme emission ne fait pas bouger ce rond`() {
        val autreLivre = passage(livreId = "l2", debutMs = 500_000)
        val etat = etatRondEmissionLivre(deux, lecteur(autreLivre, EtatLecture.Lecture))

        assertEquals(AffichageRond.Ecouter, etat.affichage)
    }

    @Test
    fun `chargement et pause du lecteur`() {
        assertEquals(
            AffichageRond.Chargement,
            etatRondEmissionLivre(deux, lecteur(second, EtatLecture.Chargement)).affichage
        )
        assertEquals(
            AffichageRond.Ecouter,
            etatRondEmissionLivre(deux, lecteur(second, EtatLecture.Pause)).affichage
        )
    }

    @Test
    fun `dore seulement si tous les Passages sont verifies`() {
        val verifies = deux.map { it.copy(verifie = true) }

        assertTrue(etatRondEmissionLivre(verifies, LecteurUiState()).verifie)
        assertFalse(etatRondEmissionLivre(listOf(verifies[0], second), LecteurUiState()).verifie)
        assertFalse(etatRondEmissionLivre(emptyList(), LecteurUiState()).verifie)
    }

    @Test
    fun `un tap lance les Passages ou met en pause selon l'etat au moment du tap`() {
        val lances = mutableListOf<List<PassageEcoute>>()
        var bascules = 0

        toucherRondEmissionLivre(deux, LecteurUiState(), { lances += it }, { bascules++ })
        toucherRondEmissionLivre(deux, lecteur(second, EtatLecture.Lecture), { lances += it }, { bascules++ })

        assertEquals(listOf(deux), lances)
        assertEquals(1, bascules)
    }
}
