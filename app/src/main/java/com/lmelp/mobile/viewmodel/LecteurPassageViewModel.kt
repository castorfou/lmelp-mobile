package com.lmelp.mobile.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lmelp.mobile.data.ecoute.CleEcoute
import com.lmelp.mobile.data.ecoute.ErreurEcoute
import com.lmelp.mobile.data.ecoute.EvenementLecteur
import com.lmelp.mobile.data.ecoute.LecteurAudio
import com.lmelp.mobile.data.ecoute.MESSAGE_SANS_CLE
import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.data.ecoute.SAUT_LECTURE_MS
import com.lmelp.mobile.data.ecoute.SautPassage
import com.lmelp.mobile.data.ecoute.passageSuivant
import com.lmelp.mobile.data.ecoute.passageSuivantDuLivre
import com.lmelp.mobile.data.ecoute.requetePassage
import com.lmelp.mobile.data.ecoute.sautDansPassage
import com.lmelp.mobile.data.remote.DEFAULT_RETRY_DELAYS_MS
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface EtatLecture {
    data object Chargement : EtatLecture
    data object Lecture : EtatLecture
    data object Pause : EtatLecture
    data object Termine : EtatLecture
    data class Erreur(val message: String) : EtatLecture
}

/**
 * État du lecteur fixé en bas d'écran (issue #199). [passage] null : lecteur caché.
 * Le Passage courant et la position servent aussi au Passage suivant (#200) et au signalement (#202).
 */
data class LecteurUiState(
    val passage: PassageEcoute? = null,
    val etat: EtatLecture = EtatLecture.Chargement,
    /** Position dans le Passage (0 = `debut_ms`). */
    val positionMs: Long = 0,
    /** Une clé d'écoute est enregistrée : les ronds ▶ des fiches s'affichent. */
    val cleConfiguree: Boolean = false,
    /** Passage proposé à la fin du Passage courant (issue #200), null s'il n'y en a pas. */
    val suivant: PassageEcoute? = null
)

/** Reculer / avancer de 10 s (issue #208) : en lecture comme en pause, pas pendant le chargement, en erreur ni à la fin. */
fun sautsActifs(etat: EtatLecture): Boolean = etat == EtatLecture.Lecture || etat == EtatLecture.Pause

private const val INTERVALLE_POSITION_MS = 500L

/**
 * Lecteur de Passage (issue #199), partagé à l'échelle de l'activité pour survivre à la
 * navigation entre écrans. Seul ce ViewModel parle au [LecteurAudio].
 */
class LecteurPassageViewModel(
    private val lecteur: LecteurAudio,
    cleEcoute: Flow<CleEcoute?>,
    /** Attentes avant de réessayer après un 429 (débit dépassé chez lmelp-streaming). */
    private val delaisReessaiMs: List<Long> = DEFAULT_RETRY_DELAYS_MS
) : ViewModel() {

    private val _uiState = MutableStateFlow(LecteurUiState())
    val uiState: StateFlow<LecteurUiState> = _uiState.asStateFlow()

    private var cle: CleEcoute? = null
    private var reessaisFaits = 0
    private var suiviPosition: Job? = null
    private var reessai: Job? = null
    /**
     * Règle du Passage suivant, fixée par la façon dont l'écoute a été lancée : celui de
     * l'émission (#200) ou celui du livre (#214). Un Passage seul n'en propose pas.
     */
    private var regleSuivant: (PassageEcoute) -> PassageEcoute? = { null }

    init {
        lecteur.definirEcouteur(::onEvenement)
        viewModelScope.launch {
            cleEcoute.collect { nouvelle ->
                cle = nouvelle
                _uiState.update { it.copy(cleConfiguree = nouvelle != null) }
            }
        }
    }

    /**
     * [passagesEmission] : les Passages écoutables de l'émission (fiche émission), pour proposer
     * le suivant à la fin (issue #200). Vide depuis la fiche livre : pas de suivant.
     */
    fun ecouter(passage: PassageEcoute, passagesEmission: List<PassageEcoute> = emptyList()) {
        regleSuivant = { passageSuivant(passagesEmission, it) }
        jouer(passage)
    }

    /**
     * Rond d'un livre dans une liste (issue #214) : joue le premier de ses [passages] et propose
     * les autres à la suite, d'une émission à l'autre. Liste vide : rien ne se passe.
     */
    fun ecouterLivre(passages: List<PassageEcoute>) {
        val premier = passages.firstOrNull() ?: return
        regleSuivant = { passageSuivantDuLivre(passages, it) }
        jouer(premier)
    }

    /** Bouton « Suivant : <titre> » : pas d'enchaînement automatique, l'auditeur choisit. */
    fun ecouterSuivant() {
        val suivant = _uiState.value.suivant ?: return
        jouer(suivant)
    }

    private fun jouer(passage: PassageEcoute) {
        _uiState.update {
            it.copy(passage = passage, positionMs = 0, suivant = regleSuivant(passage))
        }
        lancer(passage, 0)
    }

    /** Bouton lecture/pause : relance aussi après une erreur ou la fin du Passage. */
    fun basculerLecture() {
        val etat = _uiState.value
        val passage = etat.passage ?: return
        when (etat.etat) {
            EtatLecture.Lecture -> lecteur.pause()
            EtatLecture.Pause -> lecteur.reprendre()
            EtatLecture.Termine -> {
                _uiState.update { it.copy(positionMs = 0) }
                lancer(passage, 0)
            }
            is EtatLecture.Erreur -> lancer(passage, etat.positionMs)
            EtatLecture.Chargement -> Unit
        }
    }

    /** Recul de 10 s (issue #208), jamais avant le début du Passage. */
    fun reculer() = sauter(-SAUT_LECTURE_MS)

    /** Avance de 10 s (issue #208) ; au-delà de la fin, le Passage est terminé. */
    fun avancer() = sauter(SAUT_LECTURE_MS)

    private fun sauter(deltaMs: Long) {
        val etat = _uiState.value
        val passage = etat.passage ?: return
        if (!sautsActifs(etat.etat)) return
        when (val saut = sautDansPassage(lecteur.positionMs, deltaMs, passage.dureeMs)) {
            is SautPassage.Position -> {
                lecteur.allerA(saut.positionMs)
                _uiState.update { it.copy(positionMs = saut.positionMs) }
            }
            SautPassage.Fin -> {
                // Même état que la fin normale ; le lecteur, amené en fin de clip, la confirmera.
                lecteur.allerA(passage.dureeMs)
                onEvenement(EvenementLecteur.Termine)
            }
        }
    }

    fun fermer() {
        lecteur.arreter()
        cacherLecteur()
    }

    /** Lecteur caché : par le bouton de l'appli ou par « Fermer » de la notification (#201). */
    private fun cacherLecteur() {
        reessai?.cancel()
        arreterSuivi()
        regleSuivant = { null }
        _uiState.update { LecteurUiState(cleConfiguree = it.cleConfiguree) }
    }

    private fun lancer(passage: PassageEcoute, positionMs: Long) {
        reessai?.cancel()
        reessaisFaits = 0
        val cleActuelle = cle
        if (cleActuelle == null) {
            _uiState.update { it.copy(etat = EtatLecture.Erreur(MESSAGE_SANS_CLE)) }
            return
        }
        _uiState.update { it.copy(etat = EtatLecture.Chargement) }
        lecteur.lire(requetePassage(passage, cleActuelle), positionMs)
    }

    private fun onEvenement(evenement: EvenementLecteur) {
        if (_uiState.value.passage == null) return
        when (evenement) {
            EvenementLecteur.EnLecture -> {
                _uiState.update { it.copy(etat = EtatLecture.Lecture) }
                suivrePosition()
            }
            EvenementLecteur.EnPause -> {
                arreterSuivi()
                _uiState.update { it.copy(etat = EtatLecture.Pause, positionMs = lecteur.positionMs) }
            }
            EvenementLecteur.Chargement -> _uiState.update { it.copy(etat = EtatLecture.Chargement) }
            EvenementLecteur.Termine -> {
                arreterSuivi()
                _uiState.update { it.copy(etat = EtatLecture.Termine, positionMs = it.passage?.dureeMs ?: 0) }
            }
            is EvenementLecteur.Erreur -> onErreur(evenement.erreur)
            EvenementLecteur.Ferme -> cacherLecteur()
        }
    }

    private fun onErreur(erreur: ErreurEcoute) {
        arreterSuivi()
        val position = lecteur.positionMs
        val attente = delaisReessaiMs.getOrNull(reessaisFaits)
        val passage = _uiState.value.passage
        if (erreur == ErreurEcoute.DebitDepasse && attente != null && passage != null) {
            // Clé vérifiée avant de passer en Chargement : sinon le lecteur resterait bloqué.
            val cleActuelle = cle
            if (cleActuelle == null) {
                _uiState.update { it.copy(etat = EtatLecture.Erreur(MESSAGE_SANS_CLE), positionMs = position) }
                return
            }
            reessaisFaits++
            _uiState.update { it.copy(etat = EtatLecture.Chargement, positionMs = position) }
            reessai = viewModelScope.launch {
                delay(attente)
                lecteur.lire(requetePassage(passage, cleActuelle), position)
            }
            return
        }
        _uiState.update { it.copy(etat = EtatLecture.Erreur(erreur.message), positionMs = position) }
    }

    private fun suivrePosition() {
        if (suiviPosition?.isActive == true) return
        suiviPosition = viewModelScope.launch {
            while (isActive) {
                delay(INTERVALLE_POSITION_MS)
                _uiState.update { it.copy(positionMs = lecteur.positionMs) }
            }
        }
    }

    private fun arreterSuivi() {
        suiviPosition?.cancel()
        suiviPosition = null
    }

    override fun onCleared() {
        lecteur.liberer()
    }

    class Factory(
        private val creerLecteur: () -> LecteurAudio,
        private val cleEcoute: Flow<CleEcoute?>
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            LecteurPassageViewModel(creerLecteur(), cleEcoute) as T
    }
}
