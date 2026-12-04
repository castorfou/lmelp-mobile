package com.lmelp.mobile.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import com.lmelp.mobile.data.model.PassageEntity

/** Passage d'un livre, avec l'émission de son épisode (issue #197). */
data class PassageAvecEmissionRow(
    @Embedded val passage: PassageEntity,
    @ColumnInfo(name = "emission_id") val emissionId: String,
    @ColumnInfo(name = "audio_rel_filename") val audioRelFilename: String? = null
)

/** Passage d'un livre avec de quoi le jouer : titres du livre et de l'émission, date, audio (issue #214). */
data class PassageDeLivreRow(
    @Embedded val passage: PassageEntity,
    @ColumnInfo(name = "livre_titre") val livreTitre: String,
    @ColumnInfo(name = "emission_titre") val emissionTitre: String?,
    @ColumnInfo(name = "emission_date") val emissionDate: String?,
    @ColumnInfo(name = "audio_rel_filename") val audioRelFilename: String? = null
)

@Dao
interface PassagesDao {

    @Query("SELECT * FROM passages WHERE episode_id = :episodeId ORDER BY debut_ms")
    suspend fun getPassagesByEpisode(episodeId: String): List<PassageEntity>

    @Query("""
        SELECT p.*, e.id AS emission_id, ep.audio_rel_filename AS audio_rel_filename FROM passages p
        JOIN emissions e ON e.episode_id = p.episode_id
        JOIN episodes ep ON ep.id = p.episode_id
        WHERE p.livre_id = :livreId
    """)
    suspend fun getPassagesAvecEmissionByLivre(livreId: String): List<PassageAvecEmissionRow>

    /** Tous les Passages des livres [livreIds] : une requête pour toute une liste (issue #214). */
    @Query("""
        SELECT p.*, l.titre AS livre_titre, ep.titre AS emission_titre, e.date AS emission_date,
               ep.audio_rel_filename AS audio_rel_filename
        FROM passages p
        JOIN livres l ON l.id = p.livre_id
        JOIN emissions e ON e.episode_id = p.episode_id
        JOIN episodes ep ON ep.id = p.episode_id
        WHERE p.livre_id IN (:livreIds)
    """)
    suspend fun getPassagesDeLivres(livreIds: List<String>): List<PassageDeLivreRow>
}
