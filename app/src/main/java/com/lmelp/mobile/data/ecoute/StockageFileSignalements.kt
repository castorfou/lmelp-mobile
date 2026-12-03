package com.lmelp.mobile.data.ecoute

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File

/**
 * Contenu de la file d'envoi (issue #203) : signalements à renvoyer, et messages des
 * signalements abandonnés depuis, à montrer à la prochaine ouverture de l'appli.
 */
data class EtatFileSignalements(
    val enAttente: List<Signalement> = emptyList(),
    val abandons: List<String> = emptyList()
)

/** Stockage local de la file. Pas dans `lmelp.db`, remplacée à chaque mise à jour des données. */
interface StockageFileSignalements {
    suspend fun lire(): EtatFileSignalements
    suspend fun ecrire(etat: EtatFileSignalements)
}

/**
 * File stockée dans un fichier JSON (`filesDir`). Fichier absent ou illisible : file vide.
 * Écriture dans un fichier temporaire puis renommage, pour ne jamais laisser un fichier à moitié écrit.
 */
class FichierFileSignalements(private val fichier: File) : StockageFileSignalements {

    override suspend fun lire(): EtatFileSignalements = withContext(Dispatchers.IO) {
        if (!fichier.exists()) return@withContext EtatFileSignalements()
        try {
            val json = JSONObject(fichier.readText())
            val enAttente = json.optJSONArray("en_attente") ?: JSONArray()
            val abandons = json.optJSONArray("abandons") ?: JSONArray()
            EtatFileSignalements(
                enAttente = (0 until enAttente.length()).mapNotNull { signalementDepuisJson(enAttente.getJSONObject(it)) },
                abandons = (0 until abandons.length()).map { abandons.getString(it) }
            )
        } catch (e: JSONException) {
            EtatFileSignalements()
        }
    }

    override suspend fun ecrire(etat: EtatFileSignalements) = withContext(Dispatchers.IO) {
        val json = JSONObject()
            .put("en_attente", JSONArray(etat.enAttente.map { JSONObject(corpsSignalement(it)) }))
            .put("abandons", JSONArray(etat.abandons))
        fichier.parentFile?.mkdirs()
        val temporaire = File(fichier.path + ".tmp")
        temporaire.writeText(json.toString())
        if (!temporaire.renameTo(fichier)) {
            fichier.delete()
            temporaire.renameTo(fichier)
        }
        Unit
    }
}

/** Relit un signalement écrit par [corpsSignalement] ; null si le motif est inconnu. */
private fun signalementDepuisJson(json: JSONObject): Signalement? {
    val motif = MotifSignalement.entries.firstOrNull { it.code == json.getString("motif") } ?: return null
    return Signalement(
        episodeId = json.getString("episode_id"),
        livreId = json.getString("livre_id"),
        debutMs = json.getLong("debut_ms"),
        finMs = json.getLong("fin_ms"),
        motif = motif,
        instantMs = json.getLong("instant_ms"),
        commentaire = if (json.has("commentaire")) json.getString("commentaire") else null
    )
}
