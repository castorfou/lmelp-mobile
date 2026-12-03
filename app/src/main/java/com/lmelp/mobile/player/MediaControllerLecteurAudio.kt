package com.lmelp.mobile.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.lmelp.mobile.data.ecoute.ErreurEcoute
import com.lmelp.mobile.data.ecoute.EvenementLecteur
import com.lmelp.mobile.data.ecoute.LecteurAudio
import com.lmelp.mobile.data.ecoute.RequetePassage

/**
 * [LecteurAudio] branché sur la session de [LecturePassageService] par un `MediaController`
 * (issue #201) : même contrat que la lecture directe de #199, mais l'ExoPlayer tourne dans le
 * service et continue écran éteint.
 *
 * La connexion à la session est asynchrone : une lecture demandée avant est jouée dès qu'elle
 * aboutit. Toutes les méthodes s'appellent sur le thread principal.
 */
class MediaControllerLecteurAudio(context: Context) : LecteurAudio {

    private val appContext = context.applicationContext
    private val connexion = MediaController.Builder(
        appContext,
        SessionToken(appContext, ComponentName(appContext, LecturePassageService::class.java))
    ).buildAsync()

    private var controller: MediaController? = null
    private var lectureEnAttente: ((MediaController) -> Unit)? = null
    private var libere = false
    private var ecouteur: (EvenementLecteur) -> Unit = {}

    init {
        connexion.addListener({ onConnecte() }, ContextCompat.getMainExecutor(appContext))
    }

    private fun onConnecte() {
        if (libere) return
        val c = runCatching { connexion.get() }.getOrNull()
        if (c == null) {
            if (lectureEnAttente != null) ecouteur(EvenementLecteur.Erreur(ErreurEcoute.Autre(LECTEUR_INDISPONIBLE)))
            lectureEnAttente = null
            return
        }
        controller = c
        c.addListener(EcouteurPlayer(c) { ecouteur(it) })
        lectureEnAttente?.invoke(c)
        lectureEnAttente = null
    }

    override val positionMs: Long get() = controller?.currentPosition ?: 0

    override fun definirEcouteur(ecouteur: (EvenementLecteur) -> Unit) {
        this.ecouteur = ecouteur
    }

    override fun lire(requete: RequetePassage, positionMs: Long) {
        val item = mediaItemPassage(requete)
        val lecture: (MediaController) -> Unit = { c ->
            c.setMediaItem(item, positionMs)
            c.prepare()
            c.play()
        }
        controller?.let(lecture) ?: run { lectureEnAttente = lecture }
    }

    override fun pause() {
        controller?.pause()
    }

    override fun reprendre() {
        controller?.play()
    }

    /** Position relative au clip : 0 = `debut_ms`, la durée du Passage mène à `STATE_ENDED`. */
    override fun allerA(positionMs: Long) {
        controller?.seekTo(positionMs)
    }

    override fun arreter() {
        lectureEnAttente = null
        controller?.run {
            stop()
            clearMediaItems()
        }
    }

    /**
     * Fin de l'activité : l'écoute s'arrête avec elle, sinon le lecteur d'une nouvelle activité
     * ignorerait un Passage encore en cours dans le service.
     */
    override fun liberer() {
        arreter()
        libere = true
        controller = null
        MediaController.releaseFuture(connexion)
    }

    private companion object {
        const val LECTEUR_INDISPONIBLE = "Lecteur indisponible"
    }
}

/**
 * Item Media3 d'un Passage. Les en-têtes (clé d'écoute) voyagent dans les extras de
 * `requestMetadata`, que [LecturePassageService] retire après les avoir appliqués.
 */
private fun mediaItemPassage(requete: RequetePassage): MediaItem {
    val uri = requete.url.toUri()
    return MediaItem.Builder()
        .setUri(uri)
        .setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(requete.debutMs)
                .setEndPositionMs(requete.finMs)
                .build()
        )
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(requete.titre)
                .setArtist(requete.sousTitre)
                .build()
        )
        .setRequestMetadata(
            MediaItem.RequestMetadata.Builder()
                .setMediaUri(uri)
                .setExtras(bundleOf(*requete.enTetes.toList().toTypedArray()))
                .build()
        )
        .build()
}
