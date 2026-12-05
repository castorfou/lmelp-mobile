package com.lmelp.mobile.data.repository

import com.lmelp.mobile.data.db.PassagesDao
import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.data.ecoute.passageEcoute
import com.lmelp.mobile.data.model.toUi

/** SQLite limite les variables d'une requête (999 sur les anciennes versions) : on découpe. */
private const val TAILLE_LOT = 500

/**
 * Passages écoutables d'une liste de livres (issue #214), pour le rond ▶ des listes
 * (Palmarès, OnKindle, Recommandations, Auteur).
 */
class PassagesRepository(private val passagesDao: PassagesDao) {

    /**
     * Les Passages écoutables de chaque livre de [livreIds], dans l'ordre où le rond les lit :
     * du plus long au plus court, à durée égale du plus récent au plus ancien, puis par début (deux
     * Passages d'un livre dans une même émission, issue #217). Un livre sans
     * Passage écoutable (aucun, ou audio absent de l'export) n'a pas d'entrée.
     */
    suspend fun passagesParLivre(livreIds: Collection<String>): Map<String, List<PassageEcoute>> =
        livreIds.distinct().chunked(TAILLE_LOT)
            .flatMap { passagesDao.getPassagesDeLivres(it) }
            .mapNotNull { row ->
                val passage = passageEcoute(
                    row.passage.toUi(row.audioRelFilename),
                    row.livreTitre,
                    row.emissionTitre ?: row.emissionDate ?: "Émission"
                ) ?: return@mapNotNull null
                passage to row.emissionDate.orEmpty()
            }
            .groupBy({ it.first.livreId }, { it })
            .mapValues { (_, passages) ->
                passages
                    .sortedWith(compareByDescending<Pair<PassageEcoute, String>> { it.first.dureeMs }.thenByDescending { it.second }.thenBy { it.first.debutMs })
                    .map { it.first }
            }
}
