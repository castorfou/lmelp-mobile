package com.lmelp.mobile.data.ecoute

import com.lmelp.mobile.data.model.PassageUi
import java.net.URLEncoder

/**
 * Passage à écouter (issue #199) : bornes dans l'audio intégral de l'épisode, chemin relatif
 * de cet audio sur lmelp-streaming, et de quoi l'afficher dans le lecteur.
 * `(episodeId, livreId, debutMs)` identifie le Passage (clé naturelle, contrat #195 ; un livre peut
 * avoir plusieurs Passages dans une émission, issue #217).
 */
data class PassageEcoute(
    val episodeId: String,
    val livreId: String,
    val debutMs: Long,
    val finMs: Long,
    val audioRelFilename: String,
    val livreTitre: String,
    val emissionTitre: String,
    /** Passage vérifié (issue #211) : le lecteur ne propose pas de le signaler. */
    val verifie: Boolean = false
) {
    val dureeMs: Long get() = finMs - debutMs

    /**
     * Position dans l'audio intégral de l'épisode pour [positionMs] dans le Passage, ramenée dans
     * ses bornes (`instant_ms` d'un signalement, #202).
     */
    fun instantMs(positionMs: Long): Long = debutMs + bornerPosition(positionMs, dureeMs)
}

/** [positionMs] ramenée entre 0 et [dureeMs] (0 si la durée est négative). */
fun bornerPosition(positionMs: Long, dureeMs: Long): Long = positionMs.coerceIn(0, dureeMs.coerceAtLeast(0))

/** Recul / avance des boutons du lecteur et de la notification (issue #208). */
const val SAUT_LECTURE_MS = 10_000L

/** Résultat d'un saut de [SAUT_LECTURE_MS] dans le Passage (issue #208). */
sealed interface SautPassage {
    /** Nouvelle position dans le Passage (0 = `debut_ms`). */
    data class Position(val positionMs: Long) : SautPassage
    /** Saut au-delà de la fin : le Passage est terminé, comme à sa fin normale. */
    data object Fin : SautPassage
}

/**
 * Saut de [deltaMs] (négatif pour reculer) depuis [positionMs], borné au Passage : avant le
 * début, retour à 0:00 ; à la fin ou au-delà, le Passage se termine.
 */
fun sautDansPassage(positionMs: Long, deltaMs: Long, dureeMs: Long): SautPassage {
    val cible = positionMs + deltaMs
    return if (cible >= dureeMs) SautPassage.Fin else SautPassage.Position(cible.coerceAtLeast(0))
}

/**
 * Passage d'une fiche livre ou émission, prêt à écouter. Null si le chemin de l'audio
 * de l'épisode manque dans l'export : rien à demander à lmelp-streaming.
 */
fun passageEcoute(passage: PassageUi, livreTitre: String, emissionTitre: String): PassageEcoute? {
    val audio = passage.audioRelFilename?.takeIf { it.isNotBlank() } ?: return null
    return PassageEcoute(
        episodeId = passage.episodeId, livreId = passage.livreId,
        debutMs = passage.debutMs, finMs = passage.finMs,
        audioRelFilename = audio, livreTitre = livreTitre, emissionTitre = emissionTitre,
        verifie = passage.verifie
    )
}

/** Ce que le lecteur demande à lmelp-streaming : l'audio intégral, lu de [debutMs] à [finMs]. */
data class RequetePassage(
    val url: String,
    val enTetes: Map<String, String>,
    val debutMs: Long,
    val finMs: Long,
    /** Titre du livre et de l'émission, affichés par la notification média (#201). */
    val titre: String = "",
    val sousTitre: String = ""
)

/** En-tête de la clé d'écoute, préféré au paramètre `?cle=` (contrat #195). */
const val EN_TETE_CLE_ECOUTE = "X-Lmelp-Cle"

/**
 * `<base>/audios/<audio_rel_filename>`, chaque segment du chemin encodé (espaces, `&`, `#`,
 * accents), avec la clé en en-tête et les bornes du Passage, sans marge.
 */
fun requetePassage(passage: PassageEcoute, cle: CleEcoute): RequetePassage {
    val chemin = passage.audioRelFilename.trimStart('/').split('/')
        .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
    return RequetePassage(
        url = cle.url("audios/$chemin"),
        enTetes = mapOf(EN_TETE_CLE_ECOUTE to cle.cle),
        debutMs = passage.debutMs,
        finMs = passage.finMs,
        titre = passage.livreTitre,
        sousTitre = passage.emissionTitre
    )
}
