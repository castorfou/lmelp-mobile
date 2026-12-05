package com.lmelp.mobile.data.model

data class EmissionUi(
    val id: String,
    val titre: String,
    val date: String,
    val duree: Int?,
    val nbAvis: Int,
    val hasSummary: Boolean,
    val urlCover: String? = null,
    val noteMoyenne: Double? = null
)

data class EmissionDetailUi(
    val id: String,
    val titre: String,
    val date: String,
    val description: String?,
    val duree: Int?,
    val animateurNom: String?,
    val livres: List<LivreUi>,
    val summary: String?
)

data class LivreUi(
    val id: String,
    val titre: String,
    val auteurNom: String?,
    val editeur: String?,
    val noteMoyenne: Double? = null,
    val section: String? = null,
    val urlCover: String? = null,
    val calibreInLibrary: Boolean = false,
    val calibreLu: Boolean = false,
    val calibreRating: Double? = null,
    /** Passages du livre dans l'émission, du plus tôt au plus tard (un ou deux, issue #217). */
    val passages: List<PassageUi> = emptyList()
)

/** Passage écoutable d'un livre dans une émission (issue #197). */
data class PassageUi(
    val episodeId: String,
    val livreId: String,
    val debutMs: Long,
    val finMs: Long,
    /** Chemin relatif de l'audio intégral de l'épisode sur lmelp-streaming (issue #199). */
    val audioRelFilename: String? = null,
    /** Passage vérifié dans le back-office : rond doré, pas de signalement (issue #211). */
    val verifie: Boolean = false
) {
    val dureeMs: Long get() = finMs - debutMs
}

data class AvisUi(
    val id: String,
    val critiqueId: String?,
    val critiqueNom: String?,
    val note: Double?,
    val commentaire: String?,
    val emissionId: String
)

data class AvisParEmissionUi(
    val emissionId: String,
    val emissionTitre: String?,
    val emissionDate: String?,
    val avis: List<AvisUi>,
    /** Passages du livre dans cette émission, du plus tôt au plus tard (issue #217). */
    val passages: List<PassageUi> = emptyList()
)

data class LivreDetailUi(
    val id: String,
    val titre: String,
    val auteurId: String?,
    val auteurNom: String?,
    val editeur: String?,
    val urlBabelio: String?,
    val urlCover: String?,
    val noteMoyenne: Double?,
    val avisParEmission: List<AvisParEmissionUi>,
    val calibreInLibrary: Boolean = false,
    val calibreLu: Boolean = false,
    val calibreRating: Double? = null,
    val dateLecture: String? = null,
    val dateDebutLecture: String? = null,
    val joursLecture: Int? = null
)

data class PalmaresUi(
    val rank: Int,
    val livreId: String,
    val titre: String,
    val auteurNom: String?,
    val noteMoyenne: Double,
    val nbAvis: Int,
    val nbCritiques: Int,
    val calibreInLibrary: Boolean = false,
    val calibreLu: Boolean = false,
    val calibreRating: Double? = null,
    val urlCover: String? = null,
    val dateLecture: String? = null
)

data class CritiqueUi(
    val id: String,
    val nom: String,
    val animateur: Boolean,
    val nbAvis: Int
)

data class AvisParCritiqueUi(
    val avisId: String,
    val livreId: String,
    val livreTitre: String?,
    val auteurNom: String?,
    val note: Double?,
    val emissionDate: String?,
    val urlCover: String? = null
)

data class CritiqueDetailUi(
    val id: String,
    val nom: String,
    val animateur: Boolean,
    val nbAvis: Int,
    val noteMoyenne: Double?,
    val distribution: Map<Int, Int>,
    val coupsDeCoeur: List<AvisParCritiqueUi>
)

data class RecommendationUi(
    val rank: Int,
    val livreId: String,
    val titre: String,
    val auteurNom: String?,
    val scoreHybride: Double,
    val masqueMean: Double?,
    val urlCover: String? = null,
    val calibreInLibrary: Boolean = false,
    val calibreLu: Boolean = false,
    val calibreRating: Double? = null
)

data class SearchResultUi(
    val type: String,
    val refId: String,
    val content: String,
    val urlCover: String? = null
)

data class LivreParAuteurUi(
    val livreId: String,
    val titre: String,
    val noteMoyenne: Double?,
    val derniereEmissionDate: String?,
    val calibreInLibrary: Boolean = false,
    val calibreLu: Boolean = false,
    val calibreRating: Double? = null,
    val urlCover: String? = null
)

data class AuteurDetailUi(
    val id: String,
    val nom: String,
    val livres: List<LivreParAuteurUi>,
    val livresHorsMasque: List<CalibreHorsMasqueUi> = emptyList()
)

data class DerniereEmissionUi(
    val titre: String,
    val date: String
)

data class SlideItem(
    val livreId: String,
    val titre: String,
    val sousTitre: String,
    val noteMoyenne: Double? = null,
    val date: String? = null,
    val urlBabelio: String?,
    val urlCouverture: String?
)

data class OnKindleUi(
    val livreId: String,
    val titre: String,
    val auteurNom: String?,
    val calibreLu: Boolean,
    val calibreRating: Double?,
    val noteMoyenne: Double?,
    val nbAvis: Int,
    val discusseAuMasque: Boolean = noteMoyenne != null,
    val urlCover: String? = null,
    val scoreHybride: Double? = null,
    val isPinned: Boolean = false,
    val enCoursLecture: Boolean = false,
    /** Vignette Calibre des livres sans couverture Babelio (issue #145). */
    val coverData: ByteArray? = null
)

data class CalibreHorsMasqueUi(
    val id: String,
    val titre: String,
    val auteurNom: String?,
    val calibreRating: Double?,
    val dateLecture: String?,
    /** Vignette JPEG de la couverture Calibre (issue #145). */
    val cover: ByteArray? = null
)

/**
 * Item unifié pour Mon Palmarès : peut être un livre du Masque (livreId != null, cliquable,
 * couverture [urlCover]) ou un livre hors Masque (livreId == null, non cliquable,
 * vignette Calibre [coverData]).
 */
data class MonPalmaresItemUi(
    val id: String,
    val titre: String,
    val auteurNom: String?,
    val calibreRating: Double?,
    val dateLecture: String?,
    val dateDebutLecture: String? = null,
    val livreId: String? = null,
    val urlCover: String? = null,
    val joursLecture: Int? = null,
    val noteMoyenne: Double? = null,
    val coverData: ByteArray? = null
)

data class DbInfoUi(
    val exportDate: String,
    val version: String,
    val nbEmissions: String,
    val nbLivres: String,
    val nbAvis: String
)

/** Résultat de la comparaison version locale (db_metadata.version) vs distante (metadata.json), issue #118. */
sealed class UpdateCheckResult {
    data object UpToDate : UpdateCheckResult()
    data class UpdateAvailable(val remote: com.lmelp.mobile.data.remote.RemoteMetadata) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

/** État du processus de mise à jour des données (téléchargement/vérification/remplacement), issue #118. */
sealed class DataUpdateState {
    data object Idle : DataUpdateState()
    data object Checking : DataUpdateState()
    data class UpdateAvailable(val remote: com.lmelp.mobile.data.remote.RemoteMetadata) : DataUpdateState()
    data object Downloading : DataUpdateState()
    data object Verifying : DataUpdateState()
    data object Replacing : DataUpdateState()
    data object Restarting : DataUpdateState()
    data object Success : DataUpdateState()
    data class Error(val message: String) : DataUpdateState()
}

/**
 * Release GitHub telle que listée par l'API (issue #162) : version de l'appli (`vX.Y.Z`, APK
 * `lmelp-mobile-vX.Y.Z.apk`), préversion (tag `app-preview`, issue #173) ou données
 * (`data-v{N}`, sans APK). Une préversion porte sa version `X.Y.Z+N` dans le [name] de la
 * release, pas dans son tag fixe. versionCode est null pour toute autre release.
 */
data class AppRelease(
    val tag: String,
    /** Nom (titre) de la release GitHub. */
    val name: String = "",
    val prerelease: Boolean,
    val draft: Boolean,
    val apkUrl: String?,
    /** Empreinte SHA-256 de l'APK (champ `digest` de GitHub), si fournie. */
    val apkSha256: String?,
    val htmlUrl: String
) {
    val isPreview: Boolean get() = tag == com.lmelp.mobile.data.update.APP_PREVIEW_TAG
    val versionName: String get() = if (isPreview) name else tag.removePrefix("v")
    val versionCode: Int?
        get() = if (isPreview) com.lmelp.mobile.data.update.appVersionCodeFromPreviewName(name)
        else com.lmelp.mobile.data.update.appVersionCodeFromTag(tag)
}

/** Résultat de la recherche d'une nouvelle version de l'appli (issue #162). */
sealed class AppUpdateCheckResult {
    data object UpToDate : AppUpdateCheckResult()
    data class UpdateAvailable(val release: AppRelease) : AppUpdateCheckResult()
    data class Error(val message: String) : AppUpdateCheckResult()
}

/** État du bloc « nouvelle version de l'appli » de l'écran À propos (issue #162). */
sealed class AppUpdateState {
    data object Idle : AppUpdateState()
    data class UpdateAvailable(val release: AppRelease) : AppUpdateState()
    data class Downloading(val release: AppRelease) : AppUpdateState()
    /** L'utilisateur doit autoriser LMELP à installer des applications (« sources inconnues »). */
    data class NeedsPermission(val release: AppRelease) : AppUpdateState()
    /** L'installateur Android a été lancé ; l'utilisateur peut l'avoir annulé. */
    data class Installing(val release: AppRelease) : AppUpdateState()
    data class Error(val release: AppRelease, val message: String) : AppUpdateState()
}

fun PassageEntity.toUi(audioRelFilename: String? = null) = PassageUi(
    episodeId = episodeId, livreId = livreId, debutMs = debutMs, finMs = finMs,
    audioRelFilename = audioRelFilename, verifie = verifie != 0
)
