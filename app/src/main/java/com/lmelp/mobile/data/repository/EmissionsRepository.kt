package com.lmelp.mobile.data.repository

import com.lmelp.mobile.data.db.AvisCritiquesDao
import com.lmelp.mobile.data.db.EmissionsDao
import com.lmelp.mobile.data.db.EpisodesDao
import com.lmelp.mobile.data.db.LivresDao
import com.lmelp.mobile.data.db.PassagesDao
import com.lmelp.mobile.data.model.AvisUi
import com.lmelp.mobile.data.model.EmissionDetailUi
import com.lmelp.mobile.data.model.EmissionUi
import com.lmelp.mobile.data.model.LivreUi
import com.lmelp.mobile.data.model.toUi

class EmissionsRepository(
    private val emissionsDao: EmissionsDao,
    private val episodesDao: EpisodesDao,
    private val livresDao: LivresDao,
    private val avisCritiquesDao: AvisCritiquesDao,
    private val passagesDao: PassagesDao? = null
) {

    suspend fun getAllEmissions(): List<EmissionUi> {
        val emissions = emissionsDao.getAllEmissions()
        val topLivres = emissionsDao.getTopLivreParEmission(emissions.size * 2)
            .associateBy { it.emissionId }
        return emissions.map { emission ->
            val episode = episodesDao.getEpisodeById(emission.episodeId)
            val topLivre = topLivres[emission.id]
            EmissionUi(
                id = emission.id,
                titre = episode?.titre ?: emission.id,
                date = emission.date,
                duree = emission.duree,
                nbAvis = emission.nbAvis,
                hasSummary = emission.hasSummary == 1,
                urlCover = topLivre?.urlCover,
                noteMoyenne = topLivre?.noteMoyenne
            )
        }
    }

    suspend fun getEmissionDetail(emissionId: String): EmissionDetailUi? {
        val emission = emissionsDao.getEmissionById(emissionId) ?: return null
        val episode = episodesDao.getEpisodeById(emission.episodeId)
        val notesMap = livresDao.getNotesParLivreForEmission(emissionId)
            .associate { it.livreId to Pair(it.avgNote, it.section) }
        val passagesParLivre = passagesDao?.getPassagesByEpisode(emission.episodeId).orEmpty()
            .map { it.toUi(episode?.audioRelFilename) }
            .sortedBy { it.debutMs }
            .groupBy { it.livreId }
        val livres = livresDao.getLivresAvecCalibreByEmission(emissionId).map {
            val (note, section) = notesMap[it.id] ?: Pair(null, null)
            LivreUi(
                id = it.id, titre = it.titre, auteurNom = it.auteurNom,
                editeur = it.editeur, noteMoyenne = note, section = section,
                urlCover = it.urlCover,
                calibreInLibrary = it.calibreInLibrary == 1,
                calibreLu = it.calibreLu == 1,
                calibreRating = it.calibreRating,
                passages = passagesParLivre[it.id].orEmpty()
            )
        }
        val avisCritiques = avisCritiquesDao.getByEmissionId(emissionId)
        return EmissionDetailUi(
            id = emission.id,
            titre = episode?.titre ?: emission.id,
            date = emission.date,
            description = episode?.description,
            duree = emission.duree,
            animateurNom = null,
            livres = livres,
            summary = avisCritiques?.summary
        )
    }
}
