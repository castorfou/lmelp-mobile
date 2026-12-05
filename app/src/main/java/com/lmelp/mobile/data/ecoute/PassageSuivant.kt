package com.lmelp.mobile.data.ecoute

/**
 * Passage proposé à la fin de [courant] (issues #200 et #217) : parmi [passagesEmission], celui du
 * même épisode qui commence juste après, par `debut_ms` croissant, quel que soit le livre : un
 * second Passage du même livre (deux coups de cœur séparés) est proposé à son tour. Null pour le
 * dernier Passage, une émission à un seul Passage, ou une liste vide.
 */
fun passageSuivant(passagesEmission: List<PassageEcoute>, courant: PassageEcoute): PassageEcoute? =
    passagesEmission
        .filter { it.episodeId == courant.episodeId && it.debutMs > courant.debutMs }
        .minByOrNull { it.debutMs }

/**
 * Passage proposé à la fin de [courant] quand on écoute tous les Passages d'un livre (issue #214) :
 * celui qui suit dans [passagesLivre], dans l'ordre de la liste (du plus long au plus court) et
 * d'une émission à l'autre. [courant] est reconnu par `(episodeId, livreId, debutMs)` : un livre peut
 * avoir plusieurs Passages dans une même émission (issue #217). Null pour le dernier, un livre à un
 * seul Passage, ou un [courant] absent de la liste.
 */
fun passageSuivantDuLivre(passagesLivre: List<PassageEcoute>, courant: PassageEcoute): PassageEcoute? {
    val position = passagesLivre.indexOfFirst { it.episodeId == courant.episodeId && it.livreId == courant.livreId && it.debutMs == courant.debutMs }
    return if (position < 0) null else passagesLivre.getOrNull(position + 1)
}
