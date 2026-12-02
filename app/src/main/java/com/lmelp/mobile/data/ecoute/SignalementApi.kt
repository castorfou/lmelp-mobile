package com.lmelp.mobile.data.ecoute

import com.lmelp.mobile.data.remote.DEFAULT_RETRY_DELAYS_MS
import com.lmelp.mobile.data.remote.HttpStatusException
import com.lmelp.mobile.data.remote.isTransient
import com.lmelp.mobile.data.remote.withRetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Issue d'un envoi de signalement (issue #202). [AReessayer] est le seul cas qu'une file
 * d'envoi (#203) doit garder pour plus tard : les autres sont définitifs. [EnFile] est rendu
 * par [FileSignalements] à la place d'[AReessayer] : le signalement sera renvoyé plus tard.
 */
sealed class ResultatSignalement(val message: String) {
    /** 201. */
    data object Envoye : ResultatSignalement("Merci, signalement envoyé")

    /** 400 (corps refusé : bug de l'appli) ou autre code 4xx inattendu. */
    data class Invalide(val code: Int) :
        ResultatSignalement("Signalement refusé par le serveur (HTTP $code)")

    /** 403 : clé invalidée dans lmelp. */
    data object CleRefusee : ResultatSignalement("Clé d'écoute refusée, rescannez le QR code")

    /** 404 : plus de Passage pour cet épisode et ce livre (recalculé dans le back-office). */
    data object PassageIntrouvable : ResultatSignalement("Ce Passage n'existe plus")

    /** Pas envoyé maintenant, mais gardé dans la file d'envoi (issue #203). */
    data object EnFile : ResultatSignalement("Signalement enregistré, il sera envoyé dès que possible")

    /** 429, 5xx ou réseau absent ([code] null) : réessayer plus tard. */
    data class AReessayer(val code: Int?) : ResultatSignalement(
        if (code == null) "Pas de connexion au serveur d'écoute, réessayez plus tard"
        else "Serveur indisponible, réessayez plus tard"
    )
}

/** Envoi d'un signalement à lmelp-streaming, indépendant de l'UI (réutilisable par #203). */
interface SignalementApi {
    suspend fun envoyer(signalement: Signalement, cle: CleEcoute): ResultatSignalement
}

private val JSON = "application/json; charset=utf-8".toMediaType()

/** 429 (débit dépassé) se réessaie comme les 502/503/504 et les coupures réseau. */
private fun estPassagere(e: Throwable): Boolean =
    (e is HttpStatusException && e.code == 429) || isTransient(e)

/**
 * `POST <base>/signalements` avec la clé en en-tête `X-Lmelp-Cle` (contrat #195, section 4).
 * Les erreurs passagères sont réessayées ([withRetry], 1 s puis 3 s) avant de rendre
 * [ResultatSignalement.AReessayer]. Tourne sous [Dispatchers.IO].
 */
class OkHttpSignalementApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
    private val retryDelaysMs: List<Long> = DEFAULT_RETRY_DELAYS_MS,
    private val sleep: suspend (Long) -> Unit = { delay(it) }
) : SignalementApi {

    override suspend fun envoyer(signalement: Signalement, cle: CleEcoute): ResultatSignalement =
        withContext(Dispatchers.IO) {
            val requete = Request.Builder()
                .url("${cle.base.trimEnd('/')}/signalements")
                .header(EN_TETE_CLE_ECOUTE, cle.cle)
                .post(corpsSignalement(signalement).toRequestBody(JSON))
                .build()
            try {
                withRetry(delaysMs = retryDelaysMs, sleep = sleep, estPassagere = ::estPassagere) {
                    val code = client.newCall(requete).execute().use { it.code }
                    if (code == 429 || code >= 500) {
                        throw HttpStatusException(code, "Signalement : HTTP $code")
                    }
                    resultatDepuisCode(code)
                }
            } catch (e: HttpStatusException) {
                ResultatSignalement.AReessayer(e.code)
            } catch (e: IOException) {
                ResultatSignalement.AReessayer(null)
            }
        }
}

private fun resultatDepuisCode(code: Int): ResultatSignalement = when (code) {
    in 200..299 -> ResultatSignalement.Envoye
    403 -> ResultatSignalement.CleRefusee
    404 -> ResultatSignalement.PassageIntrouvable
    else -> ResultatSignalement.Invalide(code)
}
