package com.lmelp.mobile.ui.lecteur

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lmelp.mobile.data.ecoute.bornerPosition
import com.lmelp.mobile.viewmodel.EtatLecture
import com.lmelp.mobile.viewmodel.LecteurUiState
import com.lmelp.mobile.viewmodel.sautsActifs
import java.util.Locale

/** « 0:12 / 1:03 » : position dans le Passage et durée du Passage (issue #199). */
fun formatPositionPassage(positionMs: Long, dureeMs: Long): String {
    return "${minutesSecondes(bornerPosition(positionMs, dureeMs))} / ${minutesSecondes(dureeMs)}"
}

/**
 * « Suivant : <titre> » à la fin du Passage, s'il y a un Passage suivant dans l'émission
 * (issue #200). Null sinon : pas de bouton. Pas d'enchaînement automatique, sauf entre les Passages
 * d'un livre dans une émission lancés depuis la fiche livre (issue #217), où le suivant démarre seul.
 */
fun libelleSuivant(state: LecteurUiState): String? {
    if (state.etat != EtatLecture.Termine) return null
    val suivant = state.suivant ?: return null
    return "Suivant : ${suivant.livreTitre}"
}

/** Fond du rond ▶ d'un Passage vérifié (issue #211), même or que lmelp (back-office-lmelp#446). */
val OR_PASSAGE_VERIFIE = Color(0xFFFFD700)

/** Bord et icône du rond ▶ d'un Passage vérifié, icône « Passage vérifié » du lecteur. */
val BLEU_PASSAGE_VERIFIE = Color(0xFF0D6EFD)

/**
 * Couleurs, icône et description du rond ▶ ; [bord] null : pas de bord ; [symbole] null :
 * spinner de chargement à la place de l'icône.
 */
data class StyleRondEcoute(
    val fond: Color,
    val bord: Color?,
    val icone: Color,
    val description: String,
    val symbole: ImageVector? = Icons.Filled.PlayArrow
)

/**
 * Rond ▶ d'un Passage (issue #211) : or bordé de bleu s'il est vérifié, sinon [primaire]
 * avec une icône [surPrimaire], comme avant. Les couleurs ne dépendent pas de [affichage]
 * (issue #210) : seuls l'icône et la description suivent le Lecteur de Passages.
 */
fun styleRondEcoute(
    verifie: Boolean,
    primaire: Color,
    surPrimaire: Color,
    affichage: AffichageRond = AffichageRond.Ecouter
): StyleRondEcoute {
    val (symbole, action) = when (affichage) {
        AffichageRond.Ecouter -> Icons.Filled.PlayArrow to "Écouter le Passage"
        AffichageRond.Pause -> Icons.Filled.Pause to "Mettre en pause le Passage"
        AffichageRond.Chargement -> null to "Chargement du Passage"
    }
    return if (verifie) {
        StyleRondEcoute(
            fond = OR_PASSAGE_VERIFIE, bord = BLEU_PASSAGE_VERIFIE, icone = BLEU_PASSAGE_VERIFIE,
            description = "$action — Passage vérifié", symbole = symbole
        )
    } else {
        StyleRondEcoute(fond = primaire, bord = null, icone = surPrimaire, description = action, symbole = symbole)
    }
}

/** Le bouton « Signaler » n'est proposé que sur un Passage non vérifié (issue #211). */
fun peutSignaler(state: LecteurUiState): Boolean = state.passage?.verifie == false

internal fun minutesSecondes(ms: Long): String {
    val secondes = ms / 1000
    return "%d:%02d".format(Locale.ROOT, secondes / 60, secondes % 60)
}

/**
 * Lecteur fixé en bas d'écran, au-dessus de la barre de navigation (issue #199) :
 * recul / lecture-pause / avance de 10 s (#208), titre du livre sur deux lignes (ou message
 * d'erreur), position, icône Passage vérifié ou drapeau Signaler, fermer.
 */
@Composable
fun LecteurPassageBar(
    state: LecteurUiState,
    onBasculerLecture: () -> Unit,
    onFermer: () -> Unit,
    modifier: Modifier = Modifier,
    onEcouterSuivant: () -> Unit = {},
    /** Bouton « Signaler » un Passage mal découpé (issue #202) ; absent si null. */
    onSignaler: (() -> Unit)? = null,
    /** Reculer / avancer de 10 s (issue #208). */
    onReculer: () -> Unit = {},
    onAvancer: () -> Unit = {}
) {
    val passage = state.passage ?: return
    val dureeMs = passage.dureeMs.coerceAtLeast(1)
    Surface(modifier = modifier.fillMaxWidth(), tonalElevation = 3.dp) {
        Column {
            LinearProgressIndicator(
                progress = { (state.positionMs.toFloat() / dureeMs).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val sautsPossibles = sautsActifs(state.etat)
                IconButton(onClick = onReculer, enabled = sautsPossibles) {
                    Icon(Icons.Filled.Replay10, contentDescription = "Reculer de 10 secondes")
                }
                BoutonLecture(etat = state.etat, onClick = onBasculerLecture)
                IconButton(onClick = onAvancer, enabled = sautsPossibles) {
                    Icon(Icons.Filled.Forward10, contentDescription = "Avancer de 10 secondes")
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    val erreur = state.etat as? EtatLecture.Erreur
                    Text(
                        text = passage.livreTitre,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = if (erreur != null) 1 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (erreur != null) {
                        Text(
                            text = erreur.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = formatPositionPassage(state.positionMs, passage.dureeMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (passage.verifie) {
                    // Même encombrement que le drapeau Signaler, qu'elle remplace : icône seule.
                    Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.Verified,
                            contentDescription = "Passage vérifié",
                            tint = BLEU_PASSAGE_VERIFIE
                        )
                    }
                } else if (onSignaler != null && peutSignaler(state)) {
                    IconButton(onClick = onSignaler) {
                        Icon(Icons.Outlined.Flag, contentDescription = "Signaler un Passage mal découpé")
                    }
                }
                IconButton(onClick = onFermer) {
                    Icon(Icons.Filled.Close, contentDescription = "Fermer le lecteur")
                }
            }
            libelleSuivant(state)?.let { libelle ->
                TextButton(
                    onClick = onEcouterSuivant,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                ) {
                    Icon(
                        Icons.Filled.SkipNext,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = libelle,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun BoutonLecture(etat: EtatLecture, onClick: () -> Unit) {
    if (etat == EtatLecture.Chargement) {
        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        return
    }
    IconButton(onClick = onClick) {
        when (etat) {
            EtatLecture.Lecture -> Icon(Icons.Filled.Pause, contentDescription = "Pause")
            EtatLecture.Pause -> Icon(Icons.Filled.PlayArrow, contentDescription = "Lecture")
            else -> Icon(Icons.Filled.Replay, contentDescription = "Relancer le Passage")
        }
    }
}

/**
 * Rond ▶ devant un livre ou une émission dont le Passage est écoutable (issue #199),
 * doré si le Passage est vérifié (issue #211, [styleRondEcoute]). [affichage] reflète le
 * Lecteur de Passages (issue #210, [etatRondEcoute]) : ⏸ en lecture, spinner au chargement.
 */
@Composable
fun BoutonEcouterPassage(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    verifie: Boolean = false,
    affichage: AffichageRond = AffichageRond.Ecouter
) {
    val style = styleRondEcoute(
        verifie = verifie,
        primaire = MaterialTheme.colorScheme.primary,
        surPrimaire = MaterialTheme.colorScheme.onPrimary,
        affichage = affichage
    )
    IconButton(onClick = onClick, modifier = modifier.size(40.dp)) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(style.fond)
                .let { if (style.bord != null) it.border(2.dp, style.bord, CircleShape) else it },
            contentAlignment = Alignment.Center
        ) {
            val symbole = style.symbole
            if (symbole == null) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp).semantics { contentDescription = style.description },
                    color = style.icone,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(symbole, contentDescription = style.description, tint = style.icone, modifier = Modifier.size(20.dp))
            }
        }
    }
}
