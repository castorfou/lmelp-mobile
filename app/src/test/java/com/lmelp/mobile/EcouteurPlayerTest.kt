package com.lmelp.mobile

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.lmelp.mobile.data.ecoute.ErreurEcoute
import com.lmelp.mobile.data.ecoute.EvenementLecteur
import com.lmelp.mobile.player.EcouteurPlayer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/**
 * Issue #201 : le lecteur passe par un `MediaController`, dont les évènements viennent aussi
 * de la notification et du casque. Leur traduction en [EvenementLecteur] doit rester celle de #199.
 */
class EcouteurPlayerTest {

    private val player: Player = mock()
    private val recus = mutableListOf<EvenementLecteur>()
    private val ecouteur = EcouteurPlayer(player) { recus += it }

    private fun etat(playbackState: Int, playWhenReady: Boolean) {
        whenever(player.playbackState).thenReturn(playbackState)
        whenever(player.playWhenReady).thenReturn(playWhenReady)
    }

    @Test
    fun `la lecture qui demarre signale EnLecture`() {
        etat(Player.STATE_READY, true)
        ecouteur.onIsPlayingChanged(true)
        assertEquals(listOf(EvenementLecteur.EnLecture), recus)
    }

    @Test
    fun `pause depuis la notification ou le casque signale EnPause`() {
        etat(Player.STATE_READY, false)
        ecouteur.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        assertEquals(listOf(EvenementLecteur.EnPause), recus)
    }

    @Test
    fun `debranchement du casque signale EnPause`() {
        etat(Player.STATE_READY, false)
        ecouteur.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
        assertEquals(listOf(EvenementLecteur.EnPause), recus)
    }

    @Test
    fun `l'arret ou la fin du Passage ne sont pas une pause`() {
        etat(Player.STATE_IDLE, false)
        ecouteur.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        etat(Player.STATE_ENDED, false)
        ecouteur.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
        assertEquals(emptyList<EvenementLecteur>(), recus)
    }

    @Test
    fun `mise en memoire tampon pendant la lecture signale Chargement`() {
        etat(Player.STATE_BUFFERING, true)
        ecouteur.onPlaybackStateChanged(Player.STATE_BUFFERING)
        assertEquals(listOf(EvenementLecteur.Chargement), recus)
    }

    @Test
    fun `mise en memoire tampon en pause ne signale rien`() {
        etat(Player.STATE_BUFFERING, false)
        ecouteur.onPlaybackStateChanged(Player.STATE_BUFFERING)
        assertEquals(emptyList<EvenementLecteur>(), recus)
    }

    @Test
    fun `fin du Passage signale Termine`() {
        etat(Player.STATE_ENDED, true)
        ecouteur.onPlaybackStateChanged(Player.STATE_ENDED)
        assertEquals(listOf(EvenementLecteur.Termine), recus)
    }

    @Test
    fun `erreur reseau signalee avec son message`() {
        val erreur = ErreurLectureFactice(null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        ecouteur.onPlayerError(erreur)
        assertEquals(listOf(EvenementLecteur.Erreur(ErreurEcoute.PasDeReseau)), recus)
    }
}
