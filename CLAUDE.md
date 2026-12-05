# CLAUDE.md — lmelp-mobile

Guide pour Claude Code lors du développement de l'application Android **lmelp-mobile**.

## Vue d'ensemble du projet

Application Android **offline-first** pour consulter le contenu de Le Masque et la Plume.

- **Langage** : Kotlin
- **UI** : Jetpack Compose
- **Base de données** : Room (SQLite embarqué dans l'APK)
- **Architecture** : MVVM (Model-View-ViewModel)
- **Script d'export** : Python 3.11+ (MongoDB → SQLite)

## Structure du projet

```
├── app/src/main/
│   ├── assets/lmelp.db              # Base SQLite embarquée (NE PAS éditer manuellement)
│   └── java/com/lmelp/mobile/
│       ├── data/
│       │   ├── db/                  # Room Database, DAOs
│       │   ├── model/               # Entities Room + data classes
│       │   └── repository/          # Repositories (source unique de vérité)
│       ├── ui/
│       │   ├── theme/               # Couleurs, typographie, thème
│       │   ├── components/          # Composables réutilisables
│       │   ├── emissions/           # Écran Émissions
│       │   ├── palmares/            # Écran Palmarès
│       │   ├── critiques/           # Écran Critiques
│       │   ├── search/              # Écran Recherche
│       │   ├── recommendations/    # Écran Recommandations
│       │   └── auto/               # Android Auto (Car App Library)
│       ├── viewmodel/               # ViewModels par feature
│       └── MainActivity.kt
├── buildSrc/                        # Logique de build testée (AppVersion : version de l'APK depuis le tag)
├── scripts/
│   └── export_mongo_to_sqlite.py
├── docs/
│   ├── architecture.md
│   ├── dev/                         # Doc développeur (livrer_appli.md : cycle debug/release, keystore)
│   ├── user/                        # Doc utilisateur
│   └── agents/                      # Config des skills Matt Pocock (issues, labels, domaine)
├── .claude/
│   ├── commands/                    # Commandes slash personnalisées
│   ├── skills/                      # Skills (cruft-update : mise à jour du template)
│   └── settings.json                # Permissions + plugins activés (mattpocock-skills)
├── TEMPLATE_VERSION                 # Version PyFoundry du projet (mise à jour par cruft update)
└── pyproject.toml
```

## Environnement local

- **adb** : `/home/vscode/android-sdk/platform-tools/adb` (pas dans le PATH par défaut)
- **MongoDB** : port **27018** (pas 27017)
- **Calibre** : `/home/vscode/Calibre Library/metadata.db`, virtual library `guillaume`
- **venv Python** : `/tmp/venv` (hors du HOME persistant, recréé au démarrage du conteneur s'il manque) — ne jamais créer de `.venv` à la racine (hook pre-commit `no-venv-at-root`)
- **sqlite3** : disponible via le venv Python — toujours activer avant usage :
  ```bash
  source /tmp/venv/bin/activate
  sqlite3 app/src/main/assets/lmelp.db "..."
  ```

## Commandes essentielles

### Android

```bash
# Build debug APK
./gradlew assembleDebug

# Build release APK
./gradlew assembleRelease

# Installer sur device/émulateur connecté
./gradlew installDebug

# Lancer les tests
./gradlew test
./gradlew connectedAndroidTest

# Lint
./gradlew lint
```

### Chaîne de build (issue #158)

Gradle 9.9.0, AGP 9.5.1, Kotlin 2.4.21, KSP 2.3.13, Room 2.8.5, JDK 17 (versions dans `gradle/libs.versions.toml`). `tests/test_gradle_versions.py` vérifie les points suivants :

- **Kotlin intégré à AGP 9** : ne jamais réappliquer `org.jetbrains.kotlin.android`. La cible JVM se règle dans le bloc top-level `kotlin { compilerOptions { ... } }` ; `kotlinOptions` n'existe plus. Pas d'opt-out `android.builtInKotlin=false` / `android.newDsl=false`.
- **Plugin Compose = version Kotlin** (`version.ref = "kotlin"`) : c'est lui qui met KGP sur le classpath.
- ⚠️ **KSP2 exige Room ≥ 2.7** : avec Room 2.6.1, les `*Dao_Impl.java` générés ne compilent pas (`name clash ... Continuation<? super T>`).
- ⚠️ **Kotlin 2.4 refuse qu'une classe implémente sa propre interface imbriquée** (`class A : A.I`) : déclarer l'interface au niveau du fichier (cas de `PinnedReadingStorage`).
- ⚠️ **Kotlin 2.4.21 plante à la compilation (`Backend Internal error ... AddContinuationLowering`, visible seulement en build propre)** quand une lambda `suspend` littérale (`{ delay(it) }`) sert de valeur par défaut avec d'autres paramètres lambda (cas de `withRetry` + prédicat, issue #202) : la sortir dans une `private val` partagée (`defaultSleep` de `HttpRetry.kt`, points d'entrée `withRetry` / `withRetryIf`).
- ⚠️ **Pas de `ProcessBuilder` dans les scripts Gradle** : lancer un process à la configuration est déprécié (erreur en Gradle 11). Passer par `providers.exec` (helper `gitOutput` de `app/build.gradle.kts`).

### Icône de lancement (issue #141)

Icône **adaptive** (`mipmap-anydpi/ic_launcher{,_round}.xml` : fond `drawable/ic_launcher_background.xml`, calques `ic_launcher_foreground` + `ic_launcher_monochrome`) + PNG legacy, tous **générés** par `scripts/generate_launcher_icon.py` depuis `scripts/icon/source_lmelp_green.png` — ne jamais éditer les PNG `mipmap-*` à la main, modifier le script puis relancer `python scripts/generate_launcher_icon.py`. Fond bleu nuit + smartphone : l'icône doit rester distincte de celle de la PWA BO LMELP (fond rose + base de données). Dossier `mipmap-anydpi` et non `-v26` (minSdk = 26, lint `ObsoleteSdkInt`).

**APK debug ≠ APK release** (issue #160) : le build debug a l'identifiant `com.lmelp.mobile.debug` (`applicationIdSuffix`), le nom « LMELP debug » (`app/src/debug/res/values/strings.xml`) et une icône sur fond orange (`app/src/debug/res`, générée par le même script) ; il s'installe à côté de la release `com.lmelp.mobile`. `namespace` inchangé (`com.lmelp.mobile`). Toute commande `adb` de dev vise donc `com.lmelp.mobile.debug` (`deploy.sh`, `export-and-push`). ⚠️ `am start -n com.lmelp.mobile.debug/.MainActivity` échoue : le `.` se résout sur l'applicationId → écrire `com.lmelp.mobile.debug/com.lmelp.mobile.MainActivity`.

⚠️ **Après ajout/renommage d'un dossier de ressources, faire `./gradlew clean`** : le build incrémental a déjà produit un APK sans `mipmap-anydpi` (le launcher affiche alors l'icône legacy dans un disque blanc). Vérifier avec `aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk | grep application:` → `icon='res/mipmap-anydpi-v21/ic_launcher.xml'`.

### Script Python (export données)

```bash
# Installer dépendances
uv pip install -e .

# Après une modification à la main de pyproject.toml : mettre à jour uv.lock et le commiter
# (le devcontainer installe uv.lock sans le modifier, la CI vérifie qu'il est à jour)
uv lock

# ✅ Export complet MongoDB → SQLite — les paramètres sont lus depuis scripts/.env
python scripts/export_mongo_to_sqlite.py --force

# Vérifier l'intégrité de la base générée
python scripts/export_mongo_to_sqlite.py --verify app/src/main/assets/lmelp.db

# Linting Python
ruff check scripts/
ruff format scripts/
```

⚠️ **Le `ruff` du venv peut diverger de celui du hook pre-commit** : `.pre-commit-config.yaml` pingue une version précise de `ruff-pre-commit`, exécutée dans son propre environnement isolé (`~/.cache/pre-commit/`), indépendant de celui installé dans le venv de travail. Un `ruff check` lancé depuis le venv peut donc être plus permissif (ou plus strict) que ce que `git commit` appliquera réellement — en cas de doute, ou avant de committer, valider avec le binaire du hook : `~/.cache/pre-commit/repo*/py_env-python3.11/bin/ruff check ...` (ou plus simplement `pre-commit run ruff --all-files`). Voir aussi la note ci-dessous sur `extend-select` vs `select` (ruff 0.16+).

### Configuration via scripts/.env

Les paramètres d'environnement local sont stockés dans `scripts/.env` (ignoré par git).
Copier `scripts/.env.example` et adapter :

```bash
cp scripts/.env.example scripts/.env
# Éditer scripts/.env avec les valeurs locales
```

Variables disponibles :
- `LMELP_MONGO_URI` — URI MongoDB (défaut: `mongodb://localhost:27017`)
- `LMELP_OUTPUT` — chemin de sortie SQLite (défaut: `lmelp.db`)
- `LMELP_CALIBRE_DB` — chemin vers `metadata.db` de Calibre
- `LMELP_CALIBRE_VIRTUAL_LIBRARY` — tag de la virtual library Calibre (ex: `guillaume`)

### ⚠️ Règle critique : toujours avoir `LMELP_CALIBRE_DB` configuré

**Ne jamais regénérer `lmelp.db` sans Calibre configuré.**

Sans Calibre, `calibre_in_library = 0` et `calibre_lu = 0` pour tous les
livres → filtre "Lus" vide dans l'app, aucun ✓ affiché (voir issue #42).

Un test de non-régression dans `tests/test_lmelp_db_integrity.py` bloque la CI
si `lmelp.db` est commité sans données Calibre.

### Après regénération de lmelp.db

Room met en cache la base locale au premier lancement. Si la version Room n'a
pas changé, **désinstaller et réinstaller** l'app pour forcer la recopie :

```bash
adb uninstall com.lmelp.mobile.debug
./gradlew installDebug
```

⚠️ **`scripts/deploy.sh` ne suffit pas seul** : il fait `adb install -r` (mise
à jour d'une app déjà installée), qui **ne déclenche pas** la recopie de
l'asset `lmelp.db` par Room. Après une régénération de `lmelp.db` sans
changement de version Room, toujours désinstaller d'abord (voir issue #112) :

```bash
adb uninstall com.lmelp.mobile.debug
scripts/build.sh && scripts/deploy.sh
```

### Mise à jour DB sur le téléphone sans recompiler l'APK (issue #81)

Pour pousser une nouvelle base directement sur le téléphone (sans rebuild APK) :

```bash
# Pré-requis : téléphone en USB, mode Transfert de fichiers, débogage USB activé
adb -a start-server          # flag -a obligatoire : écoute sur 0.0.0.0 (pas 127.0.0.1)
docker exec lmelp-export export-and-push
```

Le container `lmelp-export` tourne en daemon avec la stack `docker-lmelp`. Il :
- Se connecte à MongoDB via le réseau `lmelp-network`
- Exporte la base avec les données Calibre
- La pousse sur le téléphone via le daemon ADB du laptop (`host-gateway:5037`)
- Redémarre l'app

Le service `lmelp-export` est défini dans le `docker-compose.yml` du repo `castorfou/docker-lmelp`.

⚠️ **`PRAGMA user_version` ≠ timestamp** : `PRAGMA user_version` est un entier **fixe** égal au numéro de schéma Room (`ROOM_VERSION` dans le script d'export, synchronisé avec `version = N` dans `LmelpDatabase.kt`) — il ne change qu'en cas de migration de schéma, pas à chaque export. Le **timestamp Unix de l'export** est stocké séparément dans la table `db_metadata` (clé `version`), avec `export_date`/`export_datetime`. Room utilise `PRAGMA user_version` pour détecter une incompatibilité de schéma (déclenchant `fallbackToDestructiveMigration()`), pas pour détecter une DB « plus récente » au sens fraîcheur des données — c'est `db_metadata.export_date`/`version` qu'il faut comparer pour ça (voir issue #102, et l'ADR [0001](docs/dev/adr/0001-separation-maj-appli-donnees.md) pour le futur mécanisme de détection de mise à jour côté app).

### Mise à jour DB sans ADB (issue #116 + #118)

Le mécanisme ADB ci-dessus (USB + laptop + build debug) devient impraticable avec la migration de `docker-lmelp` vers un NAS ([docker-lmelp#47](https://github.com/castorfou/docker-lmelp/issues/47)) — plus de laptop branché en USB en usage courant. `lmelp.db` est publié comme asset d'une **GitHub Release dédiée**, taguée `data-v{N}` où `N` est le `PRAGMA user_version`/`ROOM_VERSION` courant (repo `castorfou/lmelp-mobile`), avec un `metadata.json` à côté (date d'export, `sha256`, compteurs). L'app télécharge et remplace elle-même la base, sans dépendance ADB/USB/build debug.

⚠️ **Tag `data-v{N}` dynamique, pas `data-latest` fixe** (issue #132) : chaque app télécharge toujours le tag correspondant à son propre schéma Room local (`OkHttpGitHubReleaseApi` résout `data-v{N}` via `SqliteSchemaVersion.read()`, lecture directe du header binaire SQLite — octets 60-63, pas de dépendance `SQLiteDatabase`/JDBC). Le pipeline (`scripts/docker_export_and_publish_release.sh`) publie toujours vers le tag dérivé de `ROOM_VERSION` (via `export_mongo_to_sqlite.py --print-room-version`), sans conserver d'historique — un seul tag actif par schéma. Si une app reste sur un ancien schéma après que le pipeline soit passé au tag suivant, elle ne trouve simplement plus de release (404) et n'a pas de mise à jour de données proposée, plutôt que de télécharger un fichier incompatible qui déclencherait silencieusement `fallbackToDestructiveMigration()` (perte de toutes les données locales sans message d'erreur).

⚠️ **Bump de `ROOM_VERSION` = publier manuellement `data-v{N}` avant de pouvoir tester** : conséquence directe du point ci-dessus — tant que la release `data-v{N}` du nouveau schéma n'existe pas sur GitHub, une app buildée sur ce nouveau schéma ne trouve aucune donnée à télécharger (404, comportement voulu, mais bloque le test local). Procédure complète (régénération mini-DB, publication manuelle temporaire, piège de nommage d'asset déjà rencontré, comportement au merge) : [docs/dev/schema-migration-workflow.md](docs/dev/schema-migration-workflow.md). Rare — la grande majorité des évolutions de l'app ne touchent pas au schéma Room.

**Côté app** (écran À propos → bouton "Vérifier les mises à jour", + check silencieux au lancement) : `DataUpdateRepository` (`app/src/main/java/com/lmelp/mobile/data/repository/DataUpdateRepository.kt`) compare `db_metadata.version` local à `RemoteMetadata.exportVersion` distant (jamais `PRAGMA user_version`, voir ci-dessus), télécharge via `OkHttpGitHubReleaseApi`, vérifie le SHA-256, puis `DatabaseFileReplacer` supprime les résidus `lmelp.db-shm`/`lmelp.db-wal` avant de remplacer `lmelp.db` (même bug WAL qu'issue #101). Toute la logique réseau tourne sous `Dispatchers.IO` — un oubli lève une `NetworkOnMainThreadException` silencieuse (`message` null) qui n'est **pas** détectable par les tests unitaires (mocks), seulement en conditions réelles sur device.

**Réessais et messages d'erreur** (issue #156, `data/remote/HttpRetry.kt`) : chaque requête de `OkHttpGitHubReleaseApi` passe par `withRetry`. Au plus 3 tentatives (1 s puis 3 s), sur HTTP 502/503/504 et sur les coupures réseau. ⚠️ Jamais de réessai sur une 404 : `ReleaseNotFoundException`, cas voulu de #132. Pas de réessai non plus sur les autres 4xx, sur 500 ni sur `UnknownHostException`. Le délai est injectable (`retryDelaysMs`, `sleep`) pour que les tests n'attendent pas. `updateErrorMessage` rédige le message de `UpdateCheckResult.Error` / `DataUpdateState.Error`, que `formatUpdateStateLabel` affiche tel quel : le préfixe « Erreur : » est réservé au cas générique, ne pas le rajouter à l'affichage. Mockito : `thenThrow(IOException)` est refusé sur une méthode `suspend`, utiliser `thenAnswer { throw ... }`. Même traitement pour la nouvelle version de l'appli (#168) : `OkHttpAppReleaseApi` (`retryDelaysMs`, `sleep`), `AppUpdateCheckResult.Error` / `AppUpdateState.Error` via `updateErrorMessage`, et `formatAppUpdateButtonLabel` affiche le message tel quel. Une 404 sur `GET /releases` n'est pas une `ReleaseNotFoundException` : elle reste dans le cas générique.

⚠️ **`db_metadata.version` n'avance que si le contenu a réellement changé** (issue #128) : la boucle `publish-loop` du NAS relance l'export toutes les heures (issue #153), mais `write_metadata()` compare désormais un `content_hash` (empreinte SHA-256 du contenu métier, calculé par `compute_content_hash()`) à celui de la dernière release GitHub publiée — récupéré par `docker_export_and_publish_release.sh` via `gh release download` avant l'export. Si le contenu est identique, `version` est réutilisée telle quelle (pas de nouveau timestamp) et la publication (`gh release upload`) est carrément sautée. Sans ça, l'app détectait une « mise à jour disponible » quasiment tous les matins même sans nouvelle donnée côté Masque et la Plume.

⚠️ **Publication horaire + notifications ntfy** (issue #153) : `Dockerfile.export` n'utilise plus anacron (période minimale d'un jour) mais `scripts/docker_publish_loop.sh` (`publish-loop`, lancé en arrière-plan par l'entrypoint), qui exécute `export-and-publish-release` toutes les `PUBLISH_INTERVAL` secondes (défaut 3600, `0` = désactivé). `scripts/notify_ntfy.py` notifie chaque publication réelle (compteurs + écarts vs release précédente) et le **premier** échec puis le retour à la normale (état dans `NTFY_STATE_FILE`), jamais un échec par heure. Variables **`NTFY_SERVER_URL`** et `NTFY_TOPIC` — mêmes noms que `back-office-lmelp`, dont le topic est partagé (titres préfixés `lmelp-mobile - `). Publication via l'API JSON de ntfy, pas via en-têtes HTTP (`urllib` n'accepte que du latin-1 dans les en-têtes). Un verrou `flock -n` empêche deux exports concurrents (boucle + `docker exec` manuel). Les écarts notifiés (`+N`) sont des différences de `COUNT(*)` sur toute la table, pas le contenu des nouvelles émissions : back-office crée les livres quelques minutes avant l'émission et ses avis, donc un export horaire intercalé publie les livres d'une émission en deux fois (`+7 livres` seuls, puis `+1 émission, +2 livres`). C'est voulu, l'export garde les livres sans avis (issue #179).

⚠️ **Pas de redémarrage automatique après MAJ** : `ProcessRestarter.closeApp()` ferme le process (nécessaire pour un état Room propre) mais ne tente **pas** de relancer l'Activity automatiquement — testé et confirmé cassé sur Android 12+ (restrictions de lancement d'activité en arrière-plan, confirmé sur Android 17/API 37). L'app affiche "Mise à jour appliquée ! Veuillez rouvrir l'application." puis se ferme ; l'utilisateur la rouvre lui-même.

**Nouvelle version de l'appli** (issue #162) : même principe pour l'APK. `AppUpdateRepository` liste `GET /releases` (⚠️ pas `releases/latest`, qui renvoie `data-v{N}`, marquée « Latest »), garde le plus grand tag `vX.Y.Z` stable avec un `.apk` dont le versionCode (`appVersionCodeFromTag`, formule de `buildSrc/AppVersion.kt` **dupliquée** : buildSrc n'existe qu'au build) dépasse `BuildConfig.VERSION_CODE`. Jamais de check pour une version `-dev` (APK debug normal, versionCode 1) ; tester avec `./gradlew installDebug -PversionName=0.0.1`. Téléchargement dans `cacheDir/updates/` (SHA-256 via le `digest` de l'asset), installation par `ApkInstaller` (`FileProvider` `${applicationId}.fileprovider` + `REQUEST_INSTALL_PACKAGES`).

⚠️ **`release.yml` checkout en `fetch-depth: 0`** : l'historique de l'écran À propos vient de `git log` au build (`gitHistorique`, `app/build.gradle.kts`) ; avec le clone superficiel par défaut, l'APK de release (v0.9.0) n'affichait qu'un commit, et sans tags.

**Historique regroupé par version** (issue #170, vocabulaire dans `CONTEXT.md`) : tout `git log --no-merges --topo-order` avec les tags (`%D`, `--decorate-refs=refs/tags/`), champs séparés par U+001F, écrit par la tâche `generate<Variant>Historique` dans l'asset `historique.txt` — ⚠️ pas dans `BuildConfig` (constante de chaîne Java plafonnée à 65 535 octets). `parseHistorique` / `groupHistoriqueByVersion` (`ui/about/Historique.kt`) : seuls les tags stables `vX.Y.Z` font une version (règle partagée avec #162 : `appVersionCodeFromTag`), les commits au-dessus du dernier tag forment « Pas encore publié », la version égale à `VERSION_NAME` est marquée « installée ».

**Préversions** (issue #173, terme dans `CONTEXT.md`) : chaque push sur `main` qui touche l'appli lance `app-preview.yml`, qui publie un APK release signé `X.Y.Z+N` (N commits depuis le dernier tag stable, `scripts/preview_version.sh`, rien si N = 0) sur **une seule** pré-release tournante, tag fixe `app-preview`, supprimée puis recréée. ⚠️ La version est lue dans le **titre** de la release (`AppRelease.name`), jamais dans l'asset : GitHub réécrit le `+` des noms d'assets. `selectLatestAppRelease` accepte cette seule pré-release (`v0.0.0-test` reste ignorée). Une préversion installée vérifie les mises à jour (`isPreviewVersion`, ≠ `isDevVersion`) ; l'historique n'y marque aucune version « installée ». ⚠️ Une version antérieure à la 1.3.0 ignore toutes les pré-releases.

Voir l'ADR complet : [docs/dev/adr/0001-separation-maj-appli-donnees.md](docs/dev/adr/0001-separation-maj-appli-donnees.md). Le mécanisme ADB ci-dessus reste documenté comme solution **legacy/dev-only**, toujours utile en développement local.

## Architecture MVVM

```
UI (Composables)
    ↕ observe StateFlow
ViewModel
    ↕ suspend functions
Repository
    ↕ coroutines
Room DAO
    ↕
SQLite (lmelp.db)
```

**Règles :**
- Les Composables n'accèdent JAMAIS directement aux DAOs
- Les ViewModels exposent `StateFlow<UiState>` (pas LiveData)
- Les Repositories sont les seuls à parler aux DAOs
- Toute opération base de données dans une coroutine (`viewModelScope`)

## Patterns Kotlin/Compose à suivre

### ViewModel pattern

```kotlin
// ✅ CORRECT
data class EmissionsUiState(
    val isLoading: Boolean = false,
    val emissions: List<EmissionUi> = emptyList(),
    val error: String? = null
)

class EmissionsViewModel(private val repository: EmissionsRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(EmissionsUiState())
    val uiState: StateFlow<EmissionsUiState> = _uiState.asStateFlow()

    init {
        loadEmissions()
    }

    private fun loadEmissions() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            try {
                val emissions = repository.getAllEmissions()
                _uiState.update { it.copy(isLoading = false, emissions = emissions) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, error = e.message) }
            }
        }
    }
}
```

### Composable pattern

```kotlin
// ✅ CORRECT - Séparer Screen (avec ViewModel) et Content (sans ViewModel)
@Composable
fun EmissionsScreen(
    viewModel: EmissionsViewModel = viewModel(),
    onEmissionClick: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    EmissionsContent(uiState = uiState, onEmissionClick = onEmissionClick)
}

@Composable
fun EmissionsContent(
    uiState: EmissionsUiState,
    onEmissionClick: (String) -> Unit
) {
    when {
        uiState.isLoading -> LoadingIndicator()
        uiState.error != null -> ErrorMessage(uiState.error)
        else -> EmissionsList(uiState.emissions, onEmissionClick)
    }
}
```

### Carte d'une liste d'œuvres

Toute carte livre (liseuse, palmarès, conseils, coups de cœur d'un critique, livres d'un auteur, résultats de recherche de type livre, livres du détail d'une émission) passe par `BookListCard` (`ui/components/CommonComponents.kt`, issues #143 et #150) : couverture pleine hauteur collée au bord gauche, même hauteur que la carte Émission (`BookListCardDefaults`). Le padding externe et le clic sont passés via `modifier`, et le contenu est un `RowScope`. La hauteur étant fixe, borner `maxLines` sur les textes (titre 2, auteur 1). Pas de rang `#xx` affiché. L'ancienne petite vignette `BookCoverThumbnail` a été supprimée ; `BookListCardUsageTest` échoue si elle réapparaît dans `ui/`.

```kotlin
BookListCard(
    urlCover = item.urlCover,
    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).clickable(onClick = onClick)
) {
    Column(modifier = Modifier.weight(1f)) { /* titre, auteur */ }
    NoteBadge(note = item.noteMoyenne)
}
```

### Barre de navigation du bas

`LmelpBottomBar` (`LmelpBottomBar.kt`, issue #142, style WhatsApp) : icône contour au repos / pleine si sélectionnée (`BottomNavItem.icon(selected)`), pastille et icône dérivées de la couleur de l'onglet par `navIndicatorColor` / `navSelectedIconColor` (`Theme.kt`). `bottomNavItems` fixe aussi l'ordre du swipe.

⚠️ Dériver une teinte claire/foncée avec `Color.hsl(...)`, **pas** `lerp(accent, White/Black, x)` : `lerp` interpole en Oklab et désature (pastille grise, icône quasi noire sur device). ⚠️ `Icons.Outlined.Mic` est dessiné **plein** (le creux est `Outlined.MicNone`) — pour vérifier une paire plein/contour, comparer le nombre de sous-tracés (`MoveTo`), pas les instances `ImageVector` (voir `BottomNavStyleTest`).

### Couvertures Calibre embarquées (issue #145)

Les livres qui ne viennent que de Calibre (`calibre_hors_masque`, et les livres de `onkindle` sans `url_cover` Babelio) portent une colonne `cover` : vignette JPEG de 225 px de large, en BLOB. L'export la lit dans `<dossier de metadata.db>/<books.path>/cover.jpg` (`make_cover_thumbnail`). `LMELP_CALIBRE_DB` doit donc désigner le `metadata.db` d'une bibliothèque complète : sans les dossiers des livres, `cover` reste NULL, avec un `WARNING` dans le log d'export. Côté app, passer `coverData` à `BookListCard`, qui l'affiche à défaut d'`urlCover` (Coil 3 accepte un `ByteArray`).

### Room DAO pattern

```kotlin
// ✅ CORRECT - Toujours suspend ou Flow
@Dao
interface EmissionsDao {
    @Query("SELECT * FROM emissions ORDER BY date DESC")
    suspend fun getAllEmissions(): List<EmissionEntity>

    @Query("SELECT * FROM emissions WHERE id = :id")
    suspend fun getEmissionById(id: String): EmissionEntity?

    // Flow pour données réactives si nécessaire
    @Query("SELECT * FROM emissions ORDER BY date DESC")
    fun observeAllEmissions(): Flow<List<EmissionEntity>>
}
```

## Base SQLite embarquée — règles critiques

### Initialisation au premier lancement

```kotlin
// ✅ CORRECT - Copier l'asset vers data/ au premier lancement
val db = Room.databaseBuilder(context, LmelpDatabase::class.java, "lmelp.db")
    .createFromAsset("lmelp.db")  // Copie depuis assets/ si absent
    .fallbackToDestructiveMigration()  // En dev : rebuild si schema change
    .build()
```

### Versioning de la base

- `PRAGMA user_version` = numéro de schéma Room, fixe entre deux migrations ; la fraîcheur des données est dans `db_metadata` (voir plus haut)
- L'appli affiche la date du dernier export dans l'écran À propos
- En cas de mismatch de version : `fallbackToDestructiveMigration()` acceptable (données readonly)

### ⚠️ Erreur fréquente : "Room cannot verify the data integrity"

**Symptôme :** Au lancement, l'app affiche `Erreur : Room cannot verify the data integrity. Looks like you've changed schema but forgot to update the version number.`

**Cause :** Ajout/suppression/modification d'un champ dans une `@Entity` sans incrémenter la version Room.

**Résolution :** Deux fichiers à synchroniser :

1. `app/src/main/java/com/lmelp/mobile/data/db/LmelpDatabase.kt` — incrémenter `version` :
```kotlin
@Database(..., version = 2, ...)  // incrémenter
```

2. `scripts/export_mongo_to_sqlite.py` — même numéro dans `PRAGMA user_version` :
```python
cur.execute("PRAGMA user_version = 2")  # même valeur
```

Puis regénérer `lmelp.db` via le script d'export. `fallbackToDestructiveMigration()` gère la migration automatiquement (données readonly = OK).

### `lmelp.db` embarquée = extrait minimal, pas la base complète (ADR 0002, issue #119)

Depuis l'ADR [0002](docs/dev/adr/0002-distribution-app-mini-db-embarquee.md), `app/src/main/assets/lmelp.db` committée dans le repo est volontairement un **extrait réel minimal** (3 émissions, les plus anciennes), pas la base complète — la vraie base est téléchargée par l'app au lancement (issue #118, voir plus haut). La garder minimale rend visible immédiatement toute régression du mécanisme de téléchargement, au lieu de la masquer silencieusement.

Pour régénérer cet extrait à partir d'une base complète déjà exportée :

```bash
python scripts/build_mini_db.py --source lmelp_complete.db --output app/src/main/assets/lmelp.db --nb-emissions 3
```

⚠️ **Ne jamais régénérer cet asset avec `export_mongo_to_sqlite.py --force` directement** — il produirait une base complète et à jour, ce qui va à l'encontre de l'ADR 0002 (et fait échouer `TestTailleMinimale` dans `tests/test_lmelp_db_integrity.py`). Toujours passer par `scripts/build_mini_db.py`.

⚠️ **Piège de version déjà rencontré** : `db_metadata.version` de la mini-DB ne doit **jamais** être daté du moment de sa génération — sinon elle paraît toujours plus « fraîche » que n'importe quelle release GitHub déjà publiée, et `DataUpdateRepository.checkForUpdate()` affiche à tort « Base à jour » (confirmé en test device). `build_mini_db.py` date `version` sur la dernière émission réellement contenue dans l'extrait (une date ancienne), pas sur `time.time()`.

Pour tester des fonctionnalités qui nécessitent du volume réel (recherche full-text sur un mot-clé spécifique, pipeline SVD des recommandations), pointer `LMELP_DB_PATH` vers une vraie base complète locale — sinon les tests concernés (`tests/test_fts5_accent_search.py::TestProductionDbAccentSearch`, `tests/test_svd_recommendations.py::TestSvdRealData`) skip automatiquement.

## Schéma SQLite

Voir [docs/data-schema.md](docs/data-schema.md) pour le schéma complet.

**Tables principales :**
- `emissions` — émissions avec date, durée
- `episodes` — épisodes liés aux émissions
- `livres` — livres avec titre, auteur, éditeur
- `auteurs` — auteurs
- `critiques` — les 25 critiques
- `avis` — avis individuels (note 1-10, commentaire)
- `palmares` — vue précalculée (note moyenne par livre)
- `recommendations` — recommandations SVD précalculées

**Données précalculées à l'export :**
- Palmarès (moyenne des notes par livre)
- Recommandations SVD (coûteuses à calculer sur mobile)
- Noms des auteurs/critiques dénormalisés dans `avis` pour éviter les jointures

## Recherche full-text

SQLite **FTS4** pour la recherche (attention : c'est FTS4, pas FTS5) :

```sql
-- Table virtuelle FTS4
CREATE VIRTUAL TABLE search_index USING fts4(
    type,            -- 'emission' | 'livre' | 'auteur' | 'critique'
    ref_id,          -- ID de l'entité référencée
    content,         -- Texte normalisé sans accents (indexé)
    display_content, -- Texte original avec accents (affiché dans l'UI)
    notindexed=type,
    notindexed=ref_id,
    notindexed=display_content
);
```

⚠️ **Syntaxe MATCH FTS4** : le MATCH s'applique au nom de la table, pas à un alias de colonne :
```sql
-- ✅ CORRECT
WHERE search_index MATCH ?
-- ❌ INVALIDE (search_index est le nom de la table, pas une colonne)
WHERE si.search_index MATCH ?
```

## Conventions de nommage

| Contexte | Convention | Exemple |
|----------|-----------|---------|
| Fichiers Kotlin | PascalCase | `EmissionsViewModel.kt` |
| Composables | PascalCase | `EmissionCard` |
| ViewModels | `XxxViewModel` | `EmissionsViewModel` |
| DAOs | `XxxDao` | `EmissionsDao` |
| Entities Room | `XxxEntity` | `EmissionEntity` |
| UI models | `XxxUi` | `EmissionUi` |
| Repositories | `XxxRepository` | `EmissionsRepository` |
| Packages | lowercase | `com.lmelp.mobile.ui.emissions` |

## Tests

```kotlin
// Tests ViewModel (JUnit + coroutines)
// Tests DAO (in-memory Room database)
// Tests Composables (Compose UI testing)

// Exemple DAO test
@RunWith(AndroidJUnit4::class)
class EmissionsDaoTest {
    private lateinit var db: LmelpDatabase
    private lateinit var dao: EmissionsDao

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            LmelpDatabase::class.java
        ).build()
        dao = db.emissionsDao()
    }

    @After
    fun teardown() { db.close() }
}
```

## Script Python d'export

Le script `scripts/export_mongo_to_sqlite.py` :

- Se connecte à MongoDB `masque_et_la_plume`
- Exporte les collections nécessaires vers SQLite
- Précalcule le palmarès et les recommandations SVD
- Construit l'index FTS5 pour la recherche
- Écrit `PRAGMA user_version` avec timestamp Unix

⚠️ **`export_avis` ignore les avis orphelins** (issue #127) : un `avis` MongoDB dont `emission_oid`/`livre_oid`/`critique_oid` ne référence plus aucun document existant (typiquement après une fusion de doublons de livres côté back-office-lmelp qui n'a pas repointé les avis liés) est loggé en `WARNING` et exclu de l'export, plutôt que de faire échouer tout le batch via `sqlite3.IntegrityError: FOREIGN KEY constraint failed`. Sans ce filtrage, quelques documents incohérents en amont suffisent à bloquer toute publication de `lmelp.db` — observé en prod : anacron en échec silencieux pendant 4 jours d'affilée.

**Linting Python :**
- Ruff (format + check)
- MyPy pour le type checking
- Configuration dans `pyproject.toml`

⚠️ **`pyproject.toml` utilise `select` (pas `extend-select`)** pour les règles ruff : depuis ruff 0.16, le jeu de règles par défaut est passé de 59 à 413, donc `extend-select` ajoutait silencieusement des centaines de règles non voulues (`BLE001`, `DTZ*`, `TRY*`, `ASYNC*`, `S*`, ...) en plus de celles listées, faisant échouer le hook pre-commit sur du code préexistant sans rapport avec les changements en cours. Même piège déjà rencontré dans `back-office-lmelp` et dans le template `PyFoundry` (voir [castorfou/PyFoundry#57](https://github.com/castorfou/PyFoundry/issues/57)) — si un nouveau projet généré par ce template réintroduit `extend-select`, appliquer le même correctif.

## CI/CD — GitHub Actions

- `ci.yml` : tests Python, pre-commit, build du paquet (jobs du template PyFoundry) + job `android` (tests unitaires, APK debug), propre au projet.
- `build-export-image.yml` : image `lmelp-mobile-export`, puis Watchtower sur le NAS (#152).
- `app-preview.yml`, sur push `main` touchant l'appli : préversion `app-preview` (voir plus haut, #173).
- `release.yml`, sur tag `v*.*.*` : vérifie la mini-DB, compile l'APK release **signé par Gradle** (`signingConfigs` de `app/build.gradle.kts`, variables `LMELP_KEYSTORE_FILE`/`LMELP_KEYSTORE_PASSWORD`/`LMELP_KEY_ALIAS`/`LMELP_KEY_PASSWORD`, keystore décodé du secret `KEYSTORE_BASE64`), vérifie la signature avec `apksigner`, publie `lmelp-mobile-vX.Y.Z.apk`. Tag avec tiret (`v0.0.0-test`) = pré-release, pour tester le workflow. Jamais d'export MongoDB ici (ADR 0002).

**Version de l'APK** (issue #161) : `versionName`/`versionCode` ne sont plus fixes, `AppVersion.resolve()` (`buildSrc/src/main/kotlin/AppVersion.kt`) les calcule depuis `-PversionName=X.Y.Z` passé par `release.yml` (tag sans le `v`) ; `versionCode = (major*10000 + minor*100 + patch)*1000 + N` (N = commits d'une préversion `-PversionName=X.Y.Z+N`, 0 pour une version), donc **minor et patch ≤ 99, N ≤ 999** (build en échec sinon). ⚠️ Formule changée en #173 (avant : sans le `*1000`) : sans retour possible, et `appVersionCodeFromTag`/`appVersionCodeFromPreviewName` doivent rester identiques à `AppVersion`. Sans propriété : `0.0.0-dev+<sha>`, code 1. ⚠️ Depuis Gradle 8, les tests de `buildSrc` ne sont plus lancés pendant un build : `./gradlew -p buildSrc test` (étape dédiée dans `ci.yml`). `-PversionName` s'applique à toutes les variantes d'une même invocation Gradle.

Cycle debug/release, signature, keystore : [docs/dev/livrer_appli.md](docs/dev/livrer_appli.md).

⚠️ **Toute action doit tourner sous Node 24** (#159) : `tests/test_github_workflows.py` échoue sur une version majeure trop ancienne ou une action absente de `NODE24_MIN_MAJOR`. Dependabot (`.github/dependabot.yml`) suit les actions propres au projet ; celles qui ne servent qu'aux parties du template (`setup-uv`, actions Pages) sont ignorées pour ne pas créer de rejets au `cruft update`.

⚠️ **Keystore de release** : mot de passe **ASCII obligatoire** (l'Android Gradle Plugin échoue sur une clé PKCS12 à mot de passe non ASCII : `Password is not ASCII`) ; ne jamais le changer avec `keytool -storepasswd` (PKCS12 : la clé reste chiffrée avec l'ancien mot de passe → `keystore password was incorrect`). Les secrets GitHub sont en écriture seule : la seule sauvegarde du `.jks` est celle du gestionnaire de mots de passe de l'utilisateur.

## Anti-patterns à éviter

```kotlin
// ❌ Ne jamais faire d'opération DB sur le main thread
val emissions = dao.getAllEmissions()  // Crash sur Android !

// ❌ Ne jamais exposer des Entity Room directement à l'UI
data class EmissionEntity(...)  // Pas dans les Composables

// ❌ Ne jamais hardcoder le chemin de la base
val db = SQLiteDatabase.openDatabase("/data/data/.../lmelp.db", ...)

// ❌ Ne pas utiliser LiveData (préférer StateFlow)
val emissions: LiveData<List<...>> = ...

// ❌ Clé LazyColumn non unique par construction (issue #140 : crash en défilant)
items(avisDuCritique, key = { it.livreId })   // un critique peut noter 2 fois le même livre
// ✅ Clé primaire de la ligne affichée
items(avisDuCritique, key = { it.avisId })
```

### Lecture des Passages (issue #199, contrat #195)

`LecteurPassageViewModel` (portée activité, survit à la navigation) est le seul à piloter le lecteur, via l'interface `LecteurAudio` (`data/ecoute/`), implémentée par `player/MediaControllerLecteurAudio` (ExoPlayer, `ClippingConfiguration` sans marge, en-tête `X-Lmelp-Cle` par `DefaultHttpDataSource.Factory`, aucun cache). Son `LecteurUiState` porte le Passage courant et la position dans le Passage (`PassageEcoute.instantMs(position)` donne la position dans l'épisode, bornée) : c'est là que se branchent le Passage suivant (#200), le `MediaSessionService` (#201) et le signalement (#202). `requetePassage` construit l'URL (segments encodés) ; `erreurEcouteDepuisCodeHttp` donne le message (403 rescanner, 503 réessayer plus tard, 429 réessayé deux fois, 404 audio indisponible). Sans clé d'écoute, pas de rond ▶ sur les fiches.

**Lecture en arrière-plan** (issue #201) : l'ExoPlayer vit dans `player/LecturePassageService` (`MediaSessionService`, `foregroundServiceType="mediaPlayback"`), qui fournit notification média et commandes Bluetooth/casque. `MediaControllerLecteurAudio` implémente `LecteurAudio` sur un `MediaController` connecté en asynchrone (une lecture demandée avant la connexion part dès qu'elle aboutit) ; `EcouteurPlayer` traduit les évènements du `Player` (y compris pause depuis la notification) en `EvenementLecteur`. ⚠️ La clé d'écoute passe du contrôleur au service dans les extras de `requestMetadata` ; `onAddMediaItems` du service l'applique à `DefaultHttpDataSource.Factory` puis la **retire de l'item**, que voient tous les contrôleurs de la session (notification, Bluetooth) ; il refuse les items d'un autre paquet (service exporté). Bouton « Fermer » de la notification : `CommandButton` + `SessionCommand` offerte par `onConnect` à la notification et à l'appli ; `onCustomCommand` fait `stop()` + `clearMediaItems()`, et `EcouteurPlayer` traduit la liste vidée (`onMediaItemTransition(null)`) en `EvenementLecteur.Ferme`, qui cache le lecteur de l'appli. Recul / avance de 10 s (issue #208) : `sautDansPassage` (pure) borne au Passage, au-delà de la fin le ViewModel passe en `Termine` comme la fin normale ; côté service, `setSeekBack/ForwardIncrementMs` + boutons `COMMAND_SEEK_BACK`/`FORWARD` (slots back/forward), « Fermer » passe en `SLOT_OVERFLOW`. `erreurEcouteDepuisPlayback` lit le code HTTP dans la cause, à défaut le code d'erreur Media3. `liberer()` (fin de l'activité) arrête l'écoute : sinon un nouveau ViewModel ignorerait un Passage en cours dans le service. En test unitaire, `PlaybackException` publique lit `SystemClock` : utiliser `ErreurLectureFactice`.

**Passage vérifié** (issue #211, règle de back-office-lmelp#446) : figé (`passages.fige`) ou émission validée (`episodes.passages_valides_le`). MongoDB ne stocke pas ce résultat : `export_passages` le calcule dans `passages.verifie` (schéma 11). Rond ▶ doré (`styleRondEcoute`, `BoutonEcouterPassage(verifie = …)`) ; dans le lecteur, l'icône `Outlined.Verified` bleue, sans texte, remplace le drapeau Signaler (`peutSignaler`) ; la barre n'affiche plus le titre de l'émission, le titre du livre a deux lignes. Pas de tests Compose dans le projet : garder la logique visuelle dans des fonctions pures.

**Rond ▶ = état du lecteur** (issue #210, `ui/lecteur/RondEcoute.kt`) : `etatRondEcoute(episodeId, livreId, LecteurUiState)` reconnaît le Passage du lecteur par sa clé (`episodeId`, `livreId`) seule, jamais par égalité de `PassageEcoute`, et donne l'icône (▶, ⏸, spinner) et l'action (`ecouter()` ou `basculerLecture()`). `toucherRondEmissionLivre` lit l'état au moment du tap (`Navigation.kt`), pas à la composition (voir plus bas pour #217 : un rond par livre dans une émission). Le style or/bleu d'un Passage vérifié ne change pas, seule la description d'accessibilité.

**Rond ▶ dans les listes de livres** (issue #214) : Palmarès (les deux modes), OnKindle, Recommandations et page Auteur. Un rond représente un **livre**, donc tous ses Passages, lus du plus long au plus court (à égalité, du plus récent) avec `LecteurPassageViewModel.ecouterLivre` ; le Passage suivant (`passageSuivantDuLivre`) est le suivant de cette liste, d'une émission à l'autre, alors que `passageSuivant` reste celui d'une émission. `PassagesRepository.passagesParLivre` charge une liste entière en une requête (`getPassagesDeLivres`, lots de 500 : SQLite limite les variables) ; `PassagesListeViewModel` (un par écran) le fait par écran et `rememberRondsListe(ecoute, livreIds)` donne le rond de chaque livre. `etatRondLivre` reconnaît le lecteur par `livreId` seul (⏸ dès qu'un Passage du livre joue, même lancé depuis une fiche émission) et dore le rond seulement si **tous** les Passages sont vérifiés. Le rond se passe à `BookListCard(rond = …)`, qui le met dans une zone d'action à droite, séparée par un filet (choix D du prototype `prototype/rond-liste-livres`, sans pastille du nombre de Passages). ⚠️ `EcouteListe` est reconstruit dans `Navigation.kt` seulement quand le Passage ou l'état change, avec `positionMs = 0` : sinon chaque tick de position (500 ms) recomposerait toutes les listes.

**Deux Passages d'un même livre dans une émission** (issue #217, schéma 12) : la clé de `passages` est `(episode_id, livre_id, debut_ms)` et `PassageEcoute` se reconnaît par ces trois champs. `export_passages` fait un `INSERT` simple : un doublon exact de la clé est écarté avec un WARNING (le premier gagne). Fiche émission : une ligne et un rond par livre, qui lance son premier Passage ; `passageSuivant` reste chronologique tous livres confondus. Fiche livre : un rond par émission (`LecteurPassageViewModel.ecouterEmissionDuLivre`), qui enchaîne ses Passages **sans pause**, seul cas d'enchaînement automatique ; chacun reste un Passage distinct pour le lecteur. `etatRondEmissionLivre` (⏸ tant qu'un des Passages du livre joue **dans cette émission**, doré si tous sont vérifiés) sert les deux fiches ; `LivreUi.passages` et `AvisParEmissionUi.passages` sont des listes triées par début. ⚠️ Un `associate { … }` sur les Passages écraserait en silence le second : toujours `groupBy`. ⚠️ En test de ViewModel, un `EvenementLecteur.EnLecture` lance la boucle de suivi de position : finir par `vm.fermer()`, sinon `runTest` ne se termine jamais.

## Écosystème lmelp : schéma à tenir à jour

[docs/ecosysteme.md](docs/ecosysteme.md) (issue #178) décrit qui alimente qui dans la stack lmelp (Radio France, Automatisch, back-office-lmelp, PGX, Babelio, Calibre, `lmelp-export`, lmelp-pap et ses sources (INA, Wayback Machine), releases GitHub, appli, ntfy) et ce qui déclenche chaque flux : schémas « Mise à jour des données » et « Mise à jour du code », plus le tableau des déclencheurs.

**Toute modification d'un flux de l'écosystème met à jour cette page dans la même PR** : nouvelle brique ou brique retirée, nouveau déclencheur, fréquence (`PUBLISH_INTERVAL`, cron, réessai), notification ntfy, workflow qui publie une image ou une release. back-office-lmelp et docker-lmelp reçoivent la même consigne ([back-office-lmelp#365](https://github.com/castorfou/back-office-lmelp/issues/365), [docker-lmelp#92](https://github.com/castorfou/docker-lmelp/issues/92)) : un changement de flux fait chez eux ouvre une issue ici. Syntaxe des schémas (étiquettes `court@@long`, ordre des flèches avec ELK) : [docs/cheatsheets/mkdocs.md](docs/cheatsheets/mkdocs.md), section mermaid. Avant de committer un schéma, vérifier sa syntaxe avec `node scripts/check_mermaid/check_mermaid.mjs docs/ecosysteme.md` : `mkdocs build --strict` ne la vérifie pas (dépendances installées par le devcontainer, `npm ci --prefix scripts/check_mermaid` sinon).

## Mise à jour du template

Le projet est généré depuis le template [PyFoundry](https://github.com/castorfou/PyFoundry) (version dans `TEMPLATE_VERSION`). La skill `/cruft-update` (`.claude/skills/cruft-update/`) applique ses évolutions : `cruft update`, lecture du CHANGELOG et des migrations, résolution des rejets (`.rej`, marqueurs de conflit) selon le propriétaire de chaque fichier, vérifications, commit. Elle vient du template : ne pas la modifier ici, la prochaine mise à jour l'écraserait.

## Skills Matt Pocock

Le plugin [mattpocock-skills](https://github.com/mattpocock/skills) est activé dans `.claude/settings.json`, mais chaque utilisateur doit l'installer une fois sur sa machine (`/plugins` → onglet **Plugins** → `mattpocock-skills` → **Install for this project**). Skills utiles : `/grill-me`, `/grill-with-docs`, `/to-spec`, `/to-tickets`, `/tdd`, `/triage`, `/diagnosing-bugs`.

## Agent skills

### Issue tracker

Les issues sont suivies dans GitHub Issues (`castorfou/lmelp-mobile`), via la CLI `gh`. See `docs/agents/issue-tracker.md`.

### Triage labels

Labels par défaut : `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`. See `docs/agents/triage-labels.md`.

### Domain docs

Contexte unique : `CONTEXT.md` à la racine (créé au besoin) ; les ADR du projet sont dans `docs/dev/adr/`. See `docs/agents/domain.md`.

## Ressources

- [back-office-lmelp](https://github.com/castorfou/back-office-lmelp) — source des données
- [Jetpack Compose docs](https://developer.android.com/jetpack/compose)
- [Room docs](https://developer.android.com/training/data-storage/room)
- [Architecture Guide Android](https://developer.android.com/topic/architecture)
