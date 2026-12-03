package com.lmelp.mobile.data.ecoute

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * File d'envoi des signalements (issue #203) : un signalement qui n'a pas pu partir
 * ([ResultatSignalement.AReessayer] : réseau absent, 429, 502/503/504) est gardé dans [stockage]
 * et [planifierRenvoi] est appelé (WorkManager, contrainte réseau). Les autres résultats
 * sont définitifs : jamais remis en file.
 *
 * La clé d'écoute n'est pas stockée avec le signalement : elle est relue au moment du renvoi,
 * car l'auditeur a pu en changer entre-temps.
 */
class FileSignalements(
    private val api: SignalementApi,
    private val stockage: StockageFileSignalements,
    private val planifierRenvoi: () -> Unit
) : SignalementApi {

    private val verrou = Mutex()

    override suspend fun envoyer(signalement: Signalement, cle: CleEcoute): ResultatSignalement {
        val resultat = api.envoyer(signalement, cle)
        if (resultat !is ResultatSignalement.AReessayer) return resultat
        verrou.withLock {
            val etat = stockage.lire()
            stockage.ecrire(etat.copy(enAttente = etat.enAttente + signalement))
        }
        planifierRenvoi()
        return ResultatSignalement.EnFile
    }

    /** Signalements en attente d'envoi, du plus ancien au plus récent. */
    suspend fun enAttente(): List<Signalement> = verrou.withLock { stockage.lire().enAttente }

    /**
     * Renvoie la file avec [cle], la clé d'écoute du moment (null : aucune, rien n'est envoyé et
     * la file attend une clé). Envoyés et réponses définitives (400, 403, 404…) quittent la file,
     * ces dernières avec un message d'abandon. Rend true s'il reste des signalements à réessayer.
     * Le verrou n'est pas tenu pendant le réseau : un signalement ajouté entre-temps reste en file.
     */
    suspend fun renvoyer(cle: CleEcoute?): Boolean {
        if (cle == null) return false
        val aEnvoyer = enAttente()
        val traites = mutableListOf<Signalement>()
        val abandons = mutableListOf<String>()
        var resteAReessayer = false
        for (signalement in aEnvoyer) {
            when (val resultat = api.envoyer(signalement, cle)) {
                is ResultatSignalement.AReessayer -> resteAReessayer = true
                ResultatSignalement.Envoye, ResultatSignalement.EnFile -> traites += signalement
                else -> {
                    traites += signalement
                    abandons += resultat.message
                }
            }
        }
        verrou.withLock {
            val etat = stockage.lire()
            val restants = etat.enAttente.toMutableList()
            traites.forEach { restants.remove(it) }
            stockage.ecrire(EtatFileSignalements(restants, etat.abandons + abandons))
        }
        return resteAReessayer
    }

    /** Message des signalements abandonnés depuis la dernière fois, ou null ; effacé une fois lu. */
    suspend fun prendreMessageAbandon(): String? = verrou.withLock {
        val etat = stockage.lire()
        if (etat.abandons.isEmpty()) return@withLock null
        stockage.ecrire(etat.copy(abandons = emptyList()))
        messageAbandon(etat.abandons)
    }
}

private fun messageAbandon(abandons: List<String>): String {
    val debut = if (abandons.size == 1) "1 signalement en attente n'a pas pu être envoyé"
    else "${abandons.size} signalements en attente n'ont pas pu être envoyés"
    return "$debut : ${abandons.distinct().joinToString(" ; ")}"
}
