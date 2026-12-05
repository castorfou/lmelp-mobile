package com.lmelp.mobile.ui.lecteur

import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.viewmodel.EtatLecture
import com.lmelp.mobile.viewmodel.LecteurUiState

/** Icône du rond d'un Passage sur les fiches (issue #210). */
enum class AffichageRond { Ecouter, Pause, Chargement }

/** Effet d'un tap sur le rond : `ecouter()` (depuis 0) ou `basculerLecture()` du lecteur. */
enum class ActionRond { Ecouter, BasculerLecture }

data class EtatRondEcoute(val affichage: AffichageRond, val action: ActionRond)

/**
 * Rond d'un Passage selon l'état du Lecteur de Passages (issue #210). Le Passage est celui du
 * lecteur si son couple ([episodeId], [livreId]) est celui de `lecteur.passage` : le titre,
 * `verifie` ou le début n'entrent pas en compte. Le tap sur le rond du
 * lecteur suit `basculerLecture()` (pause, reprise, relance) ; sinon il lance le Passage
 * depuis 0 avec `ecouter()`.
 */
fun etatRondEcoute(episodeId: String, livreId: String, lecteur: LecteurUiState): EtatRondEcoute {
    val courant = lecteur.passage
    if (courant == null || courant.episodeId != episodeId || courant.livreId != livreId) {
        return EtatRondEcoute(AffichageRond.Ecouter, ActionRond.Ecouter)
    }
    val affichage = when (lecteur.etat) {
        EtatLecture.Lecture -> AffichageRond.Pause
        EtatLecture.Chargement -> AffichageRond.Chargement
        EtatLecture.Pause, EtatLecture.Termine, is EtatLecture.Erreur -> AffichageRond.Ecouter
    }
    return EtatRondEcoute(affichage, ActionRond.BasculerLecture)
}

/** Rond d'un livre dans une liste (issue #214) : son état et sa couleur (doré si tout est vérifié). */
data class EtatRondLivre(val affichage: AffichageRond, val action: ActionRond, val verifie: Boolean)

/**
 * Rond d'un livre dans une liste (issue #214) : il représente tous les [passages] du livre. Il suit
 * le lecteur dès que celui-ci joue l'un d'eux, ou même un Passage du même livre lancé d'ailleurs
 * (fiche émission), reconnu par son seul `livreId`. Doré seulement si tous sont vérifiés.
 */
fun etatRondLivre(passages: List<PassageEcoute>, lecteur: LecteurUiState): EtatRondLivre {
    val verifie = passages.isNotEmpty() && passages.all { it.verifie }
    val livreId = passages.firstOrNull()?.livreId
    val courant = lecteur.passage?.takeIf { it.livreId == livreId }
    val etat = if (courant == null) {
        EtatRondEcoute(AffichageRond.Ecouter, ActionRond.Ecouter)
    } else {
        etatRondEcoute(courant.episodeId, courant.livreId, lecteur)
    }
    return EtatRondLivre(etat.affichage, etat.action, verifie)
}

/**
 * Tap sur le rond d'un livre (issue #214), décidé au moment du tap comme [toucherRond] : lance
 * tous les [passages] du livre à la suite, ou met en pause / reprend s'il est déjà dans le lecteur.
 */
fun toucherRondLivre(
    passages: List<PassageEcoute>,
    lecteur: LecteurUiState,
    ecouter: (List<PassageEcoute>) -> Unit,
    basculerLecture: () -> Unit
) {
    when (etatRondLivre(passages, lecteur).action) {
        ActionRond.Ecouter -> ecouter(passages)
        ActionRond.BasculerLecture -> basculerLecture()
    }
}

/**
 * Rond d'un livre dans une émission (issue #217) : il représente les [passages] du livre dans cette
 * émission, un ou plusieurs, sur la fiche émission comme sur la fiche livre. Il suit le lecteur dès
 * que celui-ci joue l'un d'eux, mais pas le même livre dans une autre émission. Doré seulement si
 * tous sont vérifiés.
 */
fun etatRondEmissionLivre(passages: List<PassageEcoute>, lecteur: LecteurUiState): EtatRondLivre {
    val verifie = passages.isNotEmpty() && passages.all { it.verifie }
    val etat = passages.firstOrNull()
        ?.let { etatRondEcoute(it.episodeId, it.livreId, lecteur) }
        ?: EtatRondEcoute(AffichageRond.Ecouter, ActionRond.Ecouter)
    return EtatRondLivre(etat.affichage, etat.action, verifie)
}

/**
 * Tap sur le rond d'un livre dans une émission (issue #217), décidé au moment du tap comme
 * [toucherRond] : lance les [passages] ([ecouter]), ou met en pause / reprend s'ils sont dans le lecteur.
 */
fun toucherRondEmissionLivre(
    passages: List<PassageEcoute>,
    lecteur: LecteurUiState,
    ecouter: (List<PassageEcoute>) -> Unit,
    basculerLecture: () -> Unit
) {
    when (etatRondEmissionLivre(passages, lecteur).action) {
        ActionRond.Ecouter -> ecouter(passages)
        ActionRond.BasculerLecture -> basculerLecture()
    }
}
