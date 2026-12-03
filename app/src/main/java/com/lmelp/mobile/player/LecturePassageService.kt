package com.lmelp.mobile.player

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.lmelp.mobile.MainActivity
import com.lmelp.mobile.data.ecoute.SAUT_LECTURE_MS

/**
 * Service de lecture des Passages (issue #201) : l'ExoPlayer vit ici, pas dans l'activité, pour
 * que l'écoute continue écran éteint ou appli en arrière-plan. Media3 en tire la notification
 * média (recul de 10 s, lecture/pause, avance de 10 s, plus un bouton « Fermer ») et les commandes
 * Bluetooth/casque (dont retour / avance rapide, #208). L'appli le
 * pilote par un `MediaController` ([MediaControllerLecteurAudio]).
 *
 * Lecture (#199) : audio intégral servi par lmelp-streaming, coupé par `ClippingConfiguration`
 * aux bornes du Passage. Clé en en-tête `X-Lmelp-Cle`, jamais dans l'URL. Aucun cache.
 */
@OptIn(UnstableApi::class)
class LecturePassageService : MediaSessionService() {

    private val sourceHttp = DefaultHttpDataSource.Factory()

    /**
     * « Fermer » de la notification : arrête la lecture et retire le Passage. L'appli le voit
     * (plus d'item, `EvenementLecteur.Ferme`) et cache son lecteur.
     */
    private val boutonFermer = CommandButton.Builder(CommandButton.ICON_STOP)
        .setDisplayName("Fermer")
        .setSessionCommand(COMMANDE_FERMER)
        .setSlots(CommandButton.SLOT_OVERFLOW)
        .build()

    /**
     * Recul / avance de 10 s (issue #208) : `seekBack` / `seekForward` de l'ExoPlayer, bornés
     * au clip du Passage (avant le début : 0:00 ; au-delà de la fin : Passage terminé).
     */
    private val boutonReculer = CommandButton.Builder(CommandButton.ICON_SKIP_BACK_10)
        .setDisplayName("Reculer de 10 secondes")
        .setPlayerCommand(Player.COMMAND_SEEK_BACK)
        .setSlots(CommandButton.SLOT_BACK)
        .build()
    private val boutonAvancer = CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_10)
        .setDisplayName("Avancer de 10 secondes")
        .setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
        .setSlots(CommandButton.SLOT_FORWARD)
        .build()
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(sourceHttp))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(SAUT_LECTURE_MS)
            .setSeekForwardIncrementMs(SAUT_LECTURE_MS)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        val ouvrirAppli = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(ouvrirAppli)
            .setCallback(RetirerEnTetes())
            .setMediaButtonPreferences(listOf(boutonReculer, boutonAvancer, boutonFermer))
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    /**
     * Seule l'appli choisit le Passage : un autre contrôleur (notification, Bluetooth) ne fait
     * que lecture/pause. Les en-têtes HTTP (clé d'écoute) arrivent dans les extras de `requestMetadata` de l'item.
     * Ils passent dans la source HTTP puis sont retirés de l'item : les autres contrôleurs de la
     * session (notification, Bluetooth) voient l'item mais jamais la clé.
     */
    private inner class RetirerEnTetes : MediaSession.Callback {

        /** La commande « Fermer » n'est offerte qu'à la notification et à l'appli. */
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            if (!session.isMediaNotificationController(controller) && controller.packageName != packageName) {
                return super.onConnect(session, controller)
            }
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(COMMANDE_FERMER).build()
                )
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction != COMMANDE_FERMER.customAction) {
                return super.onCustomCommand(session, controller, customCommand, args)
            }
            session.player.run {
                stop()
                clearMediaItems()
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            if (controller.packageName != packageName) {
                return Futures.immediateFailedFuture(UnsupportedOperationException())
            }
            val items = mediaItems.map { item ->
                item.requestMetadata.extras?.let { sourceHttp.setDefaultRequestProperties(enTetesDepuis(it)) }
                val uri = item.requestMetadata.mediaUri ?: item.localConfiguration?.uri
                item.buildUpon()
                    .setUri(uri)
                    .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
                    .build()
            }
            return Futures.immediateFuture(items.toMutableList())
        }
    }
}

private val COMMANDE_FERMER = SessionCommand("com.lmelp.mobile.FERMER_PASSAGE", Bundle.EMPTY)

private fun enTetesDepuis(extras: Bundle): Map<String, String> =
    extras.keySet().mapNotNull { nom -> extras.getString(nom)?.let { nom to it } }.toMap()
