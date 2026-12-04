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
 * lecteur si son couple ([episodeId], [livreId]), clé primaire de `passages`, est celui de
 * `lecteur.passage` : le titre ou `verifie` n'entrent pas en compte. Le tap sur le rond du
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

/** Rond du Passage éventuel d'une fiche (livre, émission) : ▶ s'il n'y a pas de Passage. */
fun affichageRondPassage(passage: PassageEcoute?, lecteur: LecteurUiState): AffichageRond =
    passage?.let { etatRondEcoute(it.episodeId, it.livreId, lecteur).affichage } ?: AffichageRond.Ecouter

/**
 * Tap sur le rond de [passage] : décidé au moment du tap d'après l'état courant du lecteur,
 * pour qu'un tap reprenne là où une pause venue d'ailleurs (notification, casque) a arrêté.
 */
fun toucherRond(
    passage: PassageEcoute,
    lecteur: LecteurUiState,
    ecouter: (PassageEcoute) -> Unit,
    basculerLecture: () -> Unit
) {
    when (etatRondEcoute(passage.episodeId, passage.livreId, lecteur).action) {
        ActionRond.Ecouter -> ecouter(passage)
        ActionRond.BasculerLecture -> basculerLecture()
    }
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
