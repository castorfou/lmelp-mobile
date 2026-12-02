package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.MotifSignalement
import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.data.ecoute.corpsSignalement
import com.lmelp.mobile.data.ecoute.signalement
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Issue #202 : signalement d'un Passage mal découpé, corps du `POST <base>/signalements` (contrat #195). */
class SignalementTest {

    private val passage = PassageEcoute(
        episodeId = "6af98629a3c9beafb9dcb702", livreId = "livre1", // pragma: allowlist secret
        debutMs = 2_508_000, finMs = 2_571_000,
        audioRelFilename = "2026/ep1.m4a", livreTitre = "Le Livre", emissionTitre = "L'émission"
    )

    @Test
    fun `instant_ms est la position dans l'audio de l'episode`() {
        val s = signalement(passage, positionMs = 52_400, motif = MotifSignalement.FIN_TROP_TOT, commentaire = "")
        assertEquals(2_560_400L, s.instantMs)
    }

    @Test
    fun `instant_ms reste dans les bornes du Passage`() {
        assertEquals(2_571_000L, signalement(passage, 999_999, MotifSignalement.AUTRE, "").instantMs)
        assertEquals(2_508_000L, signalement(passage, -5, MotifSignalement.AUTRE, "").instantMs)
    }

    @Test
    fun `le corps reprend l'exemple du contrat, en entiers`() {
        val s = signalement(passage, 52_400, MotifSignalement.FIN_TROP_TOT, "coupé au milieu de la phrase")

        val json = JSONObject(corpsSignalement(s))

        assertEquals("6af98629a3c9beafb9dcb702", json.getString("episode_id")) // pragma: allowlist secret
        assertEquals("livre1", json.getString("livre_id"))
        assertEquals(2_508_000, json.get("debut_ms"))
        assertEquals(2_571_000, json.get("fin_ms"))
        assertEquals("fin_trop_tot", json.getString("motif"))
        assertEquals(2_560_400, json.get("instant_ms"))
        assertEquals("coupé au milieu de la phrase", json.getString("commentaire"))
        assertFalse(corpsSignalement(s).contains("."))
    }

    @Test
    fun `sans commentaire, le champ est absent`() {
        val s = signalement(passage, 0, MotifSignalement.MAUVAIS_LIVRE, "   ")
        assertFalse(JSONObject(corpsSignalement(s)).has("commentaire"))
    }

    @Test
    fun `le commentaire est coupe a 500 caracteres`() {
        val s = signalement(passage, 0, MotifSignalement.AUTRE, "a".repeat(600))
        assertEquals(500, s.commentaire!!.length)
    }

    @Test
    fun `codes et libelles des motifs`() {
        assertEquals(
            listOf("debut_trop_tot", "fin_trop_tot", "deborde", "mauvais_livre", "autre"),
            MotifSignalement.entries.map { it.code }
        )
        assertEquals(
            listOf("Début trop tôt", "Fin trop tôt", "Déborde sur un autre livre", "Mauvais livre", "Autre"),
            MotifSignalement.entries.map { it.libelle }
        )
    }
}
