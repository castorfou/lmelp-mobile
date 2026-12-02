package com.lmelp.mobile.data.ecoute

import org.json.JSONObject

/** Motif d'un signalement (contrat #195, section 4) : [code] envoyé, [libelle] affiché. */
enum class MotifSignalement(val code: String, val libelle: String) {
    DEBUT_TROP_TOT("debut_trop_tot", "Début trop tôt"),
    FIN_TROP_TOT("fin_trop_tot", "Fin trop tôt"),
    DEBORDE("deborde", "Déborde sur un autre livre"),
    MAUVAIS_LIVRE("mauvais_livre", "Mauvais livre"),
    AUTRE("autre", "Autre")
}

/** Longueur maximale du commentaire acceptée par le back-office. */
const val COMMENTAIRE_SIGNALEMENT_MAX = 500

/**
 * Signalement d'un Passage mal découpé (issue #202), anonyme. [debutMs]/[finMs] sont les
 * bornes écoutées (celles de l'export) : le back-office voit si le Passage a été corrigé depuis.
 * Indépendant de l'UI, pour pouvoir être mis en file d'envoi (#203).
 */
data class Signalement(
    val episodeId: String,
    val livreId: String,
    val debutMs: Long,
    val finMs: Long,
    val motif: MotifSignalement,
    /** Position dans l'audio intégral de l'épisode au moment du signalement. */
    val instantMs: Long,
    val commentaire: String?
)

/**
 * Signalement du [passage] écouté, à la position [positionMs] dans le Passage (0 = `debut_ms`) :
 * `instant_ms` = `debut_ms` + position, ramené dans les bornes. Commentaire vide → absent,
 * trop long → coupé à [COMMENTAIRE_SIGNALEMENT_MAX] caractères.
 */
fun signalement(
    passage: PassageEcoute,
    positionMs: Long,
    motif: MotifSignalement,
    commentaire: String
): Signalement = Signalement(
    episodeId = passage.episodeId,
    livreId = passage.livreId,
    debutMs = passage.debutMs,
    finMs = passage.finMs,
    motif = motif,
    instantMs = (passage.debutMs + positionMs).coerceIn(passage.debutMs, maxOf(passage.debutMs, passage.finMs)),
    commentaire = commentaire.trim().take(COMMENTAIRE_SIGNALEMENT_MAX).ifEmpty { null }
)

/** Corps JSON du `POST <base>/signalements` : millisecondes en entiers. */
fun corpsSignalement(s: Signalement): String = JSONObject().apply {
    put("episode_id", s.episodeId)
    put("livre_id", s.livreId)
    put("debut_ms", s.debutMs)
    put("fin_ms", s.finMs)
    put("motif", s.motif.code)
    put("instant_ms", s.instantMs)
    s.commentaire?.let { put("commentaire", it) }
}.toString()
