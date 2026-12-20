# Écosystème lmelp

Vue d'ensemble des briques qui alimentent l'application lmelp-mobile : qui alimente qui, et **ce qui déclenche chaque flux**. Les détails propres à chaque brique sont dans la documentation de [back-office-lmelp](https://castorfou.github.io/back-office-lmelp/) et de [docker-lmelp](https://castorfou.github.io/docker-lmelp/) ; le parcours d'un nouvel épisode, pas à pas, est dans [Mise à jour d'un épisode](user/mise_a_jour_episode.md).

## Mise à jour des données

Le schéma se lit de haut en bas, dans l'ordre où circulent les données : Radio France, Automatisch, le back-office lmelp et ses services d'enrichissement, l'export, la release GitHub, puis le téléphone. À côté, lmelp-pap (Projet d'Archivage Patrimonial) croise l'INA, la Wayback Machine, radiofrance.fr et les émissions vérifiées de lmelp pour reconstituer les émissions de 1955 à 2016 : il publie sa liste sur GitHub et met les enregistrements retrouvés à disposition du back-office, qui les intègre comme épisodes. Survoler ou toucher une étiquette soulignée affiche son détail ; le bouton **Plein écran** l'agrandit.

Les audios des émissions servent aussi à écouter les **Passages** (portions de l'audio d'une émission où les critiques parlent d'un livre) : lmelp-streaming, seule entrée exposée sur Internet par le reverse proxy DSM, les sert à l'appli derrière la clé d'écoute.

```mermaid
flowchart TB
    subgraph RADIO["Radio France"]
        RSS["France Inter<br/>flux RSS Le Masque et la Plume"]
        RF["radiofrance.fr<br/>page et audio de l'émission"]
    end

    subgraph LAPTOP["Laptop"]
        FF["Firefox<br/>connecté à Babelio"]
        CAL["Calibre<br/>bibliothèque source"]
    end

    AUTO["Automatisch"]

    subgraph NAS["NAS Synology (Docker)"]
        BACK["lmelp backend + frontend<br/>lmelp.ascot63.synology.me"]
        DRIVE["Copie Drive<br/>Calibre Library"]
        MONGO[("MongoDB<br/>lmelp-mongo")]
        CWA["Calibre-Web-Automated"]
        EXPORT["lmelp-export"]
        PAP["lmelp-pap<br/>pap.lmelp.ascot63.synology.me"]
        AUDIOS[("Fichiers audio<br/>volume Docker du NAS")]
        STREAM["lmelp-streaming<br/>lmelp-streaming.ascot63.synology.me"]
    end

    INA["INA<br/>catalogue.ina.fr"]
    WB["Wayback Machine<br/>web.archive.org"]

    PGX["PGX<br/>transcription audio"]
    BAB["Babelio<br/>recherche, pages livres et auteurs"]
    AZ["Azure OpenAI<br/>LLM"]

    REL["GitHub : release data-v{N}<br/>lmelp.db + metadata.json"]
    REPO["GitHub : dépôt lmelp-pap<br/>main, CSV de la liste"]
    NTFY["ntfy.sh<br/>notifications"]

    subgraph PHONE["Téléphone"]
        MOB["app lmelp-mobile"]
        PWA["PWA lmelp"]
    end

    RSS -->|"nouvel épisode@@nouvel épisode publié dans le flux RSS<br/>flux interrogé toutes les 15 minutes"| AUTO
    AUTO -->|"sync + transcription@@POST /api/rss/sync<br/>puis /api/pgx/transcription/start"| BACK
    RF -->|"audio@@téléchargement audio : rss/sync<br/>ou manuel, page Ajouter une émission"| BACK
    FF -->|"cookie@@relai du cookie Babelio (extension Firefox) :<br/>à chaque changement, toutes les 10 min<br/>et au démarrage de Firefox ;<br/>ou collage à la main ; valable ~30 min"| BACK
    CAL -->|"Synology Drive@@Synology Drive<br/>continu, quelques secondes"| DRIVE
    DRIVE -->|"metadata.db@@lecture seule ;<br/>relue dès que metadata.db change"| BACK
    BACK <-->|"transcription@@ssh/scp : envoi audio, retour du .txt et du .json horodaté<br/>(Segments, puis repérage des Passages) ;<br/>PGX perdue à tout moment d'un cycle : pause, puis réessai toutes les heures<br/>(24 h au plus) ; manuel : retranscription de l'archive"| PGX
    BACK <-->|"validation@@manuel : Valider avec Babelio, Liaison Babelio,<br/>couvertures ; 1 requête / BABELIO_FAIR_SEC,<br/>empreinte Firefox"| BAB
    BACK -->|"avis critiques@@manuel : Génération Avis Critiques"| AZ
    BACK <-->|"lecture/écriture@@chaque action"| MONGO
    MONGO -->|"émissions anciennes@@pap_remises en lecture seule :<br/>tuile Émissions anciennes à intégrer (cache de 5 min) ;<br/>manuel, bouton Intégrer : SHA-256 vérifié,<br/>épisode créé (source pap), ntfy, transcription PGX"| BACK
    DRIVE -->|"00:05@@synchronisation nocturne<br/>00:05 heure de Paris (tâche DSM)"| CWA
    MONGO -->|"horaire@@toutes les heures"| EXPORT
    DRIVE -->|"horaire@@toutes les heures<br/>livres lus"| EXPORT
    EXPORT -->|"si changement@@si les données ont changé :<br/>republie data-v{N}"| REL
    REL -->|"lmelp.db@@détection au lancement (point vert) ;<br/>téléchargement manuel :<br/>À propos, Vérifier les mises à jour"| MOB
    BACK -->|"interface web@@navigation depuis le téléphone"| PWA
    INA -->|"notices@@manuel : notices « Le masque et la plume »<br/>du catalogue INA (Playwright)"| PAP
    WB -->|"archives@@manuel : anciennes listes France Inter (2002-2012),<br/>fichiers audio du podcast (API CDX)"| PAP
    RF -->|"fiches@@manuel : fiches d'émission<br/>des pages podcast radiofrance.fr"| PAP
    MONGO <-->|"episodes + pap_*@@manuel : lecture seule des épisodes lmelp<br/>(collection episodes, émissions vérifiées) ;<br/>lecture/écriture des collections pap_* :<br/>maturité des enregistrements, vérification des URL des intégraux,<br/>arbitrages, fiches pap_remises des enregistrements mis à disposition"| PAP
    BACK <-->|"intégraux@@/volume1/docker/lmelp/audios<br/>intégraux valides des émissions,<br/>dont ceux des émissions anciennes livrées par pap"| AUDIOS
    BACK -->|"clé d'écoute@@QR code depuis la page Configuration mobile ;<br/>invalidable à tout moment"| MOB
    AUDIOS -->|"audio@@lecture seule (AUDIO_PATH)"| STREAM
    STREAM -->|"vérification@@la clé est vérifiée par le back-office (auth_request),<br/>et gardée 60 s en cache ;<br/>les signalements lui sont relayés (source mobile)"| BACK
    STREAM <-->|"audio et signalements@@l'audio avec Range, derrière la clé d'écoute ;<br/>signalement d'un Passage mal découpé"| MOB
    PAP <-->|"enregistrements@@/volume1/docker/lmelp/pap/audios : enregistrements rapatriés ;<br/>manuel, bouton Mettre à disposition de lmelp :<br/>copie vers audios/année/nom du back-office (/audios-lmelp)"| AUDIOS
    PAP -->|"interface web@@réseau local uniquement :<br/>reverse proxy DSM, port 8085 du NAS"| LAPTOP
    PAP -->|"publication@@manuel : bouton Publier<br/>commit des CSV, push sur main"| REPO
    AUTO -->|"notification@@notification d'un nouvel épisode"| NTFY
    BACK -->|"notifications@@chaque étape traitée,<br/>dont l'intégration d'une émission ancienne (préfixe pap) ;<br/>PGX injoignable, bilan de l'archive"| NTFY
    EXPORT -->|"publication / échec@@nouvelles données publiées ;<br/>premier échec, puis rétablissement"| NTFY
    PAP -->|"notification@@résultat de chaque publication<br/>de la liste (bouton Publier)"| NTFY
    NTFY -->|"notifications"| PHONE
```

## Mise à jour du code

Indépendante du flux de données. Un push sur `main` reconstruit les images Docker concernées par les fichiers modifiés (back-office-lmelp, qui publie aussi `lmelp-streaming`, `lmelp-export` de lmelp-mobile, `lmelp-mongo` de docker-lmelp, lmelp-pap), que Watchtower installe sur le NAS, et publie une préversion de l'appli si le push la modifie ; un tag `vX.Y.Z` publie une version de l'appli. L'appli détecte elle-même les deux (voir [Installer et mettre à jour l'appli](user/installer_mettre_a_jour.md)). La publication de la liste lmelp-pap (bouton **Publier**) ne reconstruit pas l'image : son push ne touche que les CSV de `data/`, en dehors des chemins qui déclenchent `docker.yml` (voir le tableau des déclencheurs).

```mermaid
flowchart TB
    PUSH["push sur main<br/>back-office-lmelp, lmelp-mobile, docker-lmelp, lmelp-pap"]
    TAG["tag vX.Y.Z<br/>lmelp-mobile"]

    subgraph GH["GitHub"]
        CI["CI GitHub Actions<br/>images ghcr.io"]
        PREV["release app-preview<br/>APK préversion X.Y.Z+N"]
        APK["release vX.Y.Z<br/>lmelp-mobile-vX.Y.Z.apk"]
    end

    subgraph NAS["NAS Synology (Docker)"]
        WT["Watchtower"]
        BACK["lmelp backend + frontend"]
        EXPORT["lmelp-export"]
        MONGO[("MongoDB<br/>lmelp-mongo")]
        PAP["lmelp-pap"]
        STREAM["lmelp-streaming"]
    end

    subgraph PHONE["Téléphone"]
        MOB["app lmelp-mobile"]
    end

    PUSH --> CI
    PUSH -->|"préversion@@app-preview.yml, si le push lmelp-mobile touche l'appli :<br/>APK release signé X.Y.Z+N<br/>(N commits depuis le dernier tag stable) ;<br/>la release app-preview est supprimée puis recréée"| PREV
    TAG -->|"version@@release.yml : APK release signé,<br/>signature vérifiée avec apksigner"| APK
    CI -->|"nouvelles images@@images publiées sur ghcr.io,<br/>puis appel de l'API Watchtower du NAS"| WT
    WT -->|"recrée@@recrée les conteneurs<br/>avec les nouvelles images"| BACK
    WT -->|"recrée@@recrée le conteneur<br/>sur la nouvelle image"| EXPORT
    WT -->|"recrée@@recrée le conteneur mongo<br/>sur la nouvelle image lmelp-mongo"| MONGO
    WT -->|"recrée@@recrée le conteneur pap<br/>sur la nouvelle image lmelp-pap"| PAP
    WT -->|"recrée@@recrée le conteneur streaming<br/>sur la nouvelle image lmelp-streaming<br/>(3e image de la CI de back-office-lmelp)"| STREAM
    PREV -->|"nouvelle version@@détection au lancement de l'appli (badge) ;<br/>À propos : Télécharger et installer"| MOB
    APK -->|"nouvelle version@@détection au lancement de l'appli (badge) ;<br/>À propos : Télécharger et installer"| MOB
```

## Déclencheurs

Le tableau reprend chaque flux en détail.

| Flux | Déclencheur |
|---|---|
| RSS → Automatisch → back-office (`POST /api/rss/sync` puis `/api/pgx/transcription/start`) | publication d'un nouvel épisode dans le flux RSS, qu'Automatisch interroge **toutes les 15 minutes** (valeur par défaut d'un flux Automatisch, aucun intervalle configuré) |
| Ajout d'une émission absente du RSS | manuel, page **Ajouter une émission** (URL de la page radiofrance.fr) |
| Intégration d'une émission ancienne livrée par lmelp-pap (fiche `pap_remises` + audio copié dans le dossier audio de lmelp) | **manuel**, émission par émission, page **Émissions anciennes** du back-office (`/emissions-anciennes`, bouton **Intégrer**), ni Automatisch ni pap ; le back-office vérifie l'empreinte SHA-256 du fichier, crée l'épisode (`source: "pap"`, `pap_remise_id`), puis lance la transcription PGX en mode `api` (PGX injoignable : pause puis réessai, voir la ligne Transcription PGX), comme pour l'ajout depuis radiofrance.fr. pap n'écrit jamais dans `episodes`, le back-office jamais dans `pap_remises`, et il ne renomme ni ne déplace le fichier audio. Tuile d'accueil **Émissions anciennes à intégrer** (clé `pap_remises_a_integrer_count`) : fiches `pap_remises` pas encore intégrées dont le fichier est présent, lecture seule, recalculée à l'affichage de l'accueil dans le cache du dashboard (5 min, bouton **Actualiser** pour forcer, baisse aussitôt après une intégration) ; une ligne `WARNING` par fichier absent dans les logs du backend (`fiche pap <_id> : fichier absent dans …`) signale un montage `/audios-lmelp` ↔ `/app/audios` mal réglé ([castorfou/back-office-lmelp#379](https://github.com/castorfou/back-office-lmelp/pull/379)) |
| Transcription PGX (ssh/scp : envoi de l'audio, retour de la transcription) | lancée par Automatisch ou à la main ; lmelp rapatrie le `.txt` **et** le `.json` horodaté de whisper (`-oj --max-context 0`), et une transcription n'est terminée qu'avec ce `.json` : il donne les **Segments** (`episode_segments`), à partir desquels le backend repère aussitôt les **Passages** (`passages`). **À n'importe quel moment d'un cycle**, manuel ou automatique, la file relocalise PGX après un échec : PGX introuvable, elle se met en **pause**, retente **toutes les heures pendant 24 h au plus**, puis reprend au **même épisode** ; **Réessayer maintenant** reste possible depuis la page ([castorfou/back-office-lmelp#443](https://github.com/castorfou/back-office-lmelp/pull/443)) |
| Retranscription de l'archive | **manuel**, lancée une seule fois : bouton de la page **Transcriptions PGX**, qui retranscrit sur PGX tous les épisodes sans Segments (environ 19 h) ; la transcription texte de ces épisodes est **remplacée**, et un nouvel épisode arrivé pendant la passe passe juste après l'épisode en cours. Pas de notification par épisode : un bilan à la fin (« Archive retranscrite (horodatage) » ou « Retranscription de l'archive interrompue », avec les nombres de réussites, d'échecs et d'épisodes non traités) ; l'épisode nouveau transcrit pendant la passe garde sa notification habituelle |
| Écoute d'un Passage (lmelp-streaming) | **à chaque écoute** depuis l'appli ou le lecteur web du back-office : `GET /audios/<audio_rel_filename>` (l'audio tel quel, avec Range) derrière la **clé d'écoute** (`X-Lmelp-Cle` ou `?cle=`), vérifiée par le back-office (`auth_request`, `/api/cle-ecoute/verifier`) et gardée 60 s en cache. nginx, image `ghcr.io/castorfou/lmelp-streaming` (label Watchtower `com.centurylinklabs.watchtower.enable`), seule entrée exposée sur Internet par le reverse proxy DSM (`lmelp-streaming.ascot63.synology.me`) ; publié sur `127.0.0.1:${STREAMING_PORT:-8082}`, lit `AUDIO_PATH` en lecture seule, appelle `backend:8000` (`/api/cle-ecoute/verifier`, `/api/signalements`) ([castorfou/docker-lmelp#106](https://github.com/castorfou/docker-lmelp/pull/106)) |
| Clé d'écoute | **manuel**, page **Configuration mobile** du back-office : QR code que l'appli scanne (À propos → Scanner le QR code) ou clé saisie à la main ; la clé vit dans MongoDB (`parametres`) et le back-office peut l'**invalider** à tout moment |
| Signalement d'un Passage mal découpé | **manuel**, depuis le lecteur web du back-office ou de l'appli (`POST /signalements` sur lmelp-streaming, relayé au back-office `/api/signalements`, source `mobile`) ; stocké dans `signalements`, traité dans le back-office (tuile **Passages signalés**, page des signalements) et clos par une correction du Passage ou par un rejet ; l'appli garde en file les signalements qu'elle n'a pas pu envoyer |
| Avis critiques (LLM) | manuel, page **Génération Avis Critiques** |
| Babelio (Valider avec Babelio, Liaison Babelio, couvertures) | manuel uniquement (aucune requête à l'ouverture des pages), 1 requête par `BABELIO_FAIR_SEC`, empreinte Firefox ; avec le cookie reçu de Firefox (ligne suivante) |
| Cookie Babelio (Firefox du laptop → back-office, `POST /api/babelio/cookie`) | **automatique** : le **relai du cookie Babelio**, une extension Firefox, envoie le cookie du profil **connecté** à Babelio **à chaque changement**, **toutes les 10 minutes** et **au démarrage de Firefox**, sans jamais contacter Babelio ; rien n'est envoyé si Firefox n'est pas connecté. Le collage à la main reste possible. Cookie valable ~30 min (`BABELIO_COOKIE_MAX_AGE_SEC`). Un blocage (403 ou vérification humaine) n'est levé que par une nouvelle connexion à Babelio : renvoyer le même cookie ne suffit pas. L'extension est signée et installée à la main à chaque nouvelle version ([documentation](https://castorfou.github.io/back-office-lmelp/user/relai-cookie-babelio/), [castorfou/back-office-lmelp#528](https://github.com/castorfou/back-office-lmelp/pull/528)) |
| Calibre laptop → copie Drive | **continu** (Synology Drive, quelques secondes) |
| Copie Drive → back-office | lecture seule, relue dès que `metadata.db` change |
| Copie Drive → Calibre-Web-Automated | **chaque nuit à 00:05 heure de Paris** (tâche planifiée DSM, CWA seulement) |
| MongoDB + Calibre (livres lus) → `lmelp-export` → release `data-v{N}` | **toutes les heures** (`PUBLISH_INTERVAL`), publication seulement si le contenu a changé (la release est alors republiée sur place) ; immédiat avec `docker exec lmelp-export export-and-publish-release` |
| Release → app mobile | détection au lancement de l'app (point vert) ; téléchargement **manuel** (À propos → Vérifier les mises à jour) |
| Nouvelle version de code | push sur `main` → CI → images ghcr.io → Watchtower recrée les conteneurs : back-office (back-office-lmelp), `lmelp-export` (lmelp-mobile), `lmelp-streaming` (3e image de back-office-lmelp, `docker-publish.yml`, ajoutée à l'appel Watchtower `IMAGES`), `mongo` sur l'image `lmelp-mongo` (docker-lmelp, `build-mongo-image.yml` : push touchant `mongodb.Dockerfile`, `scripts/` ou `config/mongod.conf`), `lmelp-pap` (lmelp-pap, `docker.yml` : push touchant `src/**`, `pyproject.toml`, `uv.lock`, `README.md`, `Dockerfile`, `.dockerignore`, le workflow ou `scripts/fumee_image.sh`, donc pas une publication de la liste, qui ne touche que `data/`) |
| Préversion de l'appli → release `app-preview` | push sur `main` qui touche l'appli (`app-preview.yml`), APK `X.Y.Z+N` ; rien si aucun commit depuis le dernier tag |
| Version de l'appli → release `vX.Y.Z` | tag `vX.Y.Z` (`release.yml`) |
| Release de l'appli → app mobile | détection au lancement de l'app (badge) ; installation **manuelle** (À propos → Télécharger et installer) |
| Sources de lmelp-pap (INA, Wayback Machine, radiofrance.fr, MongoDB lmelp) | **manuel**, aucune tâche planifiée : une collecte par source (`lmelp-pap emissions`), mise en cache et pas relancée une fois terminée, sauf `--refresh` ; MongoDB : `masque_et_la_plume.episodes` en lecture seule (émissions vérifiées) ; les écritures de pap, arbitrages compris, vont dans les collections `pap_*` (ligne suivante) |
| Fichiers audio (volume Docker du NAS) | back-office : `/volume1/docker/lmelp/audios` (`AUDIO_PATH`), intégraux valides des émissions, écrits à chaque téléchargement audio, lus en lecture seule par lmelp-streaming ; lmelp-pap : `/volume1/docker/lmelp/pap/audios` (`PAP_PATH_HOTE`, monté sur `/data`, qui contient aussi `cache/`, `processed/`, `logs/` et `depot/`, clone git de la publication), enregistrements rapatriés, avec le dossier du back-office monté sur `/audios-lmelp` pour la mise à disposition ; `cache/` et `processed/` de pap amorcés à la main depuis le dépôt lmelp-pap |
| lmelp-pap ↔ MongoDB (collections `pap_*`) | pap reçoit `MONGO_URI=mongodb://mongo:27017` et `MONGO_DB` (`masque_et_la_plume` par défaut) : ses collections `pap_*` (maturité des enregistrements, vérification des URL des intégraux, ADR 0004 de lmelp-pap ; arbitrages, [castorfou/lmelp-pap#65](https://github.com/castorfou/lmelp-pap/issues/65), après un import unique des arbitrages existants par `lmelp-pap arbitrages importer` ; fiches `pap_remises`) sont dans la base `masque_et_la_plume` du service `mongo` ; vérification des URL **manuelle**, page `/liste` de pap, bouton **Vérifier les URL des intégraux** (`POST /api/verifications`) |
| lmelp-pap → back-office (mise à disposition d'un enregistrement) | **manuel**, bouton **Mettre à disposition de lmelp** de pap : copie de `pap/audios/<année>/<nom>` vers `audios/<année>/<nom>` du back-office (dossier `AUDIO_PATH`, monté sur `/audios-lmelp` dans pap et sur `/app/audios` dans le backend) et fiche dans la collection `pap_remises` ([castorfou/docker-lmelp#102](https://github.com/castorfou/docker-lmelp/pull/102)) |
| lmelp-pap → dépôt GitHub `castorfou/lmelp-pap` | **manuel**, bouton **Publier** de l'appli : commit des CSV de la liste dans le clone `/data/depot` du conteneur (`/volume1/docker/lmelp/pap/depot` sur le NAS), push sur `main` (commit `chore(data): publication depuis le NAS`) avec `PAP_GH_TOKEN`, jeton fine-grained propre à pap (contents:write sur lmelp-pap seul), distinct du `GH_TOKEN` de `lmelp-export` ([castorfou/docker-lmelp#104](https://github.com/castorfou/docker-lmelp/pull/104)) |
| lmelp-pap → navigateur | appli web sur le réseau local uniquement : `https://pap.lmelp.ascot63.synology.me` (reverse proxy DSM, port 8085 du NAS, 8090 dans le conteneur) |
| Notifications ntfy | Automatisch : nouvel épisode ; back-office : chaque étape traitée, dont l'intégration d'une émission ancienne (préfixe `pap`, « Nouvel épisode Le Masque et la Plume intégré — jj/mm/aa », message = titre de l'épisode), l'alerte « PGX injoignable — transcription en attente » (**une fois par attente**, au démarrage d'un cycle automatique comme quand PGX se perd en cours de cycle), le bilan de fin de la retranscription de l'archive (voir la ligne correspondante) ; `lmelp-export` : nouvelles données publiées, premier échec, puis rétablissement ; lmelp-pap : résultat de chaque publication (titres `pap - …`), même topic (`NTFY_SERVER_URL` / `NTFY_TOPIC`) |
| Sauvegarde MongoDB | **hebdomadaire** (anacron dans `lmelp-mongo`, horaires en UTC) |

!!! note "La release `data-v{N}` est republiée sur place"
    `N` est la version du schéma de la base, pas un numéro de publication : la date réelle de la dernière publication est `export_datetime` dans `metadata.json`, pas la date de la release. Détails dans [Mise à jour d'un épisode](user/mise_a_jour_episode.md#mettre-a-jour-la-base-depuis-lapplication).
