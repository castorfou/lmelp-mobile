package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.data.ecoute.passageSuivantDuLivre
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Issue #214 : le rond d'un livre dans une liste enchaîne ses Passages d'une émission à l'autre,
 * dans l'ordre de la liste (du plus long au plus court), pas par `debut_ms` d'un même épisode.
 */
class PassageSuivantLivreTest {

    private fun passage(episodeId: String, debutMs: Long = 0) = PassageEcoute(
        episodeId = episodeId, livreId = "l1", debutMs = debutMs, finMs = debutMs + 60_000,
        audioRelFilename = "$episodeId.m4a", livreTitre = "Livre", emissionTitre = "Émission $episodeId"
    )

    private val long = passage("long")
    private val moyen = passage("moyen")
    private val court = passage("court")
    private val livre = listOf(long, moyen, court)

    @Test
    fun `le suivant est le Passage d'apres dans l'ordre de la liste`() {
        assertEquals(moyen, passageSuivantDuLivre(livre, long))
        assertEquals(court, passageSuivantDuLivre(livre, moyen))
    }

    @Test
    fun `le dernier Passage n'a pas de suivant`() {
        assertNull(passageSuivantDuLivre(livre, court))
    }

    @Test
    fun `un livre a un seul Passage n'a pas de suivant`() {
        assertNull(passageSuivantDuLivre(listOf(long), long))
    }

    @Test
    fun `le suivant ignore debut_ms, seul l'ordre de la liste compte`() {
        val tardif = passage("tardif", debutMs = 9_000_000)
        val precoce = passage("precoce", debutMs = 1_000)

        assertEquals(precoce, passageSuivantDuLivre(listOf(tardif, precoce), tardif))
    }

    @Test
    fun `un Passage hors de la liste n'a pas de suivant`() {
        assertNull(passageSuivantDuLivre(livre, passage("ailleurs")))
        assertNull(passageSuivantDuLivre(emptyList(), long))
    }

    @Test
    fun `deux Passages du livre dans une meme emission sont deux elements distincts (#217)`() {
        val premier = passage("ep1", debutMs = 100_000)
        val second = passage("ep1", debutMs = 900_000)
        val ailleurs = passage("ep2")
        val liste = listOf(premier, second, ailleurs)

        assertEquals(second, passageSuivantDuLivre(liste, premier))
        assertEquals(ailleurs, passageSuivantDuLivre(liste, second))
    }
}
