package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.data.ecoute.passageSuivant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Issues #200 et #217 : Passage suivant = même émission, `debut_ms` croissant, tous livres confondus. */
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

    @Test
    fun `un livre a deux Passages dans l'emission, le second est propose apres le livre intercale (25-03-2012)`() {
        val electrochocs1 = passage("electrochocs", 100_000)
        val condottiere = passage("condottiere", 900_000)
        val electrochocs2 = passage("electrochocs", 1_700_000)
        val emission = listOf(electrochocs2, electrochocs1, condottiere)

        assertEquals(condottiere, passageSuivant(emission, electrochocs1))
        assertEquals(electrochocs2, passageSuivant(emission, condottiere))
        assertNull(passageSuivant(emission, electrochocs2))
    }

    @Test
    fun `deux Passages contigus du meme livre s'enchainent dans l'ordre chronologique`() {
        val premier = passage("electrochocs", 100_000)
        val second = passage("electrochocs", 400_000)
        assertEquals(second, passageSuivant(listOf(second, premier), premier))
    }
}
