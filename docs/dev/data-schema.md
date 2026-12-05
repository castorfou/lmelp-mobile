# Schéma SQLite — lmelp.db

Base de données SQLite embarquée dans l'APK, générée par `scripts/export_mongo_to_sqlite.py` depuis MongoDB `masque_et_la_plume`.

## Conventions

- **IDs** : Strings (conversion depuis ObjectId MongoDB)
- **Dates** : Strings ISO 8601 (`YYYY-MM-DDTHH:MM:SSZ`)
- **Notes** : REAL (1.0 à 10.0)
- **Booléens** : INTEGER (0 ou 1)
- **Durées** : INTEGER (secondes)

## Tables

### `emissions`

Émissions de Le Masque et la Plume (émissions enrichies avec critiques et avis).

```sql
CREATE TABLE emissions (
    id              TEXT PRIMARY KEY,   -- ObjectId MongoDB comme string
    episode_id      TEXT NOT NULL,      -- Référence vers episodes.id
    date            TEXT NOT NULL,      -- ISO 8601
    duree           INTEGER,            -- Durée en secondes
    animateur_id    TEXT,               -- Référence vers critiques.id (nullable)
    nb_avis         INTEGER DEFAULT 0,  -- Nombre d'avis (précalculé)
    has_summary     INTEGER DEFAULT 0,  -- A un résumé LLM (0/1)
    created_at      TEXT,
    updated_at      TEXT
);
```

### `episodes`

Épisodes radio bruts (source RadioFrance).

```sql
CREATE TABLE episodes (
    id              TEXT PRIMARY KEY,
    titre           TEXT NOT NULL,
    date            TEXT,               -- ISO 8601
    description     TEXT,
    url             TEXT,               -- URL RadioFrance
    duree           INTEGER,            -- Durée en secondes
    masked          INTEGER DEFAULT 0,  -- Épisode masqué (0/1)
    audio_rel_filename TEXT             -- Chemin relatif de l'audio intégral (issue #197)
);
```

`audio_rel_filename` est un chemin relatif (ex. `2026/24613-15.11.2026-ITEMA_….m4a`), jamais une URL : la SQLite est publique. L'appli construit l'URL de lecture avec l'adresse de lmelp-streaming réglée dans l'appli (contrat #195).

### `livres`

Livres discutés dans les émissions.

```sql
CREATE TABLE livres (
    id              TEXT PRIMARY KEY,
    titre           TEXT NOT NULL,
    auteur_id       TEXT,               -- Référence vers auteurs.id
    auteur_nom      TEXT,               -- Dénormalisé pour éviter jointures
    editeur         TEXT,
    url_babelio     TEXT,
    url_cover       TEXT,               -- URL directe de l'image de couverture (CDN Babelio ou Amazon)
    created_at      TEXT,
    updated_at      TEXT
);
```

### `auteurs`

Auteurs des livres.

```sql
CREATE TABLE auteurs (
    id              TEXT PRIMARY KEY,
    nom             TEXT NOT NULL,
    url_babelio     TEXT
);
```

### `critiques`

Les critiques et chroniqueurs de l'émission (25 personnes).

```sql
CREATE TABLE critiques (
    id              TEXT PRIMARY KEY,
    nom             TEXT NOT NULL,
    animateur       INTEGER DEFAULT 0,  -- Est animateur (0/1)
    nb_avis         INTEGER DEFAULT 0   -- Nombre total d'avis (précalculé)
);
```

### `avis`

Avis individuels des critiques sur les livres lors des émissions.

```sql
CREATE TABLE avis (
    id              TEXT PRIMARY KEY,
    emission_id     TEXT NOT NULL,      -- Référence vers emissions.id
    livre_id        TEXT NOT NULL,      -- Référence vers livres.id
    critique_id     TEXT NOT NULL,      -- Référence vers critiques.id
    note            REAL,               -- Note 1-10 (nullable)
    commentaire     TEXT,
    -- Données dénormalisées (pour éviter jointures coûteuses)
    livre_titre     TEXT,
    auteur_nom      TEXT,
    critique_nom    TEXT,
    -- Qualité de l'extraction
    match_phase     INTEGER,            -- 1=exact, 2=partial, 3=similarité, null=non-matché
    -- Section dans l'émission
    section         TEXT,               -- "programme" | "coup_de_coeur" | null
    created_at      TEXT
);
```

⚠️ **Avis orphelins ignorés à l'export** (issue #127) : un `avis` MongoDB dont `emission_oid`/`livre_oid`/`critique_oid` ne référence plus aucun document existant (ex: après une fusion de doublons de livres côté back-office-lmelp) est exclu de l'export avec un log `WARNING`, plutôt que de faire échouer tout l'export via `FOREIGN KEY constraint failed`.

⚠️ **Plusieurs avis possibles pour un même couple (critique, livre)** (issue #140) : rien n'impose l'unicité de `(critique_id, livre_id)`. Un critique peut parler d'un livre en coup de cœur, puis le noter à nouveau quand ce livre passe au programme d'une émission ultérieure. Exemple : Beigbeder et « Le voyant d'Étampes », noté 9 le 29/08/2021 puis le 31/10/2021. Toute liste d'avis côté app doit donc utiliser `avis.id` comme clé (`LazyColumn(key = ...)`), jamais `livre_id`. Une clé dupliquée fait planter Compose au moment où le second item devient visible.

### `emission_livres`

Table de jointure émission ↔ livres discutés.

```sql
CREATE TABLE emission_livres (
    emission_id     TEXT NOT NULL,
    livre_id        TEXT NOT NULL,
    PRIMARY KEY (emission_id, livre_id),
    FOREIGN KEY (emission_id) REFERENCES emissions(id),
    FOREIGN KEY (livre_id) REFERENCES livres(id)
);
```

### `passages`

Passages (issue #197, contrat #195) : portion de l'audio intégral d'un épisode où les critiques parlent d'un livre. Collection MongoDB `passages`, écrite par back-office-lmelp.

```sql
CREATE TABLE passages (
    episode_id  TEXT NOT NULL,          -- Référence vers episodes.id
    livre_id    TEXT NOT NULL,          -- Référence vers livres.id
    debut_ms    INTEGER NOT NULL,       -- Début, en ms dans l'audio de l'épisode
    fin_ms      INTEGER NOT NULL,       -- Fin, en ms
    origine     TEXT,                   -- 'auto' | 'corrige'
    verifie     INTEGER NOT NULL DEFAULT 0, -- 1 = Passage vérifié (schéma 11, issue #211)
    PRIMARY KEY (episode_id, livre_id, debut_ms),
    FOREIGN KEY (episode_id) REFERENCES episodes(id),
    FOREIGN KEY (livre_id) REFERENCES livres(id)
);
CREATE INDEX index_passages_livre_id ON passages(livre_id);
```

- Seuls les Passages **avec `livre_oid` et non supprimés** sont exportés : un Passage sans livre attend une validation dans le back-office.
- Clé naturelle `(episode_id, livre_id, debut_ms)` (schéma 12, issue #217) : un livre peut avoir plusieurs Passages dans une émission (deux coups de cœur séparés). Un doublon exact de la clé est écarté avec un `WARNING`. L'`_id` MongoDB n'est pas exporté : le back-office recalcule les Passages d'un épisode à chaque écriture.
- Passages orphelins (épisode ou livre absent de l'export) : exclus avec un `WARNING`, comme les avis.
- Une correction de Passage dans le back-office n'atteint l'appli qu'au prochain export publié. La table entre dans `content_hash`.
- `verifie` (issue #211) : 1 si le Passage est figé (`passages.fige`) ou si son épisode a `passages_valides_le` non nul. Même règle que back-office-lmelp ([#446](https://github.com/castorfou/back-office-lmelp/issues/446)), qui ne la stocke pas : l'export la recalcule.

### `palmares`

**Table précalculée** à l'export. Livres classés par note moyenne.

```sql
CREATE TABLE palmares (
    rank                INTEGER NOT NULL,   -- Rang (1 = meilleure note)
    livre_id            TEXT PRIMARY KEY,
    titre               TEXT NOT NULL,
    auteur_nom          TEXT,
    note_moyenne        REAL NOT NULL,      -- Moyenne des notes
    nb_avis             INTEGER NOT NULL,   -- Nombre d'avis avec note
    nb_critiques        INTEGER NOT NULL,   -- Nombre de critiques distincts
    calibre_in_library  INTEGER DEFAULT 0, -- Livre présent dans Calibre (0/1)
    calibre_lu          INTEGER DEFAULT 0, -- Lu dans Calibre (0/1)
    calibre_rating      REAL,              -- Note personnelle Calibre (1-10, nullable)
    date_lecture        TEXT,              -- Date de lecture ISO YYYY-MM-DD (depuis Calibre custom_column_3)
    FOREIGN KEY (livre_id) REFERENCES livres(id)
);
```

**Colonne `date_lecture`** : extraite depuis le champ Commentaire (`custom_column_3`) de Calibre via une regex `\b(\d{2})/(\d{2})/(\d{4})\b`. La date est convertie du format `DD/MM/YYYY` vers `YYYY-MM-DD` pour permettre un tri correct en SQLite.

### `recommendations`

**Table précalculée** à l'export. Recommandations SVD collaborative filtering.

> **Filtrage dans l'app** : l'écran Conseils effectue un LEFT JOIN avec `palmares` pour exclure les livres déjà lus (`calibre_in_library = 1 AND calibre_lu = 1`). Voir `RecommendationsDao.getRecommandationsNonLues()`.

```sql
CREATE TABLE recommendations (
    rank            INTEGER NOT NULL,   -- Rang de recommandation
    livre_id        TEXT NOT NULL,
    titre           TEXT NOT NULL,
    auteur_nom      TEXT,
    score_hybride   REAL NOT NULL,      -- Score final (70% SVD + 30% masque_mean)
    svd_predict     REAL,               -- Prédiction SVD pure
    masque_mean     REAL,               -- Moyenne avis Masque et la Plume
    masque_count    INTEGER,            -- Nb avis Masque
    PRIMARY KEY (livre_id),
    FOREIGN KEY (livre_id) REFERENCES livres(id)
);
```

### `avis_critiques`

Résumés LLM des émissions (générés par back-office-lmelp).

```sql
CREATE TABLE avis_critiques (
    id              TEXT PRIMARY KEY,
    emission_id     TEXT NOT NULL,      -- Référence vers emissions.id (via episode)
    episode_title   TEXT,
    episode_date    TEXT,
    summary         TEXT,               -- HTML table avec les avis détaillés
    animateur       TEXT,
    critiques_json  TEXT,               -- JSON array des critiques présents
    FOREIGN KEY (emission_id) REFERENCES emissions(id)
);
```

### `search_index` (FTS4)

**Index full-text** pour la recherche. Table virtuelle SQLite FTS4.

```sql
CREATE VIRTUAL TABLE search_index USING fts4(
    type,            -- 'emission' | 'livre' | 'auteur' | 'critique'
    ref_id,          -- ID de l'entité référencée (TEXT)
    content,         -- Texte normalisé sans accents (indexé pour MATCH)
    display_content, -- Texte original avec accents (affiché dans l'UI)
    notindexed=type,
    notindexed=ref_id,
    notindexed=display_content
);
```

⚠️ **Syntaxe MATCH** : s'applique au nom de la table, pas à un alias de colonne :
```sql
WHERE search_index MATCH ?   -- ✅ correct
WHERE si.search_index MATCH ?  -- ❌ invalide (search_index est le nom de la table)
```

**Contenu indexé par type :**
- `emission` : titre de l'épisode + description
- `livre` : titre + auteur_nom + editeur
- `auteur` : nom
- `critique` : nom + variantes

### `onkindle`

**Table précalculée** à l'export. Livres présents sur la liseuse Kindle (tag `onkindle` dans Calibre), avec enrichissement depuis MongoDB (avis, palmares).

> **Filtre virtual library** : si `LMELP_CALIBRE_VIRTUAL_LIBRARY` est défini dans `.env` (ex: `guillaume`), seuls les livres portant ce tag Calibre en plus de `onkindle` sont inclus.
> **Fallback avis** : les livres présents dans Calibre mais non encore au palmarès (coups de cœur, nb_avis < 2) reçoivent leur note depuis la table `avis` directement.

```sql
CREATE TABLE onkindle (
    livre_id        TEXT NOT NULL PRIMARY KEY,  -- Correspondance avec livres.id si discuté au Masque
    titre           TEXT NOT NULL,
    auteur_nom      TEXT,                        -- Depuis livres.auteur_nom ou Calibre (fallback)
    url_babelio     TEXT,                        -- NULL si non discuté au Masque
    url_cover       TEXT,                        -- URL directe de l'image de couverture
    calibre_lu      INTEGER NOT NULL DEFAULT 0, -- Lu sur Kindle (0/1), depuis Calibre custom column
    calibre_rating  REAL,                        -- Note personnelle Calibre (1-10, nullable)
    note_moyenne    REAL,                        -- Note Masque et la Plume (NULL si non discuté)
    nb_avis         INTEGER NOT NULL DEFAULT 0, -- Nombre d'avis Masque (0 si non discuté)
    en_cours_lecture INTEGER NOT NULL DEFAULT 0, -- Progression KOReader en cours (0/1), voir ci-dessous
    cover           BLOB                         -- Vignette JPEG Calibre, seulement si url_cover est NULL (issue #145)
);
```

**Logique de construction (`build_onkindle_table`) :**
1. Interroge Calibre pour récupérer les livres avec tag `onkindle` (+ tag vlib si configuré)
2. Croise avec `palmares` (par titre normalisé, insensible aux accents et apostrophes typographiques) pour `note_moyenne` / `nb_avis`
3. Si le livre n'est pas dans `palmares` : fallback sur `avis` (moyenne + count)
4. Croise avec `livres` pour `url_babelio`, `url_cover` et `auteur_nom`
5. Si `auteur_nom` est NULL après croisement : utilise l'auteur depuis Calibre
6. Si `url_cover` est NULL (livre absent de la base Masque) : `cover` reçoit la vignette Calibre (voir ci-dessous)

> **`en_cours_lecture` (issue #131)** : calculé depuis la colonne custom Calibre `ko_progfloat`
> (progression KOReader précise, 0.0 à 1.0) — `en_cours_lecture = 1` ssi `0 < ko_progfloat < 1`
> (exclut jamais-ouvert `NULL`/`0.0` et terminé `1.0`). Distinct de `calibre_lu` : un livre
> peut avoir `Read = false` dans Calibre (case à cocher standard, non mise à jour tant que la
> lecture n'est pas terminée) tout en ayant une progression KOReader en cours. Côté app, un
> livre avec `en_cours_lecture = 1` est épinglé automatiquement sur l'écran "Sur ma liseuse"
> (voir `OnKindleViewModel.loadOnKindle()`), désépinglable manuellement de façon durable via
> `UserPreferencesRepository.autoPinDismissed` (DataStore).

**Tri dans l'app :** le tri alphabétique est effectué en Kotlin via `java.text.Collator(Locale.FRENCH, PRIMARY)` (SQLite ne gère pas les accents correctement pour le français).

### `calibre_hors_masque`

**Table précalculée** à l'export. Livres lus dans Calibre mais **non discutés au Masque et la Plume**.

```sql
CREATE TABLE calibre_hors_masque (
    id             TEXT PRIMARY KEY,   -- Titre normalisé (slug, identifiant stable)
    titre          TEXT NOT NULL,
    auteur_nom     TEXT,               -- Depuis Calibre (peut différer de livres.auteur_nom)
    calibre_rating REAL,              -- Note personnelle Calibre (1-10, nullable)
    date_lecture   TEXT,              -- Date de lecture ISO YYYY-MM-DD (nullable)
    date_debut_lecture TEXT,          -- Date de début de lecture KOReader (nullable)
    cover          BLOB               -- Vignette JPEG de la couverture Calibre (nullable, issue #145)
);
```

**Logique de construction (`build_calibre_hors_masque_table`) :**
1. Charge tous les livres Calibre de la virtual library (`calibre_lu = 1`)
2. Exclut ceux dont le titre normalisé est déjà dans `palmares`
3. Dédoublonne par titre normalisé (un livre peut avoir plusieurs auteurs dans Calibre)
4. Récupère `calibre_rating` et `date_lecture` (même logique que `import_calibre_data`)
5. Calcule la vignette `cover` depuis le `cover.jpg` Calibre (voir ci-dessous)

> **Vignettes de couverture Calibre (issue #145)** : ces livres n'ont pas d'`url_cover` Babelio.
> `make_cover_thumbnail` lit `<dossier de metadata.db>/<books.path>/cover.jpg`, le réduit à
> 225 px de large (taille des couvertures Babelio, jamais agrandi), JPEG qualité 75, soit
> environ 12 Ko par livre. `cover` reste NULL si le fichier est absent : c'est le cas quand
> l'export ne voit que `metadata.db` sans le reste de la bibliothèque (un `WARNING` le signale).
> Côté app, `BookListCard(coverData = ...)` affiche ce `ByteArray` via Coil à défaut d'`urlCover`.

**Affichage dans l'app :**
- **Mon Palmarès** (mode PERSONNEL) : mélangés avec les livres du Masque dans le même flux de tri (note ou date), non cliquables, avec la vignette Calibre en couverture. Chip "Hors Masque" (persistant via DataStore) permet de les masquer.
- **Page auteur** : section "Lus hors Masque" si `auteur_nom` correspond.

### `db_metadata`

Métadonnées de la base (version, date d'export).

```sql
CREATE TABLE db_metadata (
    key     TEXT PRIMARY KEY,
    value   TEXT NOT NULL
);

-- Valeurs insérées à l'export :
-- ('version', '1755600000')       -- timestamp Unix, PAS PRAGMA user_version (voir CLAUDE.md)
-- ('content_hash', 'a3f5...')     -- empreinte SHA-256 du contenu métier (issue #128)
-- ('export_date', '2026-03-05')   -- Date lisible
-- ('source_db', 'masque_et_la_plume')
-- ('nb_emissions', '173')
-- ('nb_livres', '1615')
-- ('nb_avis', '4100')
```

⚠️ `content_hash` (issue #128) ne change que si le contenu métier exporté diffère réellement du dernier export publié — `version` n'avance que dans ce cas, pour éviter que l'app ne détecte une "mise à jour disponible" à chaque export périodique (toutes les heures, issue #153) même sans nouvelle donnée. Voir `compute_content_hash()` dans `scripts/export_mongo_to_sqlite.py`.

## Index

```sql
-- Performances de navigation
CREATE INDEX idx_avis_emission ON avis(emission_id);
CREATE INDEX idx_avis_livre ON avis(livre_id);
CREATE INDEX idx_avis_critique ON avis(critique_id);
CREATE INDEX idx_emission_livres_emission ON emission_livres(emission_id);
CREATE INDEX idx_emission_livres_livre ON emission_livres(livre_id);
CREATE INDEX idx_livres_auteur ON livres(auteur_id);
CREATE INDEX idx_emissions_date ON emissions(date DESC);
CREATE INDEX idx_palmares_rank ON palmares(rank);
CREATE INDEX idx_recommendations_rank ON recommendations(rank);
```

## Correspondance MongoDB → SQLite

| Collection MongoDB | Table SQLite | Transformations |
|-------------------|--------------|-----------------|
| `emissions` | `emissions` | Calcul `nb_avis`, `has_summary` |
| `episodes` | `episodes` | Direct (+ `audio_rel_filename`) |
| `livres` | `livres` | Ajout `auteur_nom` (jointure auteurs) |
| `auteurs` | `auteurs` | Direct |
| `critiques` | `critiques` | Ajout `nb_avis` (précalculé) |
| `avis` | `avis` | Conversion String IDs, dénormalisation noms |
| `avis_critiques` | `avis_critiques` | Conversion `metadata_source` → colonnes |
| `passages` | `passages` | Sans livre ou supprimés exclus, `episode_oid` → `episode_id`, `verifie` calculé (`fige` ou `episodes.passages_valides_le`) |
| Calculé | `palmares` | AVG(note) GROUP BY livre |
| Calculé | `recommendations` | SVD sur matrice avis |
| Calculé | `search_index` | FTS5 sur tous les textes |
| Calculé | `emission_livres` | Jointure avis → (emission, livre) pairs |
| Calibre + MongoDB | `onkindle` | Croisement tag Calibre + palmares/avis |

## Taille estimée

| Table | Lignes | Taille estimée |
|-------|--------|---------------|
| emissions | 173 | ~100 KB |
| episodes | 227 | ~500 KB |
| livres | 1615 | ~300 KB |
| auteurs | 1114 | ~100 KB |
| critiques | 25 | ~5 KB |
| avis | 4100+ | ~2 MB |
| avis_critiques | 175 | ~5 MB |
| palmares | ~800 | ~100 KB |
| recommendations | ~500 | ~50 KB |
| search_index | ~3500 | ~500 KB |
| onkindle | ~28 | ~5 KB |
| **Total** | | **~9-12 MB** |
