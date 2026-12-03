package com.lmelp.mobile.ui.about

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lmelp.mobile.BuildConfig
import com.lmelp.mobile.data.ecoute.scannerQrCodeDepuis
import com.lmelp.mobile.data.model.AppUpdateState
import com.lmelp.mobile.data.model.DataUpdateState
import com.lmelp.mobile.data.model.DbInfoUi
import com.lmelp.mobile.data.repository.AppUpdateRepository
import com.lmelp.mobile.data.repository.DataUpdateRepository
import com.lmelp.mobile.data.repository.MetadataRepository
import com.lmelp.mobile.data.update.ApkInstallOutcome
import com.lmelp.mobile.data.update.isPreviewVersion
import com.lmelp.mobile.viewmodel.AboutViewModel
import com.lmelp.mobile.viewmodel.CleEcouteUiState
import com.lmelp.mobile.viewmodel.CleEcouteViewModel
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Résumé lisible des infos DB pour AboutScreen (issue #116). */
fun formatDbInfoSummary(dbInfo: DbInfoUi): String =
    "Export du ${dbInfo.exportDate} — " +
        "${dbInfo.nbEmissions} émissions, ${dbInfo.nbLivres} livres, ${dbInfo.nbAvis} avis"

/** Ligne de version de l'en-tête : versionName de l'APK, commit et date de build (issue #161). */
fun formatVersionLine(versionName: String, gitCommit: String, buildDate: String): String {
    val preview = if (isPreviewVersion(versionName)) " (préversion)" else ""
    return "Version $versionName$preview · $gitCommit ($buildDate)"
}

/** Libellé du bouton/état de mise à jour des données (issue #118). */
fun formatUpdateStateLabel(state: DataUpdateState): String = when (state) {
    is DataUpdateState.Idle -> "Vérifier les mises à jour"
    is DataUpdateState.Checking -> "Vérification en cours…"
    is DataUpdateState.UpdateAvailable ->
        "Mise à jour disponible (export du ${state.remote.exportDate}) — Mettre à jour"
    is DataUpdateState.Downloading -> "Téléchargement en cours…"
    is DataUpdateState.Verifying -> "Vérification du fichier téléchargé…"
    is DataUpdateState.Replacing -> "Mise à jour de la base…"
    is DataUpdateState.Restarting -> "Mise à jour appliquée ! Veuillez rouvrir l'application."
    is DataUpdateState.Success -> "Base à jour"
    // Message déjà rédigé pour l'utilisateur par updateErrorMessage (issue #156)
    is DataUpdateState.Error -> state.message
}

/** Titre du bloc « nouvelle version de l'appli », null s'il n'y en a pas (issues #162 et #173). */
fun formatAppUpdateTitle(state: AppUpdateState): String? {
    val release = when (state) {
        is AppUpdateState.Idle -> return null
        is AppUpdateState.UpdateAvailable -> state.release
        is AppUpdateState.Downloading -> state.release
        is AppUpdateState.NeedsPermission -> state.release
        is AppUpdateState.Installing -> state.release
        is AppUpdateState.Error -> state.release
    }
    return if (release.isPreview) "Préversion ${release.versionName} disponible"
    else "Nouvelle version ${release.versionName} disponible"
}

/** Libellé du bouton du bloc « nouvelle version de l'appli » (issue #162). */
fun formatAppUpdateButtonLabel(state: AppUpdateState): String = when (state) {
    is AppUpdateState.Idle, is AppUpdateState.UpdateAvailable -> "Télécharger et installer"
    is AppUpdateState.Downloading -> "Téléchargement en cours…"
    is AppUpdateState.NeedsPermission -> "Autoriser LMELP à installer des applications, puis réessayer"
    is AppUpdateState.Installing -> "Relancer l'installation"
    // Message déjà rédigé pour l'utilisateur par updateErrorMessage (issue #168) ;
    // le bouton reste actif et relance le téléchargement.
    is AppUpdateState.Error -> state.message
}

@Composable
fun AboutScreen(
    repository: MetadataRepository,
    dataUpdateRepository: DataUpdateRepository,
    targetDbFile: File,
    tempDir: File,
    onRestartRequired: () -> Unit = {},
    appUpdateRepository: AppUpdateRepository? = null,
    installApk: (File) -> ApkInstallOutcome = { ApkInstallOutcome.NeedsPermission },
    cleEcouteViewModel: CleEcouteViewModel? = null,
    modifier: Modifier = Modifier
) {
    val cleEcouteState = cleEcouteViewModel?.uiState?.collectAsStateWithLifecycle()?.value
    val viewModel: AboutViewModel = viewModel(
        factory = AboutViewModel.Factory(repository, dataUpdateRepository, appUpdateRepository)
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val dataUpdateState by viewModel.dataUpdateState.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Historique généré au build dans un asset (issue #170) : pas de plafond de 64 Ko comme BuildConfig
    val historique by produceState(initialValue = "") {
        value = withContext(Dispatchers.IO) {
            // IOException seulement : une CancellationException doit se propager
            try {
                context.assets.open(HISTORIQUE_ASSET).bufferedReader().use { it.readText() }
            } catch (e: IOException) {
                ""
            }
        }
    }
    AboutContent(
        versionName = BuildConfig.VERSION_NAME,
        gitCommit = BuildConfig.GIT_COMMIT,
        buildDate = BuildConfig.BUILD_DATE,
        historique = historique,
        dbInfo = uiState.dbInfo,
        dataUpdateState = dataUpdateState,
        onCheckForUpdate = { viewModel.checkForUpdateManually() },
        onApplyUpdate = {
            viewModel.applyUpdate(targetDbFile, tempDir, onSuccess = onRestartRequired)
        },
        appUpdateState = appUpdateState,
        onInstallAppUpdate = { viewModel.installAppUpdate(tempDir, installApk) },
        cleEcouteState = cleEcouteState,
        onEnregistrerCleEcoute = { base, cle -> cleEcouteViewModel?.enregistrerSaisie(base, cle) ?: false },
        onOublierCleEcoute = { cleEcouteViewModel?.oublier() },
        onAnnulerSaisieCleEcoute = { cleEcouteViewModel?.annulerSaisie() },
        onScannerCleEcoute = { cleEcouteViewModel?.scannerQrCode(scannerQrCodeDepuis(context)) },
        modifier = modifier
    )
}

@Composable
fun AboutContent(
    versionName: String,
    gitCommit: String,
    buildDate: String,
    historique: String,
    dbInfo: DbInfoUi? = null,
    dataUpdateState: DataUpdateState = DataUpdateState.Idle,
    onCheckForUpdate: () -> Unit = {},
    onApplyUpdate: () -> Unit = {},
    appUpdateState: AppUpdateState = AppUpdateState.Idle,
    onInstallAppUpdate: () -> Unit = {},
    cleEcouteState: CleEcouteUiState? = null,
    onEnregistrerCleEcoute: (String, String) -> Boolean = { _, _ -> false },
    onOublierCleEcoute: () -> Unit = {},
    onAnnulerSaisieCleEcoute: () -> Unit = {},
    onScannerCleEcoute: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val sections = remember(historique, versionName) {
        groupHistoriqueByVersion(parseHistorique(historique), installedVersionName = versionName)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Le Masque et la Plume",
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = formatVersionLine(versionName, gitCommit, buildDate),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        val appUpdateTitle = formatAppUpdateTitle(appUpdateState)
        if (appUpdateTitle != null) {
            item {
                Text(
                    text = "Application",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Text(
                    text = appUpdateTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Button(
                    onClick = onInstallAppUpdate,
                    enabled = appUpdateState !is AppUpdateState.Downloading
                ) {
                    Text(formatAppUpdateButtonLabel(appUpdateState))
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))
            }
        }

        if (dbInfo != null) {
            item {
                Text(
                    text = "Données",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Text(
                    text = formatDbInfoSummary(dbInfo),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
                HorizontalDivider(modifier = Modifier.padding(bottom = 16.dp))
            }
        }

        item {
            val label = formatUpdateStateLabel(dataUpdateState)
            val onClick = when (dataUpdateState) {
                is DataUpdateState.UpdateAvailable -> onApplyUpdate
                is DataUpdateState.Checking, is DataUpdateState.Downloading,
                is DataUpdateState.Verifying, is DataUpdateState.Replacing -> ({})
                else -> onCheckForUpdate
            }
            val enabled = dataUpdateState !is DataUpdateState.Checking &&
                dataUpdateState !is DataUpdateState.Downloading &&
                dataUpdateState !is DataUpdateState.Verifying &&
                dataUpdateState !is DataUpdateState.Replacing
            Button(onClick = onClick, enabled = enabled) {
                Text(label)
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))
        }

        if (cleEcouteState != null) {
            item {
                CleEcouteSection(
                    state = cleEcouteState,
                    onEnregistrer = onEnregistrerCleEcoute,
                    onOublier = onOublierCleEcoute,
                    onAnnulerSaisie = onAnnulerSaisieCleEcoute,
                    onScanner = onScannerCleEcoute
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))
            }
        }

        if (sections.isNotEmpty()) {
            item {
                Text(
                    text = "Historique",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
            sections.forEach { section ->
                item(key = "section-${section.versionName}") {
                    ContenuVersionHeader(section)
                }
                items(section.commits, key = { it.hash }) { entry ->
                    HistoriqueRow(entry)
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun ContenuVersionHeader(section: ContenuVersion) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = formatContenuVersionHeader(section),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        if (section.installed) {
            Text(
                text = "installée",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .background(
                        MaterialTheme.colorScheme.primaryContainer,
                        RoundedCornerShape(50)
                    )
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun HistoriqueRow(entry: HistoriqueCommit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = entry.hash,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.alignByBaseline()
        )
        Text(
            text = entry.message,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier
                .weight(1f)
                .alignByBaseline()
        )
        Text(
            text = entry.date,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.alignByBaseline()
        )
    }
}
