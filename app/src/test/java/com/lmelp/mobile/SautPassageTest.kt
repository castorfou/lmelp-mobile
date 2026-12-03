package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.SautPassage
import com.lmelp.mobile.data.ecoute.sautDansPassage
import org.junit.Assert.assertEquals
import org.junit.Test

/** Issue #208 : reculer / avancer de 10 s, borné au Passage. */
class SautPassageTest {

    private val duree = 63_000L

    @Test
    fun `au milieu du Passage, on avance et on recule de 10 s`() {
        assertEquals(SautPassage.Position(40_000), sautDansPassage(30_000, 10_000, duree))
        assertEquals(SautPassage.Position(20_000), sautDansPassage(30_000, -10_000, duree))
    }

    @Test
    fun `pres du debut, reculer ramene a 0 00`() {
        assertEquals(SautPassage.Position(0), sautDansPassage(4_000, -10_000, duree))
    }

    @Test
    fun `pres de la fin, avancer termine le Passage`() {
        assertEquals(SautPassage.Fin, sautDansPassage(58_000, 10_000, duree))
        assertEquals(SautPassage.Fin, sautDansPassage(53_000, 10_000, duree))
    }

    @Test
    fun `juste avant la fin, avancer reste dans le Passage`() {
        assertEquals(SautPassage.Position(62_999), sautDansPassage(52_999, 10_000, duree))
    }
}
