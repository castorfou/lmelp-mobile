package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.data.ecoute.passageSuivant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Issue #200 : Passage suivant = même émission, `debut_ms` croissant. */
class PassageSuivantTest {

    private fun passage(livreId: String, debutMs: Long, episodeId: String = "ep1") = PassageEcoute(
        episodeId = episodeId, livreId = livreId, debutMs = debutMs, finMs = debutMs + 60_000,
        audioRelFilename = "2026/$episodeId.m4a", livreTitre = "Livre $livreId", emissionTitre = "Émission"
    )

    private val a = passage("a", 100_000)
    private val b = passage("b", 900_000)
    private val c = passage("c", 2_500_000)

    @Test
    fun `le suivant est le Passage qui commence juste apres, quel que soit l'ordre de la liste`() {
        assertEquals(b, passageSuivant(listOf(c, b, a), a))
        assertEquals(c, passageSuivant(listOf(c, b, a), b))
    }

    @Test
    fun `le dernier Passage de l'emission n'a pas de suivant`() {
        assertNull(passageSuivant(listOf(a, b, c), c))
    }

    @Test
    fun `une emission a un seul Passage n'a pas de suivant`() {
        assertNull(passageSuivant(listOf(a), a))
    }

    @Test
    fun `sans liste (fiche livre), pas de suivant`() {
        assertNull(passageSuivant(emptyList(), a))
    }

    @Test
    fun `un Passage d'un autre episode n'est jamais propose`() {
        val autre = passage("x", 500_000, episodeId = "ep2")
        assertNull(passageSuivant(listOf(a, autre), a))
    }
}
