package com.lmelp.mobile

import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.lmelp.mobile.data.update.ApkInstaller
import com.lmelp.mobile.data.update.ProcessRestarter
import com.lmelp.mobile.ui.about.AboutScreen
import com.lmelp.mobile.ui.auteurs.AuteurDetailScreen
import com.lmelp.mobile.ui.critiques.CritiqueDetailScreen
import com.lmelp.mobile.ui.critiques.CritiquesScreen
import com.lmelp.mobile.ui.emissions.EmissionDetailScreen
import com.lmelp.mobile.ui.emissions.EmissionsScreen
import com.lmelp.mobile.ui.emissions.LivreDetailScreen
import com.lmelp.mobile.ui.home.HomeScreen
import com.lmelp.mobile.ui.onkindle.OnKindleScreen
import com.lmelp.mobile.ui.palmares.PalmaresScreen
import com.lmelp.mobile.ui.recommendations.RecommendationsScreen
import com.lmelp.mobile.ui.search.SearchScreen
import com.lmelp.mobile.viewmodel.CleEcouteViewModel
import com.lmelp.mobile.viewmodel.LecteurPassageViewModel
import com.lmelp.mobile.data.ecoute.PassageEcoute
import com.lmelp.mobile.ui.lecteur.EcouteListe
import com.lmelp.mobile.ui.lecteur.toucherRondEmissionLivre
import com.lmelp.mobile.ui.lecteur.toucherRondLivre

object Routes {
    const val HOME = "home"
    const val ABOUT = "about"
    const val EMISSIONS = "emissions"
    const val EMISSION_DETAIL = "emission/{emissionId}"
    const val LIVRE_DETAIL = "livre/{livreId}"
    const val AUTEUR_DETAIL = "auteur/{auteurId}"
    const val PALMARES = "palmares"
    const val CRITIQUES = "critiques"
    const val CRITIQUE_DETAIL = "critique/{critiqueId}"
    const val SEARCH = "search"
    const val RECOMMENDATIONS = "recommendations"
    const val ONKINDLE = "onkindle"

    fun emissionDetail(emissionId: String) = "emission/$emissionId"
    fun livreDetail(livreId: String) = "livre/$livreId"
    fun auteurDetail(auteurId: String) = "auteur/$auteurId"
    fun critiqueDetail(critiqueId: String) = "critique/$critiqueId"
}

@Composable
fun LmelpNavHost(
    navController: NavHostController,
    app: LmelpApp,
    cleEcouteViewModel: CleEcouteViewModel,
    lecteurViewModel: LecteurPassageViewModel,
    swipeDirection: Int = 0,
    modifier: Modifier = Modifier
) {
    // Sans clé d'écoute, pas de rond ▶ sur les fiches (issue #199)
    val lecteurState by lecteurViewModel.uiState.collectAsStateWithLifecycle()
    val cleConfiguree = lecteurState.cleConfiguree
    // Tap sur un rond (un livre dans une émission, un ou deux Passages, issue #217) : pause/reprise
    // si un de ces Passages est dans le lecteur, sinon lancement (issue #210). L'état est lu au
    // moment du tap, pas à la composition.
    fun toucherRondDuLecteur(passages: List<PassageEcoute>, ecouter: (List<PassageEcoute>) -> Unit) =
        toucherRondEmissionLivre(passages, lecteurViewModel.uiState.value, ecouter, lecteurViewModel::basculerLecture)
    // Fiche livre : les Passages du livre dans l'émission s'enchaînent sans pause (issue #217)
    val onEcouterPassage: ((List<PassageEcoute>) -> Unit)? =
        if (cleConfiguree) { passages -> toucherRondDuLecteur(passages, lecteurViewModel::ecouterEmissionDuLivre) } else null
    // Fiche émission : le rond lance le premier Passage du livre, les Passages de l'émission servent
    // à proposer le suivant (issues #200 et #217)
    val onEcouterPassageEmission: ((List<PassageEcoute>, List<PassageEcoute>) -> Unit)? =
        if (cleConfiguree) {
            { passages, passagesEmission ->
                toucherRondDuLecteur(passages) { lecteurViewModel.ecouter(it.first(), passagesEmission) }
            }
        } else null
    // Ronds des listes (Palmarès, OnKindle, Recommandations, Auteur, issue #214) : tous les Passages
    // du livre à la suite. Reconstruit seulement quand le Passage ou l'état change, pas à chaque tick.
    val ecouteListe = remember(cleConfiguree, lecteurState.passage, lecteurState.etat) {
        EcouteListe(
            repository = app.passagesRepository,
            cleConfiguree = cleConfiguree,
            lecteur = lecteurState.copy(positionMs = 0)
        ) { passages ->
            toucherRondLivre(
                passages, lecteurViewModel.uiState.value,
                lecteurViewModel::ecouterLivre, lecteurViewModel::basculerLecture
            )
        }
    }
    val slideEnter = { slideInHorizontally { if (swipeDirection <= 0) it else -it } }
    val slideExit = { slideOutHorizontally { if (swipeDirection <= 0) -it else it } }

    NavHost(navController = navController, startDestination = Routes.HOME, modifier = modifier) {

        composable(
            Routes.HOME,
            enterTransition = { slideEnter() },
            exitTransition = { slideExit() }
        ) {
            HomeScreen(
                repository = app.homeRepository,
                onNavigate = { route -> navController.navigate(route) },
                onSettingsClick = { navController.navigate(Routes.ABOUT) },
                dataUpdateRepository = app.dataUpdateRepository,
                appUpdateRepository = app.appUpdateRepository
            )
        }

        composable(Routes.ABOUT) {
            AboutScreen(
                repository = app.metadataRepository,
                dataUpdateRepository = app.dataUpdateRepository,
                targetDbFile = app.getDatabasePath("lmelp.db"),
                tempDir = app.cacheDir,
                onRestartRequired = { ProcessRestarter.closeApp() },
                appUpdateRepository = app.appUpdateRepository,
                installApk = { apk -> ApkInstaller.install(app, apk) },
                cleEcouteViewModel = cleEcouteViewModel
            )
        }

        composable(
            Routes.EMISSIONS,
            enterTransition = { slideEnter() },
            exitTransition = { slideExit() }
        ) {
            EmissionsScreen(
                repository = app.emissionsRepository,
                onEmissionClick = { navController.navigate(Routes.emissionDetail(it)) }
            )
        }

        composable(
            route = Routes.EMISSION_DETAIL,
            arguments = listOf(navArgument("emissionId") { type = NavType.StringType })
        ) { backStack ->
            val emissionId = backStack.arguments?.getString("emissionId") ?: return@composable
            EmissionDetailScreen(
                emissionId = emissionId,
                repository = app.emissionsRepository,
                onLivreClick = { navController.navigate(Routes.livreDetail(it)) },
                onBack = { navController.popBackStack() },
                onEcouterPassage = onEcouterPassageEmission,
                lecteur = lecteurState
            )
        }

        composable(
            route = Routes.LIVRE_DETAIL,
            arguments = listOf(navArgument("livreId") { type = NavType.StringType })
        ) { backStack ->
            val livreId = backStack.arguments?.getString("livreId") ?: return@composable
            LivreDetailScreen(
                livreId = livreId,
                repository = app.livresRepository,
                onBack = { navController.popBackStack() },
                onEmissionClick = { navController.navigate(Routes.emissionDetail(it)) },
                onAuteurClick = { navController.navigate(Routes.auteurDetail(it)) },
                onCritiqueClick = { navController.navigate(Routes.critiqueDetail(it)) },
                onEcouterPassage = onEcouterPassage,
                lecteur = lecteurState
            )
        }

        composable(
            route = Routes.AUTEUR_DETAIL,
            arguments = listOf(navArgument("auteurId") { type = NavType.StringType })
        ) { backStack ->
            val auteurId = backStack.arguments?.getString("auteurId") ?: return@composable
            AuteurDetailScreen(
                auteurId = auteurId,
                repository = app.auteursRepository,
                ecoute = ecouteListe,
                onBack = { navController.popBackStack() },
                onLivreClick = { navController.navigate(Routes.livreDetail(it)) }
            )
        }

        composable(
            Routes.PALMARES,
            enterTransition = { slideEnter() },
            exitTransition = { slideExit() }
        ) {
            PalmaresScreen(
                repository = app.palmaresRepository,
                userPrefsRepository = app.userPreferencesRepository,
                ecoute = ecouteListe,
                onLivreClick = { navController.navigate(Routes.livreDetail(it)) }
            )
        }

        composable(Routes.CRITIQUES) {
            CritiquesScreen(
                repository = app.critiquesRepository,
                onCritiqueClick = { navController.navigate(Routes.critiqueDetail(it)) }
            )
        }

        composable(
            route = Routes.CRITIQUE_DETAIL,
            arguments = listOf(navArgument("critiqueId") { type = NavType.StringType })
        ) { backStack ->
            val critiqueId = backStack.arguments?.getString("critiqueId") ?: return@composable
            CritiqueDetailScreen(
                critiqueId = critiqueId,
                repository = app.critiquesRepository,
                onBack = { navController.popBackStack() },
                onLivreClick = { navController.navigate(Routes.livreDetail(it)) }
            )
        }

        composable(Routes.ONKINDLE) {
            OnKindleScreen(
                repository = app.onKindleRepository,
                userPrefsRepository = app.userPreferencesRepository,
                ecoute = ecouteListe,
                onLivreClick = { navController.navigate(Routes.livreDetail(it)) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            Routes.SEARCH,
            enterTransition = { slideEnter() },
            exitTransition = { slideExit() }
        ) {
            SearchScreen(
                repository = app.searchRepository,
                onResultClick = { type, id ->
                    when (type) {
                        "livre" -> navController.navigate(Routes.livreDetail(id))
                        "emission" -> navController.navigate(Routes.emissionDetail(id))
                        "auteur" -> navController.navigate(Routes.auteurDetail(id))
                        "critique" -> navController.navigate(Routes.critiqueDetail(id))
                        else -> {}
                    }
                }
            )
        }

        composable(
            Routes.RECOMMENDATIONS,
            enterTransition = { slideEnter() },
            exitTransition = { slideExit() }
        ) {
            RecommendationsScreen(
                repository = app.recommendationsRepository,
                ecoute = ecouteListe,
                onLivreClick = { navController.navigate(Routes.livreDetail(it)) }
            )
        }
    }
}
