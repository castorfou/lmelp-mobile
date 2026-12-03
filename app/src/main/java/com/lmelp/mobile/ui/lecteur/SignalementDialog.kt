package com.lmelp.mobile.ui.lecteur

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lmelp.mobile.data.ecoute.COMMENTAIRE_SIGNALEMENT_MAX
import com.lmelp.mobile.data.ecoute.MotifSignalement
import com.lmelp.mobile.data.ecoute.ResultatSignalement
import com.lmelp.mobile.data.ecoute.bornerPosition
import com.lmelp.mobile.viewmodel.SignalementUiState

/**
 * Dialogue « Signaler » du lecteur (issue #202) : motif, commentaire facultatif avec compteur,
 * puis le résultat de l'envoi. Ouvert quand [SignalementUiState.passage] n'est pas null.
 */
@Composable
fun SignalementDialog(
    state: SignalementUiState,
    onChoisirMotif: (MotifSignalement) -> Unit,
    onModifierCommentaire: (String) -> Unit,
    onEnvoyer: () -> Unit,
    onFermer: () -> Unit
) {
    val passage = state.passage ?: return
    val resultat = state.resultat
    val termine = resultat != null && resultat !is ResultatSignalement.AReessayer
    AlertDialog(
        onDismissRequest = { if (!state.envoiEnCours) onFermer() },
        title = { Text("Signaler le Passage") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "${passage.livreTitre} — à ${minutesSecondes(bornerPosition(state.positionMs, passage.dureeMs))}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!termine) {
                    Column(modifier = Modifier.selectableGroup().padding(top = 8.dp)) {
                        MotifSignalement.entries.forEach { motif ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected = state.motif == motif,
                                        enabled = !state.envoiEnCours,
                                        role = Role.RadioButton,
                                        onClick = { onChoisirMotif(motif) }
                                    ),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = state.motif == motif, onClick = null)
                                Text(motif.libelle, modifier = Modifier.padding(start = 8.dp, top = 10.dp, bottom = 10.dp))
                            }
                        }
                    }
                    OutlinedTextField(
                        value = state.commentaire,
                        onValueChange = onModifierCommentaire,
                        enabled = !state.envoiEnCours,
                        label = { Text("Commentaire (facultatif)") },
                        supportingText = {
                            Text(
                                "${state.commentaire.length} / $COMMENTAIRE_SIGNALEMENT_MAX",
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.End
                            )
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                }
                if (state.envoiEnCours) {
                    CircularProgressIndicator(modifier = Modifier.padding(top = 8.dp))
                }
                if (resultat != null) {
                    Text(
                        text = resultat.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (resultat == ResultatSignalement.Envoye || resultat == ResultatSignalement.EnFile) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            if (!termine) {
                TextButton(onClick = onEnvoyer, enabled = state.peutEnvoyer) {
                    Text(if (resultat is ResultatSignalement.AReessayer) "Réessayer" else "Envoyer")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onFermer, enabled = !state.envoiEnCours) {
                Text(if (termine) "Fermer" else "Annuler")
            }
        }
    )
}

/**
 * Signalements en file abandonnés depuis la dernière ouverture (issue #203) : réponse
 * définitive au renvoi (400, 403, 404). Affiché une fois, si [message] n'est pas null.
 */
@Composable
fun SignalementAbandonDialog(message: String?, onFermer: () -> Unit) {
    if (message == null) return
    AlertDialog(
        onDismissRequest = onFermer,
        title = { Text("Signalements non envoyés") },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onFermer) { Text("OK") } }
    )
}
