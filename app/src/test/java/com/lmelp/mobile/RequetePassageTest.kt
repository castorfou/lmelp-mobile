package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.CleEcoute
import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.data.ecoute.requetePassage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Issue #199 : requête de lecture d'un Passage sur lmelp-streaming. */
class RequetePassageTest {

    private val cle = CleEcoute("https://lmelp-streaming.exemple.fr", "Q3xk9_aZ-0pLmN4rT8vW2yB6dF1hJ5sU") // pragma: allowlist secret

    private fun passage(audio: String) = PassageEcoute(
        episodeId = "ep1", livreId = "l1", debutMs = 2_508_000, finMs = 2_571_000,
        audioRelFilename = audio, livreTitre = "Livre", emissionTitre = "Émission"
    )

    @Test
    fun `url = base, audios, puis le chemin relatif`() {
        val requete = requetePassage(passage("2026/24613-15.11.2026-ITEMA_1.m4a"), cle)
        assertEquals("https://lmelp-streaming.exemple.fr/audios/2026/24613-15.11.2026-ITEMA_1.m4a", requete.url)
    }

    @Test
    fun `chaque segment du chemin est encode, pas les slash`() {
        val requete = requetePassage(passage("2026/Le masque & la plume #3 é.m4a"), cle)
        assertEquals(
            "https://lmelp-streaming.exemple.fr/audios/2026/Le%20masque%20%26%20la%20plume%20%233%20%C3%A9.m4a",
            requete.url
        )
    }

    @Test
    fun `slash initial du chemin relatif ignore`() {
        val requete = requetePassage(passage("/2026/a.m4a"), cle)
        assertEquals("https://lmelp-streaming.exemple.fr/audios/2026/a.m4a", requete.url)
    }

    @Test
    fun `cle passee en en-tete X-Lmelp-Cle, jamais dans l'url`() {
        val requete = requetePassage(passage("2026/a.m4a"), cle)
        assertEquals(mapOf("X-Lmelp-Cle" to cle.cle), requete.enTetes)
        assertFalse(requete.url.contains("cle"))
    }

    @Test
    fun `bornes de clipping = bornes du Passage, sans marge`() {
        val requete = requetePassage(passage("2026/a.m4a"), cle)
        assertEquals(2_508_000L, requete.debutMs)
        assertEquals(2_571_000L, requete.finMs)
    }

    @Test
    fun `titre du livre et emission pour la notification media (issue 201)`() {
        val requete = requetePassage(passage("2026/a.m4a"), cle)
        assertEquals("Livre", requete.titre)
        assertEquals("Émission", requete.sousTitre)
    }
}
