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

/**
 * Passage proposé à la fin de [courant] quand on écoute tous les Passages d'un livre (issue #214) :
 * celui qui suit dans [passagesLivre], dans l'ordre de la liste (du plus long au plus court) et
 * d'une émission à l'autre. Null pour le dernier, un livre à un seul Passage, ou un [courant]
 * absent de la liste.
 */
fun passageSuivantDuLivre(passagesLivre: List<PassageEcoute>, courant: PassageEcoute): PassageEcoute? {
    val position = passagesLivre.indexOfFirst { it.episodeId == courant.episodeId && it.livreId == courant.livreId }
    return if (position < 0) null else passagesLivre.getOrNull(position + 1)
}
