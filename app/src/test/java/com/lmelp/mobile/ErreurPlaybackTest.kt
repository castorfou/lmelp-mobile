package com.lmelp.mobile

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.lmelp.mobile.data.ecoute.ErreurEcoute
import com.lmelp.mobile.player.erreurEcouteDepuisPlayback
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.mock

/**
 * Issue #201 : l'erreur de lecture arrive du service de lecture par le `MediaController`.
 * Le code HTTP de lmelp-streaming reste la source du message ; à défaut, le code d'erreur Media3.
 */
class ErreurPlaybackTest {

    private fun erreurHttp(code: Int) = ErreurLectureFactice(
        HttpDataSource.InvalidResponseCodeException(code, null, null, emptyMap(), mock<DataSpec>(), ByteArray(0)),
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
    )

    @Test
    fun `le code HTTP de la cause donne le message`() {
        assertEquals(ErreurEcoute.CleRefusee, erreurEcouteDepuisPlayback(erreurHttp(403)))
        assertEquals(ErreurEcoute.DebitDepasse, erreurEcouteDepuisPlayback(erreurHttp(429)))
    }

    @Test
    fun `sans cause, connexion impossible ou expiree veut dire pas de reseau`() {
        listOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        ).forEach { code ->
            assertEquals(ErreurEcoute.PasDeReseau, erreurEcouteDepuisPlayback(ErreurLectureFactice(null, code)))
        }
    }

    @Test
    fun `sans cause ni code reseau, lecture impossible`() {
        assertEquals(
            ErreurEcoute.Autre("Lecture impossible"),
            erreurEcouteDepuisPlayback(
                ErreurLectureFactice(null, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
            )
        )
    }
}
