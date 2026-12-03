package com.lmelp.mobile.data.ecoute

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Messages communs au lecteur ([ErreurEcoute]) et au signalement ([ResultatSignalement]). */
const val MESSAGE_CLE_REFUSEE = "Clé d'écoute refusée, rescannez le QR code"
const val MESSAGE_SERVEUR_INDISPONIBLE = "Serveur indisponible, réessayez plus tard"
const val MESSAGE_PAS_DE_RESEAU = "Pas de connexion au serveur d'écoute"
const val MESSAGE_SANS_CLE = "Aucune clé d'écoute : scannez le QR code de lmelp (À propos)"

/**
 * Échec de lecture d'un Passage (issue #199), d'après les codes de lmelp-streaming
 * (commentaire de #195). [message] est affiché tel quel dans le lecteur.
 */
sealed class ErreurEcoute(val message: String) {
    /** 403 : clé invalidée ou fausse. */
    data object CleRefusee : ErreurEcoute(MESSAGE_CLE_REFUSEE)

    /** 503 : back-office injoignable. Surtout pas « rescannez » : la clé n'y est pour rien. */
    data object ServeurIndisponible : ErreurEcoute(MESSAGE_SERVEUR_INDISPONIBLE)

    /** 429 : débit dépassé ; le lecteur réessaie après une courte attente avant d'afficher ce message. */
    data object DebitDepasse : ErreurEcoute("Trop de demandes, réessayez dans un instant")

    /** 404 : fichier absent sur le NAS (ou téléchargement en cours), ou chemin inconnu dans l'export. */
    data object AudioIndisponible : ErreurEcoute("Audio indisponible")

    data object PasDeReseau : ErreurEcoute(MESSAGE_PAS_DE_RESEAU)

    data class Autre(val detail: String) : ErreurEcoute(detail)
}

private const val LECTURE_IMPOSSIBLE = "Lecture impossible"

fun erreurEcouteDepuisCodeHttp(code: Int): ErreurEcoute = when (code) {
    403 -> ErreurEcoute.CleRefusee
    503 -> ErreurEcoute.ServeurIndisponible
    429 -> ErreurEcoute.DebitDepasse
    404 -> ErreurEcoute.AudioIndisponible
    else -> ErreurEcoute.Autre("$LECTURE_IMPOSSIBLE (HTTP $code)")
}

/** Erreur sans code HTTP : réseau absent ou injoignable (cause cherchée dans toute la chaîne). */
fun erreurEcouteDepuisException(e: Throwable): ErreurEcoute =
    if (generateSequence(e) { it.cause }.take(10).any { it.estErreurReseau() }) ErreurEcoute.PasDeReseau
    else ErreurEcoute.Autre(LECTURE_IMPOSSIBLE)

private fun Throwable.estErreurReseau() =
    this is UnknownHostException || this is ConnectException ||
        this is SocketTimeoutException || this is NoRouteToHostException
