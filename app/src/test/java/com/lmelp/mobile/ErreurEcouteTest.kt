package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.ErreurEcoute
import com.lmelp.mobile.data.ecoute.erreurEcouteDepuisCodeHttp
import com.lmelp.mobile.data.ecoute.erreurEcouteDepuisException
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Issue #199 : code HTTP de lmelp-streaming → message affiché dans le lecteur (commentaire de #195). */
class ErreurEcouteTest {

    @Test
    fun `403 demande de rescanner le QR code`() {
        assertEquals(ErreurEcoute.CleRefusee, erreurEcouteDepuisCodeHttp(403))
        assertEquals("Clé d'écoute refusée, rescannez le QR code", ErreurEcoute.CleRefusee.message)
    }

    @Test
    fun `503 serveur indisponible, sans demander de rescanner`() {
        assertEquals(ErreurEcoute.ServeurIndisponible, erreurEcouteDepuisCodeHttp(503))
        assertEquals("Serveur indisponible, réessayez plus tard", ErreurEcoute.ServeurIndisponible.message)
    }

    @Test
    fun `429 debit depasse`() {
        assertEquals(ErreurEcoute.DebitDepasse, erreurEcouteDepuisCodeHttp(429))
    }

    @Test
    fun `404 audio indisponible`() {
        assertEquals(ErreurEcoute.AudioIndisponible, erreurEcouteDepuisCodeHttp(404))
        assertEquals("Audio indisponible", ErreurEcoute.AudioIndisponible.message)
    }

    @Test
    fun `autre code, message generique avec le code`() {
        assertEquals(ErreurEcoute.Autre("Lecture impossible (HTTP 500)"), erreurEcouteDepuisCodeHttp(500))
    }

    @Test
    fun `reseau absent, message clair`() {
        val attendu = ErreurEcoute.PasDeReseau
        assertEquals(attendu, erreurEcouteDepuisException(UnknownHostException("lmelp-streaming.exemple.fr")))
        assertEquals(attendu, erreurEcouteDepuisException(IOException("échec", ConnectException("refused"))))
        assertEquals(attendu, erreurEcouteDepuisException(SocketTimeoutException()))
        assertEquals("Pas de connexion au serveur d'écoute", attendu.message)
    }

    @Test
    fun `autre exception, message generique`() {
        assertEquals(ErreurEcoute.Autre("Lecture impossible"), erreurEcouteDepuisException(IllegalStateException("x")))
    }
}
