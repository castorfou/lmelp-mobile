package com.lmelp.mobile

import androidx.compose.ui.graphics.Color
import com.lmelp.mobile.data.db.PassageAvecEmissionRow
import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.data.ecoute.passageEcoute
import com.lmelp.mobile.data.model.PassageEntity
import com.lmelp.mobile.data.model.PassageUi
import com.lmelp.mobile.data.model.toUi
import com.lmelp.mobile.ui.lecteur.BLEU_PASSAGE_VERIFIE
import com.lmelp.mobile.ui.lecteur.OR_PASSAGE_VERIFIE
import com.lmelp.mobile.ui.lecteur.peutSignaler
import com.lmelp.mobile.ui.lecteur.styleRondEcoute
import com.lmelp.mobile.viewmodel.LecteurUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue #211 (suite de back-office-lmelp#446) : un Passage vérifié (figé, ou émission
 * validée, calculé à l'export) a un rond ▶ doré et ne se signale plus.
 */
class PassageVerifieTest {

    private val entite = PassageEntity(
        episodeId = "ep1", livreId = "l1", debutMs = 1_000, finMs = 61_000, origine = "corrige", verifie = 1
    )

    private fun passage(verifie: Boolean) = PassageEcoute(
        "ep1", "l1", 1_000, 61_000, "2026/ep1.m4a", "Le Livre", "L'émission", verifie = verifie
    )

    @Test
    fun `le Passage d'une fiche porte l'indicateur verifie de l'export`() {
        assertTrue(entite.toUi("2026/ep1.m4a").verifie)
        assertFalse(entite.copy(verifie = 0).toUi("2026/ep1.m4a").verifie)
        val row = PassageAvecEmissionRow(entite, emissionId = "e1", audioRelFilename = "2026/ep1.m4a")
        assertTrue(row.passage.toUi(row.audioRelFilename).verifie)
    }

    @Test
    fun `le Passage ecoute garde l'indicateur verifie`() {
        val ui = PassageUi("ep1", "l1", 1_000, 61_000, audioRelFilename = "2026/ep1.m4a", verifie = true)
        assertTrue(passageEcoute(ui, "Le Livre", "L'émission")!!.verifie)
        assertFalse(passageEcoute(ui.copy(verifie = false), "Le Livre", "L'émission")!!.verifie)
    }

    @Test
    fun `rond d'un Passage verifie fond or, bord et icone bleus`() {
        val style = styleRondEcoute(verifie = true, primaire = Color.Red, surPrimaire = Color.White)
        assertEquals(Color(0xFFFFD700), OR_PASSAGE_VERIFIE)
        assertEquals(Color(0xFF0D6EFD), BLEU_PASSAGE_VERIFIE)
        assertEquals(OR_PASSAGE_VERIFIE, style.fond)
        assertEquals(BLEU_PASSAGE_VERIFIE, style.bord)
        assertEquals(BLEU_PASSAGE_VERIFIE, style.icone)
        assertEquals("Écouter le Passage — Passage vérifié", style.description)
    }

    @Test
    fun `rond d'un Passage non verifie inchange`() {
        val style = styleRondEcoute(verifie = false, primaire = Color.Red, surPrimaire = Color.White)
        assertEquals(Color.Red, style.fond)
        assertNull(style.bord)
        assertEquals(Color.White, style.icone)
        assertEquals("Écouter le Passage", style.description)
    }

    @Test
    fun `un Passage verifie ne se signale pas`() {
        assertFalse(peutSignaler(LecteurUiState(passage = passage(verifie = true))))
        assertTrue(peutSignaler(LecteurUiState(passage = passage(verifie = false))))
        assertFalse(peutSignaler(LecteurUiState(passage = null)))
    }
}
