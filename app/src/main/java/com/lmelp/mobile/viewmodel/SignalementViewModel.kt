package com.lmelp.mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lmelp.mobile.data.ecoute.COMMENTAIRE_SIGNALEMENT_MAX
import com.lmelp.mobile.data.ecoute.CleEcoute
import com.lmelp.mobile.data.ecoute.MotifSignalement
import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.data.ecoute.ResultatSignalement
import com.lmelp.mobile.data.ecoute.SignalementApi
import com.lmelp.mobile.data.ecoute.signalement
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Dialogue « Signaler » du lecteur (issue #202). [passage] null : dialogue fermé.
 * [positionMs] est figée à l'ouverture : c'est l'instant que l'auditeur signale.
 */
data class SignalementUiState(
    val passage: PassageEcoute? = null,
    val positionMs: Long = 0,
    val motif: MotifSignalement? = null,
    val commentaire: String = "",
    val envoiEnCours: Boolean = false,
    val resultat: ResultatSignalement? = null
) {
    /** Un motif est choisi, rien en cours, et pas déjà de réponse définitive (pas de doublon). */
    val peutEnvoyer: Boolean
        get() = motif != null && !envoiEnCours && (resultat == null || resultat is ResultatSignalement.AReessayer)
}

/**
 * Signalement d'un Passage mal découpé depuis le lecteur (issue #202). [envoi] est la file
 * d'envoi (#203) en usage réel : sans réseau, le résultat est [ResultatSignalement.EnFile].
 * [prendreMessageAbandon] donne, une fois, le message des signalements en file abandonnés
 * depuis la dernière ouverture (400, 403, 404 au renvoi).
 */
class SignalementViewModel(
    private val envoi: SignalementApi,
    cleEcoute: Flow<CleEcoute?>,
    prendreMessageAbandon: suspend () -> String? = { null }
) : ViewModel() {

    private val _uiState = MutableStateFlow(SignalementUiState())
    val uiState: StateFlow<SignalementUiState> = _uiState.asStateFlow()

    private val _messageAbandon = MutableStateFlow<String?>(null)
    val messageAbandon: StateFlow<String?> = _messageAbandon.asStateFlow()

    private var cle: CleEcoute? = null

    init {
        viewModelScope.launch { cleEcoute.collect { cle = it } }
        viewModelScope.launch { _messageAbandon.value = prendreMessageAbandon() }
    }

    fun fermerMessageAbandon() {
        _messageAbandon.value = null
    }

    /** [positionMs] : position dans le Passage (0 = `debut_ms`) au moment du clic. */
    fun ouvrir(passage: PassageEcoute, positionMs: Long) {
        _uiState.value = SignalementUiState(passage = passage, positionMs = positionMs)
    }

    fun choisirMotif(motif: MotifSignalement) = _uiState.update { it.copy(motif = motif) }

    fun modifierCommentaire(commentaire: String) =
        _uiState.update { it.copy(commentaire = commentaire.take(COMMENTAIRE_SIGNALEMENT_MAX)) }

    fun envoyer() {
        val etat = _uiState.value
        if (!etat.peutEnvoyer) return
        val passage = etat.passage ?: return
        val motif = etat.motif ?: return
        val cleActuelle = cle
        if (cleActuelle == null) {
            _uiState.update { it.copy(resultat = ResultatSignalement.SansCle) }
            return
        }
        _uiState.update { it.copy(envoiEnCours = true, resultat = null) }
        viewModelScope.launch {
            val resultat = envoi.envoyer(signalement(passage, etat.positionMs, motif, etat.commentaire), cleActuelle)
            _uiState.update { it.copy(envoiEnCours = false, resultat = resultat) }
        }
    }

    fun fermer() {
        _uiState.value = SignalementUiState()
    }

    class Factory(
        private val envoi: SignalementApi,
        private val cleEcoute: Flow<CleEcoute?>,
        private val prendreMessageAbandon: suspend () -> String? = { null }
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SignalementViewModel(envoi, cleEcoute, prendreMessageAbandon) as T
    }
}
