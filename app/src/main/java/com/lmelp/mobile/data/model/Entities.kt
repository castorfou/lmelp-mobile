package com.lmelp.mobile.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "episodes")
data class EpisodeEntity(
    @PrimaryKey val id: String,
    val titre: String,
    val date: String?,
    val description: String?,
    val url: String?,
    val duree: Int?,
    @ColumnInfo(defaultValue = "0") val masked: Int = 0,
    /** Chemin relatif de l'audio intégral sur lmelp-streaming, jamais une URL (issue #197). */
    @ColumnInfo(name = "audio_rel_filename") val audioRelFilename: String? = null
)

@Entity(
    tableName = "emissions",
    foreignKeys = [ForeignKey(
        entity = EpisodeEntity::class,
        parentColumns = ["id"],
        childColumns = ["episode_id"]
    )]
)
data class EmissionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "episode_id") val episodeId: String,
    val date: String,
    val duree: Int?,
    @ColumnInfo(name = "animateur_id") val animateurId: String?,
    @ColumnInfo(name = "nb_avis", defaultValue = "0") val nbAvis: Int = 0,
    @ColumnInfo(name = "has_summary", defaultValue = "0") val hasSummary: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: String?,
    @ColumnInfo(name = "updated_at") val updatedAt: String?
)

@Entity(tableName = "auteurs")
data class AuteurEntity(
    @PrimaryKey val id: String,
    val nom: String,
    @ColumnInfo(name = "url_babelio") val urlBabelio: String?
)

@Entity(
    tableName = "livres",
    foreignKeys = [ForeignKey(
        entity = AuteurEntity::class,
        parentColumns = ["id"],
        childColumns = ["auteur_id"]
    )]
)
data class LivreEntity(
    @PrimaryKey val id: String,
    val titre: String,
    @ColumnInfo(name = "auteur_id") val auteurId: String?,
    @ColumnInfo(name = "auteur_nom") val auteurNom: String?,
    val editeur: String?,
    @ColumnInfo(name = "url_babelio") val urlBabelio: String?,
    @ColumnInfo(name = "url_cover") val urlCover: String?,
    @ColumnInfo(name = "created_at") val createdAt: String?,
    @ColumnInfo(name = "updated_at") val updatedAt: String?
)

@Entity(tableName = "critiques")
data class CritiqueEntity(
    @PrimaryKey val id: String,
    val nom: String,
    @ColumnInfo(defaultValue = "0") val animateur: Int = 0,
    @ColumnInfo(name = "nb_avis", defaultValue = "0") val nbAvis: Int = 0
)

@Entity(
    tableName = "avis",
    foreignKeys = [
        ForeignKey(entity = EmissionEntity::class, parentColumns = ["id"], childColumns = ["emission_id"]),
        ForeignKey(entity = LivreEntity::class, parentColumns = ["id"], childColumns = ["livre_id"]),
        ForeignKey(entity = CritiqueEntity::class, parentColumns = ["id"], childColumns = ["critique_id"])
    ]
)
data class AvisEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "emission_id") val emissionId: String,
    @ColumnInfo(name = "livre_id") val livreId: String,
    @ColumnInfo(name = "critique_id") val critiqueId: String,
    val note: Double?,
    val commentaire: String?,
    @ColumnInfo(name = "livre_titre") val livreTitre: String?,
    @ColumnInfo(name = "auteur_nom") val auteurNom: String?,
    @ColumnInfo(name = "critique_nom") val critiqueNom: String?,
    @ColumnInfo(name = "match_phase") val matchPhase: Int?,
    val section: String?,
    @ColumnInfo(name = "created_at") val createdAt: String?
)

@Entity(tableName = "palmares")
data class PalmaresEntity(
    val rank: Int,
    @PrimaryKey @ColumnInfo(name = "livre_id") val livreId: String,
    val titre: String,
    @ColumnInfo(name = "auteur_nom") val auteurNom: String?,
    @ColumnInfo(name = "note_moyenne") val noteMoyenne: Double,
    @ColumnInfo(name = "nb_avis") val nbAvis: Int,
    @ColumnInfo(name = "nb_critiques") val nbCritiques: Int,
    @ColumnInfo(name = "calibre_in_library", defaultValue = "0") val calibreInLibrary: Int = 0,
    @ColumnInfo(name = "calibre_lu", defaultValue = "0") val calibreLu: Int = 0,
    @ColumnInfo(name = "calibre_rating") val calibreRating: Double? = null,
    @ColumnInfo(name = "date_lecture") val dateLecture: String? = null,
    @ColumnInfo(name = "date_debut_lecture") val dateDebutLecture: String? = null
)

@Entity(tableName = "recommendations")
data class RecommendationEntity(
    val rank: Int,
    @PrimaryKey @ColumnInfo(name = "livre_id") val livreId: String,
    val titre: String,
    @ColumnInfo(name = "auteur_nom") val auteurNom: String?,
    @ColumnInfo(name = "score_hybride") val scoreHybride: Double,
    @ColumnInfo(name = "svd_predict") val svdPredict: Double?,
    @ColumnInfo(name = "masque_mean") val masqueMean: Double?,
    @ColumnInfo(name = "masque_count") val masqueCount: Int?
)

/** Résultat du LEFT JOIN recommendations ⟕ palmares — pour le filtrage "non lus". */
data class RecommendationAvecCalibreEntity(
    val rank: Int,
    @ColumnInfo(name = "livre_id") val livreId: String,
    val titre: String,
    @ColumnInfo(name = "auteur_nom") val auteurNom: String?,
    @ColumnInfo(name = "score_hybride") val scoreHybride: Double,
    @ColumnInfo(name = "svd_predict") val svdPredict: Double?,
    @ColumnInfo(name = "masque_mean") val masqueMean: Double?,
    @ColumnInfo(name = "masque_count") val masqueCount: Int?,
    @ColumnInfo(name = "calibre_in_library") val calibreInLibrary: Int = 0,
    @ColumnInfo(name = "calibre_lu") val calibreLu: Int = 0
)

@Entity(tableName = "avis_critiques")
data class AvisCritiquesEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "emission_id") val emissionId: String?,
    @ColumnInfo(name = "episode_title") val episodeTitle: String?,
    @ColumnInfo(name = "episode_date") val episodeDate: String?,
    val summary: String?,
    val animateur: String?,
    @ColumnInfo(name = "critiques_json") val critiquesJson: String?
)

@Entity(
    tableName = "emission_livres",
    primaryKeys = ["emission_id", "livre_id"],
    foreignKeys = [
        ForeignKey(entity = EmissionEntity::class, parentColumns = ["id"], childColumns = ["emission_id"]),
        ForeignKey(entity = LivreEntity::class, parentColumns = ["id"], childColumns = ["livre_id"])
    ],
    indices = [Index("livre_id")]
)
data class EmissionLivreEntity(
    @ColumnInfo(name = "emission_id") val emissionId: String,
    @ColumnInfo(name = "livre_id") val livreId: String
)

/**
 * Passage : portion de l'audio d'un épisode où les critiques parlent d'un livre
 * (issue #197, contrat #195). Un livre peut en avoir plusieurs dans un épisode (issue #217) ; bornes en ms
 * dans l'audio intégral de l'épisode.
 */
@Entity(
    tableName = "passages",
    primaryKeys = ["episode_id", "livre_id", "debut_ms"],
    foreignKeys = [
        ForeignKey(entity = EpisodeEntity::class, parentColumns = ["id"], childColumns = ["episode_id"]),
        ForeignKey(entity = LivreEntity::class, parentColumns = ["id"], childColumns = ["livre_id"])
    ],
    indices = [Index("livre_id")]
)
data class PassageEntity(
    @ColumnInfo(name = "episode_id") val episodeId: String,
    @ColumnInfo(name = "livre_id") val livreId: String,
    @ColumnInfo(name = "debut_ms") val debutMs: Long,
    @ColumnInfo(name = "fin_ms") val finMs: Long,
    val origine: String?,
    /** 1 si le Passage est figé ou son émission validée, calculé à l'export (issue #211). */
    @ColumnInfo(name = "verifie", defaultValue = "0") val verifie: Int = 0
)

@Entity(tableName = "onkindle")
data class OnKindleEntity(
    @PrimaryKey @ColumnInfo(name = "livre_id") val livreId: String,
    val titre: String,
    @ColumnInfo(name = "auteur_nom") val auteurNom: String?,
    @ColumnInfo(name = "url_babelio") val urlBabelio: String?,
    @ColumnInfo(name = "url_cover") val urlCover: String? = null,
    @ColumnInfo(name = "calibre_lu", defaultValue = "0") val calibreLu: Int = 0,
    @ColumnInfo(name = "calibre_rating") val calibreRating: Double? = null,
    @ColumnInfo(name = "note_moyenne") val noteMoyenne: Double? = null,
    @ColumnInfo(name = "nb_avis", defaultValue = "0") val nbAvis: Int = 0,
    @ColumnInfo(name = "en_cours_lecture", defaultValue = "0") val enCoursLecture: Int = 0,
    /** Vignette JPEG de la couverture Calibre, seulement à défaut d'url_cover (issue #145). */
    @ColumnInfo(name = "cover", typeAffinity = ColumnInfo.BLOB) val cover: ByteArray? = null
)

@Entity(tableName = "calibre_hors_masque")
data class CalibreHorsMasqueEntity(
    @PrimaryKey val id: String,
    val titre: String,
    @ColumnInfo(name = "auteur_nom") val auteurNom: String?,
    @ColumnInfo(name = "calibre_rating") val calibreRating: Double?,
    @ColumnInfo(name = "date_lecture") val dateLecture: String?,
    @ColumnInfo(name = "date_debut_lecture") val dateDebutLecture: String? = null,
    /** Vignette JPEG de la couverture Calibre (issue #145), null si Calibre n'en a pas. */
    @ColumnInfo(name = "cover", typeAffinity = ColumnInfo.BLOB) val cover: ByteArray? = null
)

@Entity(tableName = "db_metadata")
data class DbMetadataEntity(
    @PrimaryKey val key: String,
    val value: String
)
