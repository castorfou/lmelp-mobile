package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.CleEcoute
import com.lmelp.mobile.ui.about.libellesCleEcoute
import org.junit.Assert.assertEquals
import org.junit.Test

/** Issue #209 : textes et boutons de la section « Écoute des Passages ». */
class CleEcouteSectionTest {

    @Test
    fun `sans cle, le scan est le bouton principal et le texte l'annonce`() {
        val libelles = libellesCleEcoute(null)
        assertEquals(
            "Aucune clé d'écoute. Scannez le QR code de la page « Configuration mobile » de lmelp, " +
                "ou saisissez l'adresse et la clé.",
            libelles.texte
        )
        assertEquals("Scanner le QR code", libelles.scanner)
        assertEquals("Saisir à la main", libelles.saisie)
        assertEquals(false, libelles.oubliPossible)
    }

    @Test
    fun `avec une cle, on peut rescanner, modifier ou oublier`() {
        val cle = CleEcoute("https://lmelp-streaming.exemple.fr", "abcdefgh1234")
        val libelles = libellesCleEcoute(cle)
        assertEquals(
            "Clé d'écoute enregistrée pour https://lmelp-streaming.exemple.fr (••••1234)",
            libelles.texte
        )
        assertEquals("Scanner un nouveau QR code", libelles.scanner)
        assertEquals("Modifier", libelles.saisie)
        assertEquals(true, libelles.oubliPossible)
    }
}
