# lmelp-mobile

Application Android hors ligne pour consulter le contenu de l'émission Le Masque et la Plume. L'appli et ses données évoluent et se distribuent séparément.

## Language

### Appli

**Version de l'appli** :
Release publiée de l'APK, identifiée par un numéro `X.Y.Z` stable. Le mot « version » employé seul désigne toujours celle-ci.
_Avoid_ : release, build

**Préversion** :
APK release publié automatiquement à chaque merge dans `main` qui touche l'appli, numéroté `X.Y.Z+N` (N commits depuis la version X.Y.Z). Une seule à la fois, sur la pré-release `app-preview`. Ce n'est pas une version : ses commits restent « Pas encore publié ».
_Avoid_ : nightly, build de dev, version beta

**Contenu d'une version** :
Les commits compris entre la version de l'appli précédente (non comprise) et celle-ci (comprise). Tout ce qui précède la première version (0.9.0) en fait partie.

**Pas encore publié** :
Commits postérieurs à la dernière version de l'appli, qui n'appartiennent encore à aucune version.
_Avoid_ : unreleased, version en cours

**Historique** :
Liste des commits de l'appli, regroupés par version, telle qu'affichée dans l'écran À propos.
_Avoid_ : changelog

### Données

**Export** :
Instantané daté des données du Masque et la Plume, produit depuis la base source et distribué à l'appli.
_Avoid_ : version des données, version de la base

**Schéma** :
Numéro de structure de la base de données embarquée. Un export n'est compatible qu'avec les appli du même schéma.
_Avoid_ : version de la base, user_version

**Passage** :
Portion de l'audio intégral d'une émission où les critiques parlent d'un livre, bornée en millisecondes. Un livre peut avoir plusieurs Passages dans une même émission (deux coups de cœur séparés dans le temps) ; ils se distinguent par leur début. Découpé par back-office-lmelp, servi par lmelp-streaming derrière la clé d'écoute (contrat #195).
_Avoid_ : extrait, segment (un Segment est une unité de la transcription, côté back-office)

**Passage vérifié** :
Passage dont les bornes ont été confirmées dans le back-office : figé à la main, ou dont l'émission a été validée. Rond ▶ doré sur les fiches. Le lecteur ne propose pas de le signaler.
_Avoid_ : Passage validé (la validation porte sur l'émission), Passage figé (un seul des deux cas)

**Clé d'écoute** :
Adresse publique de lmelp-streaming et clé, partagées par tous les auditeurs, qui ouvrent l'écoute des Passages. Remise par le QR code `lmelp://ecoute?base=…&cle=…` de la page « Configuration mobile » de lmelp, scanné avec l'appareil photo ou depuis le bouton « Scanner le QR code » de l'écran À propos, ou saisie à la main ; gardée sur le téléphone, invalidable à tout moment depuis lmelp.
_Avoid_ : token, mot de passe

**Lecteur de Passages** :
Barre fixée en bas d'écran qui joue un Passage (recul de 10 s, lecture/pause, avance de 10 s, position, fermer) et survit à la navigation entre écrans. Le recul s'arrête au début du Passage ; l'avance au-delà de la fin termine le Passage. L'écoute continue écran éteint ; la notification média reprend recul et avance de 10 s, lecture/pause et « Fermer ».
_Avoid_ : player, mini-lecteur

**Rond ▶** :
Bouton rond devant un livre ou une émission dont le Passage est écoutable, affiché seulement avec une clé d'écoute. Dans une liste de livres, il se trouve dans une zone d'action à droite de la carte et vaut pour tous les Passages du livre (doré s'ils sont tous vérifiés). Il suit le Lecteur de Passages : ▶ si son Passage n'est pas en cours de lecture, ⏸ pendant la lecture, spinner pendant le chargement. Un tap lance le Passage depuis le début, ou met en pause et reprend s'il est déjà dans le lecteur. Doré si le Passage est vérifié. Sur la fiche émission, un livre a une ligne et un rond, qui lance son premier Passage de l'émission ; sur la fiche livre, une émission a un rond (doré si tous ses Passages du livre sont vérifiés) et une ligne de bornes par Passage.
_Avoid_ : bouton play, bouton écouter

**Passages d'un livre** :
Tous les Passages d'un même livre, dans toutes les émissions où il a été présenté (un ou plusieurs par émission). Le rond ▶ d'un livre dans une liste (Palmarès, OnKindle, Recommandations, Auteur) les lit à la suite, du plus long au plus court, à égalité du plus récent au plus ancien. Doré seulement si tous sont vérifiés.
_Avoid_ : playlist

**Passage suivant** :
Passage proposé (jamais enchaîné automatiquement, sauf depuis la fiche livre) à la fin du Passage écouté. Depuis la fiche émission, c'est le suivant dans l'ordre chronologique de l'émission, tous livres confondus (y compris un second Passage du même livre). Depuis le rond ▶ d'un livre dans une liste, c'est un autre Passage du même livre (voir Passages d'un livre). Depuis le rond d'une émission sur la fiche livre, les Passages du livre dans cette émission s'enchaînent sans pause, dans l'ordre chronologique, comme s'il n'y en avait qu'un ; chacun reste un Passage distinct pour le lecteur (position, recul, signalement).
_Avoid_ : prochain extrait, piste suivante

**Signalement** :
Remarque anonyme d'un auditeur sur un Passage mal découpé (début trop tôt, fin trop tôt, déborde, mauvais livre, autre), avec l'instant écouté et un commentaire facultatif, envoyée à lmelp-streaming pour le back-office.
_Avoid_ : rapport, ticket, feedback

**File d'envoi des signalements** :
Signalements gardés sur le téléphone faute d'avoir pu partir (pas de réseau, 429, 502/503/504), renvoyés dès qu'un réseau revient avec la clé d'écoute du moment. Une réponse définitive (400, 403, 404, 500…) les en retire, avec un message à la prochaine ouverture.
_Avoid_ : outbox, file d'attente
