package com.lmelp.mobile.data.ecoute

/** Ce que le lecteur audio signale au ViewModel (issue #199). Appelé sur le thread principal. */
sealed interface EvenementLecteur {
    data object EnLecture : EvenementLecteur
    data object EnPause : EvenementLecteur
    /** Mise en mémoire tampon (premier chargement ou réseau lent). */
    data object Chargement : EvenementLecteur
    /** Fin du Passage atteinte (borne `fin_ms` du clipping). */
    data object Termine : EvenementLecteur
    data class Erreur(val erreur: ErreurEcoute) : EvenementLecteur
}

/**
 * Lecteur audio d'un Passage, vu du ViewModel (issue #199). L'implémentation Media3
 * ([com.lmelp.mobile.player.Media3LecteurAudio]) traduit ces ordres pour un `Player` :
 * ExoPlayer aujourd'hui, `MediaController` d'un `MediaSessionService` demain (#201).
 */
interface LecteurAudio {
    /** Position de lecture dans le Passage (0 = `debut_ms`). */
    val positionMs: Long

    fun definirEcouteur(ecouteur: (EvenementLecteur) -> Unit)

    /** Charge le Passage et lance la lecture à [positionMs] (relative au début du Passage). */
    fun lire(requete: RequetePassage, positionMs: Long = 0)
    fun pause()
    fun reprendre()
    fun arreter()
    fun liberer()
}
