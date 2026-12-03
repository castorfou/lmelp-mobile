package com.lmelp.mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lmelp.mobile.data.ecoute.CleEcoute
import com.lmelp.mobile.data.ecoute.CleEcouteStorage
import com.lmelp.mobile.data.ecoute.CleEcouteValidation
import com.lmelp.mobile.data.ecoute.ResultatScan
import com.lmelp.mobile.data.ecoute.ScannerQrCode
import com.lmelp.mobile.data.ecoute.parseLienEcoute
import com.lmelp.mobile.data.ecoute.validerCleEcoute
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CleEcouteUiState(
    val cleEnregistree: CleEcoute? = null,
    /** Clé lue dans un lien lmelp://ecoute, en attente de confirmation par l'auditeur. */
    val lienAConfirmer: CleEcoute? = null,
    val erreurLien: String? = null,
    val erreurSaisie: String? = null
)

const val QR_CODE_ETRANGER = "Ce QR code n'est pas celui de la page « Configuration mobile » de lmelp."
const val SCANNER_INDISPONIBLE = "Le scanner de QR code n'est pas disponible sur ce téléphone " +
    "(services Google Play). Saisissez l'adresse et la clé à la main."

/**
 * Clé d'écoute (issue #198) : lien du QR code reçu par MainActivity, scan du QR code
 * dans l'appli (issue #209), saisie manuelle et oubli depuis l'écran À propos.
 * Partagé à l'échelle de l'activité.
 */
class CleEcouteViewModel(private val storage: CleEcouteStorage) : ViewModel() {

    private val _uiState = MutableStateFlow(CleEcouteUiState())
    val uiState: StateFlow<CleEcouteUiState> = _uiState.asStateFlow()

    private var scanEnCours: Job? = null

    init {
        viewModelScope.launch {
            storage.cleEcoute.collect { cle -> _uiState.update { it.copy(cleEnregistree = cle) } }
        }
    }

    /** Lien reçu par l'activité. Un lien qui n'est pas une clé d'écoute est ignoré. */
    fun onLienRecu(lien: String) {
        afficherValidation(parseLienEcoute(lien) ?: return)
    }

    /**
     * Scan du QR code dans l'appli (issue #209) : même confirmation que le lien reçu.
     * Contrairement au lien, un QR code étranger est signalé ; une annulation ne change rien.
     * [scanner] est fourni par l'écran au moment du tap : le ViewModel ne garde pas l'activité.
     * Un tap pendant un scan en cours (double tap) est ignoré.
     */
    fun scannerQrCode(scanner: ScannerQrCode) {
        if (scanEnCours?.isActive == true) return
        scanEnCours = viewModelScope.launch {
            when (val scan = scanner.scanner()) {
                is ResultatScan.Lu -> afficherValidation(parseLienEcoute(scan.texte.trim()))
                ResultatScan.Annule -> Unit
                ResultatScan.Indisponible -> afficherErreurLien(SCANNER_INDISPONIBLE)
            }
        }
    }

    private fun afficherValidation(resultat: CleEcouteValidation?) {
        when (resultat) {
            is CleEcouteValidation.Valide ->
                _uiState.update { it.copy(lienAConfirmer = resultat.cleEcoute, erreurLien = null) }
            is CleEcouteValidation.Invalide -> afficherErreurLien(resultat.message)
            null -> afficherErreurLien(QR_CODE_ETRANGER)
        }
    }

    private fun afficherErreurLien(message: String) =
        _uiState.update { it.copy(lienAConfirmer = null, erreurLien = message) }

    fun confirmerLien() {
        val cle = _uiState.value.lienAConfirmer ?: return
        _uiState.update { it.copy(lienAConfirmer = null) }
        viewModelScope.launch { storage.enregistrerCleEcoute(cle) }
    }

    fun refuserLien() = _uiState.update { it.copy(lienAConfirmer = null) }

    fun fermerErreurLien() = _uiState.update { it.copy(erreurLien = null) }

    /** Renvoie vrai si la saisie est valide : elle est alors enregistrée. */
    fun enregistrerSaisie(base: String, cle: String): Boolean =
        when (val resultat = validerCleEcoute(base, cle)) {
            is CleEcouteValidation.Valide -> {
                _uiState.update { it.copy(erreurSaisie = null) }
                viewModelScope.launch { storage.enregistrerCleEcoute(resultat.cleEcoute) }
                true
            }
            is CleEcouteValidation.Invalide -> {
                _uiState.update { it.copy(erreurSaisie = resultat.message) }
                false
            }
        }

    fun annulerSaisie() = _uiState.update { it.copy(erreurSaisie = null) }

    fun oublier() {
        viewModelScope.launch { storage.oublierCleEcoute() }
    }

    class Factory(private val storage: CleEcouteStorage) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = CleEcouteViewModel(storage) as T
    }
}
