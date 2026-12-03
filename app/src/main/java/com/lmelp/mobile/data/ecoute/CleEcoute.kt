package com.lmelp.mobile.data.ecoute

import kotlinx.coroutines.flow.Flow
import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder

/**
 * Clé d'écoute (issue #198, contrat #195) : adresse publique de lmelp-streaming et clé
 * partagée par tous les auditeurs. Remise par le QR code de la page « Configuration mobile »
 * de lmelp, invalidable à tout moment depuis lmelp.
 */
data class CleEcoute(val base: String, val cle: String) {
    /** URL de [chemin] (sans `/` initial) sur lmelp-streaming, que [base] finisse par `/` ou non. */
    fun url(chemin: String): String = "${base.trimEnd('/')}/$chemin"
}

/** Stockage local de la clé d'écoute, une seule à la fois (DataStore, `UserPreferencesRepository`). */
interface CleEcouteStorage {
    val cleEcoute: Flow<CleEcoute?>
    suspend fun enregistrerCleEcoute(cleEcoute: CleEcoute)
    suspend fun oublierCleEcoute()
}

sealed interface CleEcouteValidation {
    data class Valide(val cleEcoute: CleEcoute) : CleEcouteValidation
    data class Invalide(val message: String) : CleEcouteValidation
}

private const val SCHEMA_LIEN = "lmelp"
private const val HOTE_LIEN = "ecoute"
private const val ADRESSE_INVALIDE = "Adresse invalide"
private const val LIEN_ILLISIBLE = "Lien de clé d'écoute illisible"

/**
 * Valide une adresse et une clé, saisies à la main ou lues dans le lien.
 * L'adresse doit être en https avec un hôte ; le `/` final est retiré. La clé doit être
 * non vide : 32 caractères URL-safe sont attendus, mais la longueur n'est pas exigée.
 */
fun validerCleEcoute(base: String, cle: String): CleEcouteValidation {
    val adresse = base.trim().trimEnd('/')
    val cleNettoyee = cle.trim()
    val uri = try {
        URI(adresse)
    } catch (e: URISyntaxException) {
        return CleEcouteValidation.Invalide(ADRESSE_INVALIDE)
    }
    if (!uri.scheme.equals("https", ignoreCase = true)) {
        return CleEcouteValidation.Invalide("L'adresse doit commencer par https://")
    }
    if (uri.host.isNullOrEmpty()) return CleEcouteValidation.Invalide(ADRESSE_INVALIDE)
    if (cleNettoyee.isEmpty()) return CleEcouteValidation.Invalide("Clé manquante")
    return CleEcouteValidation.Valide(CleEcoute(adresse, cleNettoyee))
}

/**
 * Lit un lien `lmelp://ecoute?base=<adresse>&cle=<clé>` (paramètres encodés URL).
 * Renvoie null si ce n'est pas un lien de clé d'écoute (autre schéma ou autre hôte).
 */
fun parseLienEcoute(lien: String): CleEcouteValidation? {
    val uri = try {
        URI(lien)
    } catch (e: URISyntaxException) {
        return if (lien.startsWith("$SCHEMA_LIEN://$HOTE_LIEN", ignoreCase = true)) {
            CleEcouteValidation.Invalide(LIEN_ILLISIBLE)
        } else null
    }
    if (!uri.scheme.equals(SCHEMA_LIEN, ignoreCase = true) || !uri.host.equals(HOTE_LIEN, ignoreCase = true)) {
        return null
    }
    val parametres = try {
        uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.associate { paire ->
            val nom = paire.substringBefore('=')
            val valeur = paire.substringAfter('=', missingDelimiterValue = "")
            URLDecoder.decode(nom, "UTF-8") to URLDecoder.decode(valeur, "UTF-8")
        }
    } catch (e: IllegalArgumentException) {
        return CleEcouteValidation.Invalide(LIEN_ILLISIBLE)
    }
    val base = parametres["base"] ?: return CleEcouteValidation.Invalide("Lien incomplet : adresse absente")
    val cle = parametres["cle"] ?: return CleEcouteValidation.Invalide("Lien incomplet : clé absente")
    return validerCleEcoute(base, cle)
}
