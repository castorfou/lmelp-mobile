package com.lmelp.mobile.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.lmelp.mobile.data.ecoute.ErreurEcoute
import com.lmelp.mobile.data.ecoute.EvenementLecteur
import com.lmelp.mobile.data.ecoute.LecteurAudio
import com.lmelp.mobile.data.ecoute.RequetePassage
import com.lmelp.mobile.data.ecoute.erreurEcouteDepuisCodeHttp
import com.lmelp.mobile.data.ecoute.erreurEcouteDepuisException

/**
 * Lecture d'un Passage avec Media3 (issue #199, contrat #195) : audio intégral de l'épisode
 * servi par lmelp-streaming (Range, réponses 206), coupé par `ClippingConfiguration` aux bornes
 * exactes du Passage, sans marge. Clé en en-tête `X-Lmelp-Cle`, jamais dans l'URL. Aucun cache
 * (pas de `SimpleCache`) : pas d'écoute hors ligne.
 *
 * Toutes les méthodes s'appellent sur le thread principal (celui d'ExoPlayer).
 */
@OptIn(UnstableApi::class)
class Media3LecteurAudio(context: Context) : LecteurAudio {

    private val sourceHttp = DefaultHttpDataSource.Factory()

    private val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext)
        .setMediaSourceFactory(DefaultMediaSourceFactory(sourceHttp))
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build(),
            /* handleAudioFocus = */ true
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    private var ecouteur: (EvenementLecteur) -> Unit = {}

    init {
        player.addListener(object : Player.Listener {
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

            override fun onPlayerError(error: PlaybackException) {
                ecouteur(EvenementLecteur.Erreur(erreurDepuis(error)))
            }
        })
    }

    override val positionMs: Long get() = player.currentPosition

    override fun definirEcouteur(ecouteur: (EvenementLecteur) -> Unit) {
        this.ecouteur = ecouteur
    }

    override fun lire(requete: RequetePassage, positionMs: Long) {
        // Lu à chaque création de DataSource : la clé courante vaut pour ce Passage
        sourceHttp.setDefaultRequestProperties(requete.enTetes)
        val item = MediaItem.Builder()
            .setUri(requete.url)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(requete.debutMs)
                    .setEndPositionMs(requete.finMs)
                    .build()
            )
            .build()
        player.setMediaItem(item, positionMs)
        player.prepare()
        player.playWhenReady = true
    }

    override fun pause() = player.pause()

    override fun reprendre() = player.play()

    override fun arreter() {
        player.stop()
        player.clearMediaItems()
    }

    override fun liberer() = player.release()

    private fun erreurDepuis(error: PlaybackException): ErreurEcoute {
        val codeHttp = generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()?.responseCode
        return if (codeHttp != null) erreurEcouteDepuisCodeHttp(codeHttp) else erreurEcouteDepuisException(error)
    }
}
