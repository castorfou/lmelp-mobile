package com.lmelp.mobile

import com.lmelp.mobile.data.db.AvisAvecEmissionRow
import com.lmelp.mobile.data.db.AvisCritiquesDao
import com.lmelp.mobile.data.db.EmissionsDao
import com.lmelp.mobile.data.db.EpisodesDao
import com.lmelp.mobile.data.db.LivreAvecCalibreRow
import com.lmelp.mobile.data.db.LivresDao
import com.lmelp.mobile.data.db.PassageAvecEmissionRow
import com.lmelp.mobile.data.db.PassagesDao
import com.lmelp.mobile.data.model.AvisEntity
import com.lmelp.mobile.data.model.EmissionEntity
import com.lmelp.mobile.data.model.EpisodeEntity
import com.lmelp.mobile.data.model.PassageEntity
import com.lmelp.mobile.data.model.PassageUi
import com.lmelp.mobile.data.repository.EmissionsRepository
import com.lmelp.mobile.data.repository.LivresRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/**
 * Issue #197 : les fiches livre et émission savent quel livre a un Passage
 * (portion de l'audio de l'émission consacrée au livre).
 */
class PassagesRepositoryTest {

    private fun livreRow(id: String) = LivreAvecCalibreRow(
        id = id, titre = "Titre $id", auteurId = null, auteurNom = null, editeur = null,
        urlBabelio = null, urlCover = null, createdAt = null, updatedAt = null
    )

    private fun avisRow(emissionId: String, date: String) = AvisAvecEmissionRow(
        AvisEntity(
            id = "a-$emissionId", emissionId = emissionId, livreId = "l1", critiqueId = "c1",
            note = 8.0, commentaire = null, livreTitre = null, auteurNom = null,
            critiqueNom = "Critique", matchPhase = null, section = null, createdAt = null
        ),
        "Émission $emissionId",
        date
    )

    @Test
    fun `fiche emission rattache chaque Passage a son livre`() = runTest {
        val emissionsDao = mock<EmissionsDao>()
        val episodesDao = mock<EpisodesDao>()
        val livresDao = mock<LivresDao>()
        val passagesDao = mock<PassagesDao>()
        whenever(emissionsDao.getEmissionById("e1")).thenReturn(
            EmissionEntity(
                id = "e1", episodeId = "ep1", date = "2026-11-01", duree = 3600,
                animateurId = null, createdAt = null, updatedAt = null
            )
        )
        whenever(episodesDao.getEpisodeById("ep1")).thenReturn(
            EpisodeEntity(
                id = "ep1", titre = "Ép", date = null, description = null, url = null, duree = null,
                audioRelFilename = "2026/ep1.m4a"
            )
        )
        whenever(livresDao.getNotesParLivreForEmission(any())).thenReturn(emptyList())
        whenever(livresDao.getLivresAvecCalibreByEmission("e1")).thenReturn(listOf(livreRow("l1"), livreRow("l2")))
        whenever(passagesDao.getPassagesByEpisode("ep1")).thenReturn(
            listOf(PassageEntity(episodeId = "ep1", livreId = "l2", debutMs = 267_480, finMs = 934_740, origine = "auto"))
        )

        val detail = EmissionsRepository(
            emissionsDao, episodesDao, livresDao, mock<AvisCritiquesDao>(), passagesDao
        ).getEmissionDetail("e1")!!

        val parLivre = detail.livres.associate { it.id to it.passages }
        assertEquals(emptyList<PassageUi>(), parLivre["l1"])
        assertEquals(
            listOf(
                PassageUi(
                    episodeId = "ep1", livreId = "l2", debutMs = 267_480, finMs = 934_740,
                    audioRelFilename = "2026/ep1.m4a"
                )
            ),
            parLivre["l2"]
        )
    }

    @Test
    fun `fiche livre rattache le Passage a la bonne emission`() = runTest {
        val livresDao = mock<LivresDao>()
        val passagesDao = mock<PassagesDao>()
        whenever(livresDao.getLivreAvecCalibreById("l1")).thenReturn(livreRow("l1"))
        whenever(livresDao.getAvisAvecEmissionByLivre("l1")).thenReturn(
            listOf(avisRow("e1", "2026-11-01"), avisRow("e2", "2020-01-01"))
        )
        whenever(passagesDao.getPassagesAvecEmissionByLivre("l1")).thenReturn(
            listOf(
                PassageAvecEmissionRow(
                    PassageEntity(episodeId = "ep1", livreId = "l1", debutMs = 1_000, finMs = 61_000, origine = "corrige"),
                    emissionId = "e1",
                    audioRelFilename = "2026/ep1.m4a"
                )
            )
        )

        val detail = LivresRepository(livresDao, passagesDao = passagesDao).getLivreDetail("l1")!!

        val parEmission = detail.avisParEmission.associate { it.emissionId to it.passages }
        assertEquals(
            listOf(
                PassageUi(
                    episodeId = "ep1", livreId = "l1", debutMs = 1_000, finMs = 61_000,
                    audioRelFilename = "2026/ep1.m4a"
                )
            ),
            parEmission["e1"]
        )
        assertEquals(emptyList<PassageUi>(), parEmission["e2"])
    }

    @Test
    fun `fiche emission garde les deux Passages d'un meme livre, dans l'ordre chronologique (#217)`() = runTest {
        val emissionsDao = mock<EmissionsDao>()
        val episodesDao = mock<EpisodesDao>()
        val livresDao = mock<LivresDao>()
        val passagesDao = mock<PassagesDao>()
        whenever(emissionsDao.getEmissionById("e1")).thenReturn(
            EmissionEntity(
                id = "e1", episodeId = "ep1", date = "2012-03-25", duree = 3600,
                animateurId = null, createdAt = null, updatedAt = null
            )
        )
        whenever(episodesDao.getEpisodeById("ep1")).thenReturn(
            EpisodeEntity(
                id = "ep1", titre = "Ép", date = null, description = null, url = null, duree = null,
                audioRelFilename = "2012/ep1.m4a"
            )
        )
        whenever(livresDao.getNotesParLivreForEmission(any())).thenReturn(emptyList())
        whenever(livresDao.getLivresAvecCalibreByEmission("e1")).thenReturn(listOf(livreRow("l1"), livreRow("l2")))
        whenever(passagesDao.getPassagesByEpisode("ep1")).thenReturn(
            listOf(
                PassageEntity(episodeId = "ep1", livreId = "l1", debutMs = 900_000, finMs = 990_000, origine = "auto"),
                PassageEntity(episodeId = "ep1", livreId = "l2", debutMs = 500_000, finMs = 600_000, origine = "auto"),
                PassageEntity(episodeId = "ep1", livreId = "l1", debutMs = 100_000, finMs = 160_000, origine = "auto")
            )
        )

        val detail = EmissionsRepository(
            emissionsDao, episodesDao, livresDao, mock<AvisCritiquesDao>(), passagesDao
        ).getEmissionDetail("e1")!!

        val parLivre = detail.livres.associate { it.id to it.passages }
        assertEquals(listOf(100_000L, 900_000L), parLivre["l1"]!!.map { it.debutMs })
        assertEquals(listOf(500_000L), parLivre["l2"]!!.map { it.debutMs })
    }

    @Test
    fun `fiche livre garde les deux Passages d'une meme emission, dans l'ordre chronologique (#217)`() = runTest {
        val livresDao = mock<LivresDao>()
        val passagesDao = mock<PassagesDao>()
        whenever(livresDao.getLivreAvecCalibreById("l1")).thenReturn(livreRow("l1"))
        whenever(livresDao.getAvisAvecEmissionByLivre("l1")).thenReturn(
            listOf(avisRow("e1", "2012-03-25"), avisRow("e2", "2020-01-01"))
        )
        fun ligne(episode: String, emission: String, debut: Long) = PassageAvecEmissionRow(
            PassageEntity(episodeId = episode, livreId = "l1", debutMs = debut, finMs = debut + 60_000, origine = "auto"),
            emissionId = emission,
            audioRelFilename = "$episode.m4a"
        )
        whenever(passagesDao.getPassagesAvecEmissionByLivre("l1")).thenReturn(
            listOf(ligne("ep1", "e1", 900_000), ligne("ep2", "e2", 5_000), ligne("ep1", "e1", 100_000))
        )

        val detail = LivresRepository(livresDao, passagesDao = passagesDao).getLivreDetail("l1")!!

        val parEmission = detail.avisParEmission.associate { it.emissionId to it.passages.map { p -> p.debutMs } }
        assertEquals(listOf(100_000L, 900_000L), parEmission["e1"])
        assertEquals(listOf(5_000L), parEmission["e2"])
    }
}
