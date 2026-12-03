package com.lmelp.mobile.player

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import com.lmelp.mobile.data.ecoute.ErreurEcoute
import com.lmelp.mobile.data.ecoute.EvenementLecteur
import com.lmelp.mobile.data.ecoute.erreurEcouteDepuisCodeHttp
import com.lmelp.mobile.data.ecoute.erreurEcouteDepuisException

/**
 * Traduit les évènements d'un `Player` en [EvenementLecteur] (issues #199, #201). Le `Player`
 * est le `MediaController` du service de lecture : une pause peut venir de l'appli, de la
 * notification, du casque Bluetooth ou du débranchement des écouteurs.
 */
class EcouteurPlayer(
    private val player: Player,
    private val ecouteur: (EvenementLecteur) -> Unit
) : Player.Listener {

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) ecouteur(EvenementLecteur.EnLecture)
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        val etat = player.playbackState
        if (!playWhenReady && etat != Player.STATE_ENDED && etat != Player.STATE_IDLE) {
            ecouteur(EvenementLecteur.EnPause)
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        when (playbackState) {
            Player.STATE_BUFFERING -> if (player.playWhenReady) ecouteur(EvenementLecteur.Chargement)
            Player.STATE_ENDED -> ecouteur(EvenementLecteur.Termine)
            else -> Unit
        }
    }

    /**
     * Plus aucun item : le Passage a été retiré, par l'appli (déjà cachée, l'évènement est alors
     * ignoré) ou par le bouton « Fermer » de la notification (#201), qui doit cacher le lecteur.
     */
    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (mediaItem == null) ecouteur(EvenementLecteur.Ferme)
    }

    override fun onPlayerError(error: PlaybackException) {
        ecouteur(EvenementLecteur.Erreur(erreurEcouteDepuisPlayback(error)))
    }
}

/**
 * Message d'une erreur de lecture : code HTTP de lmelp-streaming s'il figure dans la chaîne des
 * causes, sinon code d'erreur Media3 (seul conservé si l'erreur a traversé la session sous
 * forme de `Bundle`), sinon nature de la cause.
 */
@OptIn(UnstableApi::class)
fun erreurEcouteDepuisPlayback(error: PlaybackException): ErreurEcoute {
    val codeHttp = generateSequence<Throwable>(error) { it.cause }.take(10)
        .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
        .firstOrNull()?.responseCode
    return when {
        codeHttp != null -> erreurEcouteDepuisCodeHttp(codeHttp)
        error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            ErreurEcoute.PasDeReseau
        else -> erreurEcouteDepuisException(error)
    }
}
