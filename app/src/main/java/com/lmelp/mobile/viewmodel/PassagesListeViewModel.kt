package com.lmelp.mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.data.repository.PassagesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Passages des livres affichés par une liste (Palmarès, OnKindle, Recommandations, Auteur),
 * pour leurs ronds ▶ (issue #214). Un exemplaire par écran : l'écran dit quels livres il montre.
 */
class PassagesListeViewModel(private val repository: PassagesRepository) : ViewModel() {

    private val _passages = MutableStateFlow<Map<String, List<PassageEcoute>>>(emptyMap())
    val passages: StateFlow<Map<String, List<PassageEcoute>>> = _passages.asStateFlow()

    private var livresCharges: Set<String>? = null
    private var chargement: Job? = null

    /** Recharge seulement si la liste de livres a changé (filtre, tri, mode). */
    fun charger(livreIds: Collection<String>) {
        val ids = livreIds.toSet()
        if (ids == livresCharges) return
        livresCharges = ids
        chargement?.cancel()
        chargement = viewModelScope.launch {
            // Pas de rond plutôt qu'un plantage : la liste reste utilisable sans écoute (issue #214)
            _passages.value = try {
                repository.passagesParLivre(ids)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                livresCharges = null // un prochain affichage de la liste réessaiera
                emptyMap()
            }
        }
    }

    class Factory(private val repository: PassagesRepository) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            @Suppress("UNCHECKED_CAST")
            return PassagesListeViewModel(repository) as T
        }
    }
}
