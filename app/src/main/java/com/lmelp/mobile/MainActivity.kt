package com.lmelp.mobile

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.lmelp.mobile.ui.about.CleEcouteDialogs
import com.lmelp.mobile.ui.theme.LmelpTheme
import com.lmelp.mobile.data.ecoute.GmsScannerQrCode
import com.lmelp.mobile.player.MediaControllerLecteurAudio
import com.lmelp.mobile.ui.lecteur.LecteurPassageBar
import com.lmelp.mobile.viewmodel.CleEcouteViewModel
import com.lmelp.mobile.viewmodel.LecteurPassageViewModel
import com.lmelp.mobile.viewmodel.SignalementViewModel
import com.lmelp.mobile.ui.lecteur.SignalementAbandonDialog
import com.lmelp.mobile.ui.lecteur.SignalementDialog

class MainActivity : ComponentActivity() {

    /** Partagé entre le lien lmelp://ecoute reçu ici et l'écran À propos (issue #198). */
    private val cleEcouteViewModel: CleEcouteViewModel by viewModels {
        CleEcouteViewModel.Factory(
            storage = (application as LmelpApp).userPreferencesRepository,
            // Contexte applicatif : le ViewModel survit à l'activité (issue #209)
            scanner = GmsScannerQrCode(applicationContext)
        )
    }

    /** Lecteur de Passage fixé en bas d'écran, qui survit à la navigation (issue #199). */
    private val lecteurViewModel: LecteurPassageViewModel by viewModels {
        val app = application as LmelpApp
        LecteurPassageViewModel.Factory(
            creerLecteur = { MediaControllerLecteurAudio(app) },
            cleEcoute = app.userPreferencesRepository.cleEcoute
        )
    }

    /** Signalement d'un Passage mal découpé (issue #202), mis en file sans réseau (issue #203). */
    private val signalementViewModel: SignalementViewModel by viewModels {
        val app = application as LmelpApp
        SignalementViewModel.Factory(
            envoi = app.fileSignalements,
            cleEcoute = app.userPreferencesRepository.cleEcoute,
            prendreMessageAbandon = { app.fileSignalements.prendreMessageAbandon() }
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as LmelpApp
        // Pas à la recréation (rotation) : le lien a déjà été traité
        if (savedInstanceState == null) traiterLien(intent)

        setContent {
            LmelpTheme {
                val navController = rememberNavController()
                val navBackStack by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStack?.destination?.route
                var swipeDirection by remember { mutableStateOf(0) }
                val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

                // Ordre circulaire pour la navigation par swipe (inclut Home)
                val swipeRoutes = bottomNavItems.map { it.route }

                // La bottom nav s'affiche partout sauf sur la HomeScreen
                val routesWithoutBottomNav = setOf(Routes.HOME)

                val swipeThresholdPx = with(LocalDensity.current) { 80.dp.toPx() }

                val cleEcouteState by cleEcouteViewModel.uiState.collectAsStateWithLifecycle()
                val lecteurState by lecteurViewModel.uiState.collectAsStateWithLifecycle()
                val signalementState by signalementViewModel.uiState.collectAsStateWithLifecycle()
                SignalementDialog(
                    state = signalementState,
                    onChoisirMotif = signalementViewModel::choisirMotif,
                    onModifierCommentaire = signalementViewModel::modifierCommentaire,
                    onEnvoyer = signalementViewModel::envoyer,
                    onFermer = signalementViewModel::fermer
                )
                val messageAbandon by signalementViewModel.messageAbandon.collectAsStateWithLifecycle()
                SignalementAbandonDialog(
                    message = messageAbandon,
                    onFermer = signalementViewModel::fermerMessageAbandon
                )
                CleEcouteDialogs(
                    state = cleEcouteState,
                    onConfirmer = cleEcouteViewModel::confirmerLien,
                    onRefuser = cleEcouteViewModel::refuserLien,
                    onFermerErreur = cleEcouteViewModel::fermerErreurLien
                )

                fun navigateBySwipe(direction: Int) {
                    val currentIndex = swipeRoutes.indexOf(currentRoute)
                    if (currentIndex == -1) return
                    swipeDirection = direction
                    val targetIndex = (currentIndex - direction + swipeRoutes.size) % swipeRoutes.size
                    val targetRoute = swipeRoutes[targetIndex]
                    if (targetRoute == Routes.HOME) {
                        navController.navigate(Routes.HOME) {
                            popUpTo(Routes.HOME) { inclusive = true }
                        }
                    } else {
                        navController.navigate(targetRoute) {
                            popUpTo(Routes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                }

                Scaffold(
                    contentWindowInsets = WindowInsets(0),
                    bottomBar = {
                        val avecBarreNavigation = currentRoute != null && currentRoute !in routesWithoutBottomNav
                        Column {
                            if (lecteurState.passage != null) {
                                LecteurPassageBar(
                                    state = lecteurState,
                                    onBasculerLecture = lecteurViewModel::basculerLecture,
                                    onFermer = lecteurViewModel::fermer,
                                    onEcouterSuivant = lecteurViewModel::ecouterSuivant,
                                    onReculer = lecteurViewModel::reculer,
                                    onAvancer = lecteurViewModel::avancer,
                                    onSignaler = {
                                        lecteurState.passage?.let { signalementViewModel.ouvrir(it, lecteurState.positionMs) }
                                    },
                                    // Sans barre de navigation (accueil), le lecteur évite lui-même la barre système
                                    modifier = if (avecBarreNavigation) Modifier else Modifier.navigationBarsPadding()
                                )
                            }
                            if (avecBarreNavigation) {
                                LmelpBottomBar(
                                    currentRoute = currentRoute,
                                    showLabels = shouldShowLabel(isLandscape),
                                    onItemClick = { route ->
                                        if (route == Routes.HOME) {
                                            navController.navigate(Routes.HOME) {
                                                popUpTo(Routes.HOME) { inclusive = true }
                                            }
                                        } else {
                                            navController.navigate(route) {
                                                popUpTo(Routes.HOME) { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    LmelpNavHost(
                        navController = navController,
                        app = app,
                        cleEcouteViewModel = cleEcouteViewModel,
                        lecteurViewModel = lecteurViewModel,
                        swipeDirection = swipeDirection,
                        modifier = Modifier
                            .padding(innerPadding)
                            .pointerInput(currentRoute) {
                                if (currentRoute == Routes.HOME) return@pointerInput
                                var totalDragX = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { totalDragX = 0f },
                                    onHorizontalDrag = { change, dragAmount ->
                                        change.consume()
                                        totalDragX += dragAmount
                                    },
                                    onDragEnd = {
                                        when {
                                            totalDragX < -swipeThresholdPx -> navigateBySwipe(-1)
                                            totalDragX > swipeThresholdPx -> navigateBySwipe(+1)
                                        }
                                        totalDragX = 0f
                                    },
                                    onDragCancel = { totalDragX = 0f }
                                )
                            }
                    )
                }
            }
        }
    }

    /** Application déjà ouverte au premier plan (singleTop) : le lien arrive ici. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        traiterLien(intent)
    }

    private fun traiterLien(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        // Rouverte depuis les applis récentes : Android redonne le lien d'origine, déjà traité
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.dataString?.let(cleEcouteViewModel::onLienRecu)
    }
}
