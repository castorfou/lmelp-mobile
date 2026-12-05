package com.lmelp.mobile

import com.lmelp.mobile.data.db.PassageDeLivreRow
import com.lmelp.mobile.data.db.PassagesDao
import com.lmelp.mobile.data.model.PassageEntity
import com.lmelp.mobile.data.repository.PassagesRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/**
 * Issue #214 : les Passages de tous les livres d'une liste (Palmarès, OnKindle, Recommandations,
 * Auteur), en une requête groupée, prêts à être écoutés à la suite.
 */
class PassagesParLivreRepositoryTest {

    private fun row(
        livreId: String,
        episodeId: String,
        dureeMs: Long,
        emissionDate: String,
        audio: String? = "2026/$episodeId.m4a",
        verifie: Int = 0,
        debutMs: Long = 1_000
    ) = PassageDeLivreRow(
        passage = PassageEntity(
            episodeId = episodeId, livreId = livreId, debutMs = debutMs, finMs = debutMs + dureeMs,
            origine = "auto", verifie = verifie
        ),
        livreTitre = "Titre $livreId",
        emissionTitre = "Émission $episodeId",
        emissionDate = emissionDate,
        audioRelFilename = audio
    )

    private suspend fun passagesParLivre(vararg rows: PassageDeLivreRow, ids: List<String>) =
        PassagesRepository(
            mock<PassagesDao>().also { dao -> whenever(dao.getPassagesDeLivres(any())).thenReturn(rows.toList()) }
        ).passagesParLivre(ids)

    @Test
    fun `regroupe les Passages par livre et omet les livres sans Passage`() = runTest {
        val resultat = passagesParLivre(
            row("l1", "ep1", 60_000, "2026-01-01"),
            row("l2", "ep2", 60_000, "2026-01-01"),
            ids = listOf("l1", "l2", "l3")
        )

        assertEquals(setOf("l1", "l2"), resultat.keys)
        assertEquals(listOf("ep1"), resultat.getValue("l1").map { it.episodeId })
    }

    @Test
    fun `trie les Passages d'un livre du plus long au plus court`() = runTest {
        val resultat = passagesParLivre(
            row("l1", "court", 60_000, "2026-03-01"),
            row("l1", "long", 900_000, "2020-01-01"),
            row("l1", "moyen", 300_000, "2024-01-01"),
            ids = listOf("l1")
        )

        assertEquals(listOf("long", "moyen", "court"), resultat.getValue("l1").map { it.episodeId })
    }

    @Test
    fun `a duree egale le plus recent passe d'abord`() = runTest {
        val resultat = passagesParLivre(
            row("l1", "ancien", 120_000, "2019-05-01"),
            row("l1", "recent", 120_000, "2026-05-01"),
            row("l1", "milieu", 120_000, "2023-05-01"),
            ids = listOf("l1")
        )

        assertEquals(listOf("recent", "milieu", "ancien"), resultat.getValue("l1").map { it.episodeId })
    }

    @Test
    fun `a duree et date egales, deux Passages d'une meme emission restent chronologiques (#217)`() = runTest {
        val resultat = passagesParLivre(
            row("l1", "ep", 60_000, "2012-03-25", debutMs = 900_000),
            row("l1", "ep", 60_000, "2012-03-25", debutMs = 100_000),
            ids = listOf("l1")
        )

        assertEquals(listOf(100_000L, 900_000L), resultat.getValue("l1").map { it.debutMs })
    }

    @Test
    fun `omet un Passage sans audio mais garde les autres du livre`() = runTest {
        val resultat = passagesParLivre(
            row("l1", "sans-audio", 900_000, "2026-01-01", audio = null),
            row("l1", "avec-audio", 60_000, "2025-01-01"),
            row("l2", "vide", 60_000, "2025-01-01", audio = " "),
            ids = listOf("l1", "l2")
        )

        assertEquals(listOf("avec-audio"), resultat.getValue("l1").map { it.episodeId })
        assertFalse("l2 n'a aucun Passage écoutable", "l2" in resultat)
    }

    @Test
    fun `un Passage porte les titres, l'audio et son statut verifie`() = runTest {
        val passage = passagesParLivre(
            row("l1", "ep1", 60_000, "2026-01-01", verifie = 1),
            ids = listOf("l1")
        ).getValue("l1").single()

        assertEquals("Titre l1", passage.livreTitre)
        assertEquals("Émission ep1", passage.emissionTitre)
        assertEquals("2026/ep1.m4a", passage.audioRelFilename)
        assertEquals(1_000L, passage.debutMs)
        assertEquals(61_000L, passage.finMs)
        assertTrue(passage.verifie)
    }

    @Test
    fun `pas de livre, pas de requete`() = runTest {
        val dao = mock<PassagesDao>()

        val resultat = PassagesRepository(dao).passagesParLivre(emptyList())

        assertTrue(resultat.isEmpty())
        org.mockito.kotlin.verifyNoInteractions(dao)
    }

    @Test
    fun `une grande liste est decoupee sous la limite de variables de SQLite`() = runTest {
        val dao = mock<PassagesDao>()
        whenever(dao.getPassagesDeLivres(any())).thenReturn(emptyList())

        PassagesRepository(dao).passagesParLivre((1..1_200).map { "l$it" })

        val captor = org.mockito.kotlin.argumentCaptor<List<String>>()
        org.mockito.kotlin.verify(dao, org.mockito.kotlin.times(3)).getPassagesDeLivres(captor.capture())
        assertTrue(captor.allValues.all { it.size <= 500 })
        assertEquals(1_200, captor.allValues.sumOf { it.size })
    }
}
