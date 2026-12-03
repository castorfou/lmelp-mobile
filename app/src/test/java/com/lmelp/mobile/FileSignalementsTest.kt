package com.lmelp.mobile

import com.lmelp.mobile.data.ecoute.CleEcoute
import com.lmelp.mobile.data.ecoute.FichierFileSignalements
import com.lmelp.mobile.data.ecoute.FileSignalements
import com.lmelp.mobile.data.ecoute.MotifSignalement
import com.lmelp.mobile.data.ecoute.ResultatSignalement
import com.lmelp.mobile.data.ecoute.Signalement
import com.lmelp.mobile.data.ecoute.SignalementApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Réponses programmées, dans l'ordre ; la dernière se répète. */
private class ApiProgrammee(vararg reponses: ResultatSignalement) : SignalementApi {
    private val file = ArrayDeque(reponses.toList())
    val envois = mutableListOf<Pair<Signalement, CleEcoute>>()
    override suspend fun envoyer(signalement: Signalement, cle: CleEcoute): ResultatSignalement {
        envois += signalement to cle
        return if (file.size > 1) file.removeFirst() else file.first()
    }
}

/** Issue #203 : file d'envoi des signalements hors réseau. */
class FileSignalementsTest {

    @get:Rule
    val dossier = TemporaryFolder()

    private val cle = CleEcoute("https://lmelp-streaming.exemple.fr", "cle-1") // pragma: allowlist secret
    private val s1 = Signalement("ep1", "l1", 1_000, 60_000, MotifSignalement.FIN_TROP_TOT, 30_000, "coupé")
    private val s2 = Signalement("ep2", "l2", 2_000, 90_000, MotifSignalement.AUTRE, 2_000, null)
    private var planifications = 0

    private fun fichier() = dossier.root.resolve("signalements.json")
    private fun file(api: SignalementApi) =
        FileSignalements(api, FichierFileSignalements(fichier()), planifierRenvoi = { planifications++ })

    @Test
    fun `sans reseau, le signalement est mis en file et un renvoi est planifie`() = runTest {
        val file = file(ApiProgrammee(ResultatSignalement.AReessayer(null)))

        val resultat = file.envoyer(s1, cle)

        assertEquals(ResultatSignalement.EnFile, resultat)
        assertEquals(
            "Signalement enregistré, il sera envoyé dès que possible",
            ResultatSignalement.EnFile.message
        )
        assertEquals(listOf(s1), file.enAttente())
        assertEquals(1, planifications)
    }

    @Test
    fun `une reponse definitive n'est jamais mise en file`() = runTest {
        listOf(
            ResultatSignalement.Envoye,
            ResultatSignalement.Invalide(400),
            ResultatSignalement.CleRefusee,
            ResultatSignalement.PassageIntrouvable
        ).forEach { reponse ->
            val file = file(ApiProgrammee(reponse))

            assertEquals(reponse, file.envoyer(s1, cle))
            assertEquals(emptyList<Signalement>(), file.enAttente())
        }
        assertEquals(0, planifications)
    }

    @Test
    fun `la file survit a l appli, relue depuis le fichier, commentaire absent compris`() = runTest {
        val api = ApiProgrammee(ResultatSignalement.AReessayer(503))
        file(api).envoyer(s1, cle)
        file(api).envoyer(s2, cle)

        assertEquals(listOf(s1, s2), file(api).enAttente())
    }

    @Test
    fun `le renvoi utilise la cle du moment et vide la file une fois envoye`() = runTest {
        file(ApiProgrammee(ResultatSignalement.AReessayer(null))).envoyer(s1, cle)
        val nouvelleCle = CleEcoute("https://autre.exemple.fr", "cle-2") // pragma: allowlist secret
        val api = ApiProgrammee(ResultatSignalement.Envoye)

        val aReessayer = file(api).renvoyer(nouvelleCle)

        assertEquals(false, aReessayer)
        assertEquals(listOf(s1 to nouvelleCle), api.envois)
        assertEquals(emptyList<Signalement>(), file(api).enAttente())
    }

    @Test
    fun `le renvoi garde ce qui echoue encore faute de reseau`() = runTest {
        val enPanne = ApiProgrammee(ResultatSignalement.AReessayer(null))
        file(enPanne).envoyer(s1, cle)
        file(enPanne).envoyer(s2, cle)
        val api = ApiProgrammee(ResultatSignalement.Envoye, ResultatSignalement.AReessayer(429))

        val aReessayer = file(api).renvoyer(cle)

        assertEquals(true, aReessayer)
        assertEquals(listOf(s2), file(api).enAttente())
    }

    @Test
    fun `abandon sur 4xx, avec un message pour la prochaine ouverture donne une seule fois`() = runTest {
        val enPanne = ApiProgrammee(ResultatSignalement.AReessayer(null))
        listOf(s1, s2).forEach { file(enPanne).envoyer(it, cle) }
        val api = ApiProgrammee(ResultatSignalement.CleRefusee, ResultatSignalement.PassageIntrouvable)

        val aReessayer = file(api).renvoyer(cle)

        assertEquals(false, aReessayer)
        assertEquals(emptyList<Signalement>(), file(api).enAttente())
        assertEquals(
            "2 signalements en attente n'ont pas pu être envoyés : " +
                "Clé d'écoute refusée, rescannez le QR code ; Ce Passage n'existe plus",
            file(api).prendreMessageAbandon()
        )
        assertEquals(null, file(api).prendreMessageAbandon())
    }

    @Test
    fun `sans cle d'ecoute, le renvoi n'envoie rien et garde la file`() = runTest {
        file(ApiProgrammee(ResultatSignalement.AReessayer(null))).envoyer(s1, cle)
        val api = ApiProgrammee(ResultatSignalement.Envoye)

        val aReessayer = file(api).renvoyer(null)

        assertEquals(false, aReessayer)
        assertEquals(emptyList<Pair<Signalement, CleEcoute>>(), api.envois)
        assertEquals(listOf(s1), file(api).enAttente())
    }
}
