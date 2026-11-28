package com.lmelp.mobile

import com.lmelp.mobile.ui.components.formatPassageLabel
import org.junit.Assert.assertEquals
import org.junit.Test

/** Durée d'un Passage affichée sur les fiches livre et émission (issue #197). */
class PassageLabelFormatTest {

    @Test
    fun `minutes arrondies`() = assertEquals("Passage 11 min", formatPassageLabel(667_260))

    @Test
    fun `une minute pile`() = assertEquals("Passage 1 min", formatPassageLabel(60_000))

    @Test
    fun `une minute et demie arrondie a deux`() = assertEquals("Passage 2 min", formatPassageLabel(90_000))

    @Test
    fun `moins de trente secondes`() = assertEquals("Passage < 1 min", formatPassageLabel(6_160))

    @Test
    fun `plus d'une heure reste en minutes`() = assertEquals("Passage 75 min", formatPassageLabel(4_500_000))
}
