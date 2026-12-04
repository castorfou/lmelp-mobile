package com.lmelp.mobile.ui.lecteur

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.data.repository.PassagesRepository
import com.lmelp.mobile.viewmodel.LecteurUiState
import com.lmelp.mobile.viewmodel.PassagesListeViewModel

/**
 * Ce que `Navigation` donne aux listes pour écouter les Passages de leurs livres (issue #214) :
 * le [repository] des Passages, l'état du lecteur (sans sa position, pour ne pas recomposer les
 * listes à chaque tick) et le tap sur un rond, décidé à l'instant du tap.
 */
data class EcouteListe(
    val repository: PassagesRepository,
    val cleConfiguree: Boolean,
    val lecteur: LecteurUiState,
    val onToucher: (List<PassageEcoute>) -> Unit
)

/** Rond ▶ d'un livre dans une liste : ses [passages] et de quoi suivre le lecteur. */
data class RondListe(val passages: List<PassageEcoute>, val ecoute: EcouteListe)

/**
 * Rond du livre [livreId], ou null : pas de clé d'écoute, livre sans Passage écoutable
 * (ou sans identifiant côté Masque).
 */
fun rondListe(
    ecoute: EcouteListe?,
    passagesParLivre: Map<String, List<PassageEcoute>>,
    livreId: String?
): RondListe? {
    if (ecoute == null || !ecoute.cleConfiguree || livreId == null) return null
    val passages = passagesParLivre[livreId]?.takeIf { it.isNotEmpty() } ?: return null
    return RondListe(passages, ecoute)
}

/**
 * Charge les Passages des [livreIds] affichés et rend la fonction qui donne le rond d'un livre
 * (null sans rond). Sans clé d'écoute, rien n'est chargé.
 */
@Composable
fun rememberRondsListe(ecoute: EcouteListe?, livreIds: List<String>): (String?) -> RondListe? {
    if (ecoute == null || !ecoute.cleConfiguree) return { null }
    val viewModel: PassagesListeViewModel = viewModel(factory = PassagesListeViewModel.Factory(ecoute.repository))
    LaunchedEffect(livreIds) { viewModel.charger(livreIds) }
    val passages by viewModel.passages.collectAsStateWithLifecycle()
    return { livreId -> rondListe(ecoute, passages, livreId) }
}

/** Largeur de la zone d'action du rond, à droite de la carte (emplacement D, issue #214). */
val LargeurZoneRond: Dp = 56.dp

/** Zone d'action à droite d'une carte : un filet vertical, puis le rond centré sur toute la hauteur. */
@Composable
fun ZoneRondListe(rond: RondListe) {
    val etat = etatRondLivre(rond.passages, rond.ecoute.lecteur)
    VerticalDivider(modifier = Modifier.fillMaxHeight().padding(vertical = 12.dp))
    val toucher = { rond.ecoute.onToucher(rond.passages) }
    // Toute la zone vaut pour le rond : un tap à côté du bouton ne doit pas ouvrir la fiche du livre
    Box(
        modifier = Modifier.width(LargeurZoneRond).fillMaxHeight().clickable(onClick = toucher),
        contentAlignment = Alignment.Center
    ) {
        BoutonEcouterPassage(
            onClick = toucher,
            verifie = etat.verifie,
            affichage = etat.affichage
        )
    }
}
