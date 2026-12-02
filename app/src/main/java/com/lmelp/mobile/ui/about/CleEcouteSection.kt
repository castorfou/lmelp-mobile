package com.lmelp.mobile.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.lmelp.mobile.viewmodel.CleEcouteUiState

/** Clé affichée sans être révélée : « •••• » puis ses 4 derniers caractères. */
fun masquerCle(cle: String): String = "••••" + cle.takeLast(4)

/**
 * Section « Écoute des Passages » de l'écran À propos (issue #198) : état de la clé,
 * saisie manuelle en secours du QR code, et oubli.
 */
@Composable
fun CleEcouteSection(
    state: CleEcouteUiState,
    /** Renvoie vrai si la saisie est valide (elle est alors enregistrée). */
    onEnregistrer: (base: String, cle: String) -> Boolean,
    onOublier: () -> Unit,
    onAnnulerSaisie: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var saisieOuverte by rememberSaveable { mutableStateOf(false) }
    val cleEnregistree = state.cleEnregistree

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Écoute des Passages", style = MaterialTheme.typography.titleMedium)
        if (cleEnregistree != null) {
            Text(
                text = "Clé d'écoute enregistrée pour ${cleEnregistree.base} (${masquerCle(cleEnregistree.cle)})",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(
                text = "Aucune clé d'écoute. Scannez avec l'appareil photo le QR code de la page " +
                    "« Configuration mobile » de lmelp, ou saisissez l'adresse et la clé.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (saisieOuverte) {
            SaisieCleEcoute(
                erreur = state.erreurSaisie,
                adresseInitiale = cleEnregistree?.base.orEmpty(),
                onEnregistrer = { base, cle -> if (onEnregistrer(base, cle)) saisieOuverte = false },
                onAnnuler = {
                    saisieOuverte = false
                    onAnnulerSaisie()
                }
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { saisieOuverte = true }) {
                    Text(if (cleEnregistree != null) "Modifier" else "Saisir à la main")
                }
                if (cleEnregistree != null) {
                    OutlinedButton(onClick = onOublier) { Text("Oublier la clé") }
                }
            }
        }
    }
}

@Composable
private fun SaisieCleEcoute(
    erreur: String?,
    adresseInitiale: String,
    onEnregistrer: (base: String, cle: String) -> Unit,
    onAnnuler: () -> Unit
) {
    var adresse by rememberSaveable { mutableStateOf(adresseInitiale) }
    var cle by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(
        value = adresse,
        onValueChange = { adresse = it },
        label = { Text("Adresse (https://…)") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = cle,
        onValueChange = { cle = it },
        label = { Text("Clé") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth()
    )
    if (erreur != null) {
        Text(erreur, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
        Button(onClick = { onEnregistrer(adresse, cle) }) { Text("Enregistrer") }
        TextButton(onClick = onAnnuler) { Text("Annuler") }
    }
}

/** Confirmation d'un lien lmelp://ecoute reçu, ou motif de refus d'un lien invalide. */
@Composable
fun CleEcouteDialogs(
    state: CleEcouteUiState,
    onConfirmer: () -> Unit,
    onRefuser: () -> Unit,
    onFermerErreur: () -> Unit
) {
    state.lienAConfirmer?.let { cle ->
        AlertDialog(
            onDismissRequest = onRefuser,
            title = { Text("Clé d'écoute") },
            text = {
                val remplace = state.cleEnregistree?.let { "\nElle remplacera la clé enregistrée pour ${it.base}." }.orEmpty()
                Text("Enregistrer la clé d'écoute pour ${cle.base} ?$remplace")
            },
            confirmButton = { TextButton(onClick = onConfirmer) { Text("Enregistrer") } },
            dismissButton = { TextButton(onClick = onRefuser) { Text("Annuler") } }
        )
    }
    state.erreurLien?.let { message ->
        AlertDialog(
            onDismissRequest = onFermerErreur,
            title = { Text("Clé d'écoute non enregistrée") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = onFermerErreur) { Text("OK") } }
        )
    }
}
