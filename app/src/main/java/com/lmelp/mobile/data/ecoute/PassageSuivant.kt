package com.lmelp.mobile.data.ecoute

/**
 * Passage proposé à la fin de [courant] (issue #200) : parmi [passagesEmission], celui du même
 * épisode qui commence juste après, par `debut_ms` croissant. Null pour le dernier Passage,
 * une émission à un seul Passage, ou une liste vide (fiche livre : une seule émission).
 */
fun passageSuivant(passagesEmission: List<PassageEcoute>, courant: PassageEcoute): PassageEcoute? =
    passagesEmission
        .filter { it.episodeId == courant.episodeId && it.livreId != courant.livreId }
        .filter { it.debutMs > courant.debutMs }
        .minByOrNull { it.debutMs }
