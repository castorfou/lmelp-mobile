package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.CleEcoute
import com.lmelp.mobile.data.ecoute.MotifSignalement
import com.lmelp.mobile.data.ecoute.OkHttpSignalementApi
import com.lmelp.mobile.data.ecoute.ResultatSignalement
import com.lmelp.mobile.data.ecoute.Signalement
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Issue #202 : `POST <base>/signalements` vers lmelp-streaming, code HTTP → résultat. */
class OkHttpSignalementApiTest {

    private lateinit var server: MockWebServer
    private val attentes = mutableListOf<Long>()

    private val signalement = Signalement(
        episodeId = "ep1", livreId = "l1", debutMs = 2_508_000, finMs = 2_571_000,
        motif = MotifSignalement.FIN_TROP_TOT, instantMs = 2_560_400, commentaire = null
    )

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun teardown() = server.shutdown()

    private fun cle() = CleEcoute(server.url("/lmelp/").toString(), "cle-de-test") // pragma: allowlist secret

    private fun api() = OkHttpSignalementApi(retryDelaysMs = listOf(1_000L, 3_000L), sleep = { attentes += it })

    private fun envoyer(vararg reponses: MockResponse): ResultatSignalement {
        reponses.forEach(server::enqueue)
        return runBlocking { api().envoyer(signalement, cle()) }
    }

    @Test
    fun `201 envoye, POST sur signalements avec la cle en en-tete et le corps JSON`() {
        assertEquals(ResultatSignalement.Envoye, envoyer(MockResponse().setResponseCode(201)))

        val requete = server.takeRequest()
        assertEquals("POST", requete.method)
        assertEquals("/lmelp/signalements", requete.path)
        assertEquals("cle-de-test", requete.getHeader("X-Lmelp-Cle"))
        assertEquals(true, requete.getHeader("Content-Type")?.startsWith("application/json"))
        val corps = JSONObject(requete.body.readUtf8())
        assertEquals("fin_trop_tot", corps.getString("motif"))
        assertEquals(2_560_400, corps.get("instant_ms"))
    }

    @Test
    fun `400 invalide`() {
        assertEquals(ResultatSignalement.Invalide(400), envoyer(MockResponse().setResponseCode(400)))
    }

    @Test
    fun `403 cle refusee`() {
        assertEquals(ResultatSignalement.CleRefusee, envoyer(MockResponse().setResponseCode(403)))
    }

    @Test
    fun `404 passage introuvable`() {
        assertEquals(ResultatSignalement.PassageIntrouvable, envoyer(MockResponse().setResponseCode(404)))
    }

    @Test
    fun `503 reessaye deux fois, puis a reessayer`() {
        val resultat = envoyer(
            MockResponse().setResponseCode(503), MockResponse().setResponseCode(503), MockResponse().setResponseCode(503)
        )
        assertEquals(ResultatSignalement.AReessayer(503), resultat)
        assertEquals(3, server.requestCount)
        assertEquals(listOf(1_000L, 3_000L), attentes)
    }

    @Test
    fun `503 puis 201 envoye`() {
        assertEquals(
            ResultatSignalement.Envoye,
            envoyer(MockResponse().setResponseCode(503), MockResponse().setResponseCode(201))
        )
    }

    @Test
    fun `429 a reessayer`() {
        val resultat = envoyer(
            MockResponse().setResponseCode(429), MockResponse().setResponseCode(429), MockResponse().setResponseCode(429)
        )
        assertEquals(ResultatSignalement.AReessayer(429), resultat)
    }

    @Test
    fun `serveur injoignable, a reessayer sans code`() {
        repeat(3) { server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)) }
        val resultat = runBlocking { api().envoyer(signalement, cle()) }
        assertEquals(ResultatSignalement.AReessayer(null), resultat)
    }

    @Test
    fun `500 definitif, sans reessai ni mise en file`() {
        val resultat = envoyer(MockResponse().setResponseCode(500), MockResponse().setResponseCode(201))
        assertEquals(ResultatSignalement.ErreurServeur(500), resultat)
        assertEquals(1, server.requestCount)
        assertTrue(attentes.isEmpty())
    }

    @Test
    fun `501 definitif`() {
        assertEquals(ResultatSignalement.ErreurServeur(501), envoyer(MockResponse().setResponseCode(501)))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `adresse du serveur mal formee, resultat definitif sans exception`() {
        val resultat = runBlocking {
            api().envoyer(signalement, CleEcoute("pas une url", "cle-de-test")) // pragma: allowlist secret
        }
        assertEquals(ResultatSignalement.AdresseInvalide, resultat)
        assertEquals("Adresse du serveur d'écoute invalide, rescannez le QR code", resultat.message)
    }

    @Test
    fun `autre code inattendu, invalide`() {
        assertEquals(ResultatSignalement.Invalide(401), envoyer(MockResponse().setResponseCode(401)))
    }
}
