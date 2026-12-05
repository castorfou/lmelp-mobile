#!/usr/bin/env python3
"""
Export MongoDB masque_et_la_plume → SQLite pour lmelp-mobile.

Usage:
    python export_mongo_to_sqlite.py --output app/src/main/assets/lmelp.db
    python export_mongo_to_sqlite.py --verify lmelp.db
    python export_mongo_to_sqlite.py --help
"""

from __future__ import annotations

import hashlib
import io
import json
import logging
import re
import sqlite3
import time
import unicodedata
from datetime import datetime
from pathlib import Path
from typing import Any

import click
from bson import ObjectId
from dotenv import load_dotenv
from PIL import Image
from pymongo import MongoClient


# Charge les variables depuis scripts/.env si présent (sans écraser les vars d'env existantes)
load_dotenv(Path(__file__).parent / ".env")


logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
logger = logging.getLogger(__name__)

MONGO_DB = "masque_et_la_plume"

# Doit correspondre à @Database(version=N) dans LmelpDatabase.kt.
# v7 : ajout date_debut_lecture dans palmares et calibre_hors_masque (issue #100)
# v8 : ajout en_cours_lecture dans onkindle (issue #131)
# v9 : ajout cover (vignette JPEG) dans calibre_hors_masque et onkindle (issue #145)
# v10 : ajout passages et episodes.audio_rel_filename (issue #197)
# v11 : ajout passages.verifie (issue #211)
# v12 : clé de passages (episode_id, livre_id, debut_ms) : plusieurs Passages d'un
#       même livre dans une émission (issue #217)
ROOM_VERSION = 12

_LMELP_DATABASE_KT = (
    Path(__file__).parent.parent
    / "app/src/main/java/com/lmelp/mobile/data/db/LmelpDatabase.kt"
)


def _check_room_version_consistency() -> None:
    """Vérifie que ROOM_VERSION correspond à version=N dans LmelpDatabase.kt."""
    if not _LMELP_DATABASE_KT.exists():
        return  # hors devcontainer (CI sans Android SDK), on skip
    text = _LMELP_DATABASE_KT.read_text()
    m = re.search(r"version\s*=\s*(\d+)", text)
    if not m:
        raise SystemExit(
            f"Impossible de lire la version Room dans {_LMELP_DATABASE_KT}"
        )
    kt_version = int(m.group(1))
    if kt_version != ROOM_VERSION:
        raise SystemExit(
            f"ROOM_VERSION ({ROOM_VERSION}) dans le script d'export "
            f"≠ version={kt_version} dans LmelpDatabase.kt.\n"
            "Mettre à jour ROOM_VERSION dans ce script avant de regénérer lmelp.db."
        )


# ---------------------------------------------------------------------------
# MongoDB helpers
# ---------------------------------------------------------------------------


def str_id(val: Any) -> str:
    """Convert ObjectId or string to string."""
    if isinstance(val, ObjectId):
        return str(val)
    return str(val) if val is not None else ""


def iso_date(val: Any) -> str | None:
    """Convert datetime or string to ISO 8601 string."""
    if val is None:
        return None
    if isinstance(val, datetime):
        return val.strftime("%Y-%m-%dT%H:%M:%SZ")
    return str(val)


# ---------------------------------------------------------------------------
# SQLite schema
# ---------------------------------------------------------------------------

SCHEMA_SQL = """
PRAGMA journal_mode = WAL;
PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS episodes (
    id          TEXT NOT NULL PRIMARY KEY,
    titre       TEXT NOT NULL,
    date        TEXT,
    description TEXT,
    url         TEXT,
    duree       INTEGER,
    masked      INTEGER NOT NULL DEFAULT 0,
    audio_rel_filename TEXT
);

CREATE TABLE IF NOT EXISTS emissions (
    id           TEXT NOT NULL PRIMARY KEY,
    episode_id   TEXT NOT NULL,
    date         TEXT NOT NULL,
    duree        INTEGER,
    animateur_id TEXT,
    nb_avis      INTEGER NOT NULL DEFAULT 0,
    has_summary  INTEGER NOT NULL DEFAULT 0,
    created_at   TEXT,
    updated_at   TEXT,
    FOREIGN KEY (episode_id) REFERENCES episodes(id)
);

CREATE TABLE IF NOT EXISTS auteurs (
    id          TEXT NOT NULL PRIMARY KEY,
    nom         TEXT NOT NULL,
    url_babelio TEXT
);

CREATE TABLE IF NOT EXISTS livres (
    id          TEXT NOT NULL PRIMARY KEY,
    titre       TEXT NOT NULL,
    auteur_id   TEXT,
    auteur_nom  TEXT,
    editeur     TEXT,
    url_babelio TEXT,
    url_cover   TEXT,
    created_at  TEXT,
    updated_at  TEXT,
    FOREIGN KEY (auteur_id) REFERENCES auteurs(id)
);

CREATE TABLE IF NOT EXISTS critiques (
    id        TEXT NOT NULL PRIMARY KEY,
    nom       TEXT NOT NULL,
    animateur INTEGER NOT NULL DEFAULT 0,
    nb_avis   INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS avis (
    id           TEXT NOT NULL PRIMARY KEY,
    emission_id  TEXT NOT NULL,
    livre_id     TEXT NOT NULL,
    critique_id  TEXT NOT NULL,
    note         REAL,
    commentaire  TEXT,
    livre_titre  TEXT,
    auteur_nom   TEXT,
    critique_nom TEXT,
    match_phase  INTEGER,
    section      TEXT,
    created_at   TEXT,
    FOREIGN KEY (emission_id) REFERENCES emissions(id),
    FOREIGN KEY (livre_id)    REFERENCES livres(id),
    FOREIGN KEY (critique_id) REFERENCES critiques(id)
);

CREATE TABLE IF NOT EXISTS emission_livres (
    emission_id TEXT NOT NULL,
    livre_id    TEXT NOT NULL,
    PRIMARY KEY (emission_id, livre_id),
    FOREIGN KEY (emission_id) REFERENCES emissions(id),
    FOREIGN KEY (livre_id)    REFERENCES livres(id)
);

CREATE TABLE IF NOT EXISTS avis_critiques (
    id             TEXT NOT NULL PRIMARY KEY,
    emission_id    TEXT,
    episode_title  TEXT,
    episode_date   TEXT,
    summary        TEXT,
    animateur      TEXT,
    critiques_json TEXT
);

CREATE TABLE IF NOT EXISTS palmares (
    rank                INTEGER NOT NULL,
    livre_id            TEXT NOT NULL PRIMARY KEY,
    titre               TEXT NOT NULL,
    auteur_nom          TEXT,
    note_moyenne        REAL NOT NULL,
    nb_avis             INTEGER NOT NULL,
    nb_critiques        INTEGER NOT NULL,
    calibre_in_library  INTEGER NOT NULL DEFAULT 0,
    calibre_lu          INTEGER NOT NULL DEFAULT 0,
    calibre_rating      REAL,
    date_lecture        TEXT,
    date_debut_lecture  TEXT
);

CREATE TABLE IF NOT EXISTS recommendations (
    rank          INTEGER NOT NULL,
    livre_id      TEXT NOT NULL PRIMARY KEY,
    titre         TEXT NOT NULL,
    auteur_nom    TEXT,
    score_hybride REAL NOT NULL,
    svd_predict   REAL,
    masque_mean   REAL,
    masque_count  INTEGER
);

CREATE VIRTUAL TABLE IF NOT EXISTS search_index USING fts4(
    type,
    ref_id,
    content,
    display_content,
    notindexed=type,
    notindexed=ref_id,
    notindexed=display_content
);

CREATE TABLE IF NOT EXISTS db_metadata (
    key   TEXT NOT NULL PRIMARY KEY,
    value TEXT NOT NULL
);

-- Index required by Room @Index annotation on EmissionLivreEntity
CREATE INDEX IF NOT EXISTS index_emission_livres_livre_id ON emission_livres(livre_id);

CREATE TABLE IF NOT EXISTS passages (
    episode_id TEXT NOT NULL,
    livre_id   TEXT NOT NULL,
    debut_ms   INTEGER NOT NULL,
    fin_ms     INTEGER NOT NULL,
    origine    TEXT,
    verifie    INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (episode_id, livre_id, debut_ms),
    FOREIGN KEY (episode_id) REFERENCES episodes(id),
    FOREIGN KEY (livre_id)   REFERENCES livres(id)
);

CREATE INDEX IF NOT EXISTS index_passages_livre_id ON passages(livre_id);

CREATE TABLE IF NOT EXISTS onkindle (
    livre_id        TEXT NOT NULL PRIMARY KEY,
    titre           TEXT NOT NULL,
    auteur_nom      TEXT,
    url_babelio     TEXT,
    url_cover       TEXT,
    calibre_lu      INTEGER NOT NULL DEFAULT 0,
    calibre_rating  REAL,
    note_moyenne    REAL,
    nb_avis         INTEGER NOT NULL DEFAULT 0,
    en_cours_lecture INTEGER NOT NULL DEFAULT 0,
    cover           BLOB
);

CREATE TABLE IF NOT EXISTS calibre_hors_masque (
    id             TEXT NOT NULL PRIMARY KEY,
    titre          TEXT NOT NULL,
    auteur_nom     TEXT,
    calibre_rating REAL,
    date_lecture   TEXT,
    date_debut_lecture TEXT,
    cover          BLOB
);
"""


# ---------------------------------------------------------------------------
# Export functions
# ---------------------------------------------------------------------------


def export_episodes(mongo_db: Any, cur: sqlite3.Cursor) -> None:
    logger.info("Exporting episodes...")
    episodes = list(mongo_db.episodes.find({}))
    rows = [
        (
            str_id(ep["_id"]),
            ep.get("titre", ""),
            iso_date(ep.get("date")),
            ep.get("description"),
            ep.get("episode_page_url") or ep.get("url"),
            ep.get("duree"),
            1 if ep.get("masked") else 0,
            ep.get("audio_rel_filename"),
        )
        for ep in episodes
    ]
    cur.executemany("INSERT OR REPLACE INTO episodes VALUES (?,?,?,?,?,?,?,?)", rows)
    logger.info(f"  → {len(rows)} episodes")


def export_auteurs(mongo_db: Any, cur: sqlite3.Cursor) -> dict[str, str]:
    """Export auteurs and return id → nom mapping."""
    logger.info("Exporting auteurs...")
    auteurs = list(mongo_db.auteurs.find({}))
    auteur_noms: dict[str, str] = {}
    rows = []
    for a in auteurs:
        aid = str_id(a["_id"])
        nom = a.get("nom", "")
        auteur_noms[aid] = nom
        rows.append((aid, nom, a.get("url_babelio")))
    cur.executemany("INSERT OR REPLACE INTO auteurs VALUES (?,?,?)", rows)
    logger.info(f"  → {len(rows)} auteurs")
    return auteur_noms


def export_livres(
    mongo_db: Any, cur: sqlite3.Cursor, auteur_noms: dict[str, str]
) -> None:
    logger.info("Exporting livres...")
    livres = list(mongo_db.livres.find({}))
    rows = []
    for livre in livres:
        lid = str_id(livre["_id"])
        auteur_id = str_id(livre["auteur_id"]) if livre.get("auteur_id") else None
        auteur_nom = auteur_noms.get(auteur_id, "") if auteur_id else ""
        editeur = livre.get("editeur") or ""
        rows.append(
            (
                lid,
                livre.get("titre", ""),
                auteur_id,
                auteur_nom,
                editeur,
                livre.get("url_babelio"),
                livre.get("url_cover"),
                iso_date(livre.get("created_at")),
                iso_date(livre.get("updated_at")),
            )
        )
    cur.executemany("INSERT OR REPLACE INTO livres VALUES (?,?,?,?,?,?,?,?,?)", rows)
    logger.info(f"  → {len(rows)} livres")


def export_critiques(mongo_db: Any, cur: sqlite3.Cursor) -> dict[str, str]:
    """Export critiques and return id → nom mapping."""
    logger.info("Exporting critiques...")
    critiques = list(mongo_db.critiques.find({}))
    critique_noms: dict[str, str] = {}
    rows = []
    for c in critiques:
        cid = str_id(c["_id"])
        nom = c.get("nom", "")
        critique_noms[cid] = nom
        rows.append((cid, nom, 1 if c.get("animateur") else 0, 0))
    cur.executemany("INSERT OR REPLACE INTO critiques VALUES (?,?,?,?)", rows)
    logger.info(f"  → {len(rows)} critiques")
    return critique_noms


def export_emissions(mongo_db: Any, cur: sqlite3.Cursor) -> dict[str, str]:
    """Export emissions and return episode_oid_str → emission_id mapping."""
    logger.info("Exporting emissions...")
    emissions = list(mongo_db.emissions.find({}))
    episode_to_emission: dict[str, str] = {}
    rows = []
    for e in emissions:
        eid = str_id(e["_id"])
        episode_id = str_id(e.get("episode_id", ""))
        episode_to_emission[episode_id] = eid
        rows.append(
            (
                eid,
                episode_id,
                iso_date(e.get("date")) or "",
                e.get("duree"),
                str_id(e["animateur_id"]) if e.get("animateur_id") else None,
                0,  # nb_avis — will be updated
                0,  # has_summary — will be updated
                iso_date(e.get("created_at")),
                iso_date(e.get("updated_at")),
            )
        )
    cur.executemany("INSERT OR REPLACE INTO emissions VALUES (?,?,?,?,?,?,?,?,?)", rows)
    logger.info(f"  → {len(rows)} emissions")
    return episode_to_emission


def export_avis(
    mongo_db: Any,
    cur: sqlite3.Cursor,
    episode_to_emission: dict[str, str],
    critique_noms: dict[str, str],
) -> None:
    """Exporte les avis.

    Ignore (avec un log WARNING) les avis dont emission_oid/livre_oid/critique_oid
    ne référence aucun document existant dans emissions/livres/critiques — ce genre
    d'incohérence survient côté back-office lors de fusions de doublons de livres
    qui laissent des avis orphelins (voir castorfou/back-office-lmelp#271). Sans ce
    filtrage, une seule ligne invalide fait échouer tout le batch via la contrainte
    FOREIGN KEY et bloque la publication de lmelp.db (issue #127).
    """
    logger.info("Exporting avis...")
    avis_list = list(mongo_db.avis.find({}))

    valid_emission_ids = {row[0] for row in cur.execute("SELECT id FROM emissions")}
    valid_livre_ids = {row[0] for row in cur.execute("SELECT id FROM livres")}
    valid_critique_ids = {row[0] for row in cur.execute("SELECT id FROM critiques")}

    # avis.emission_oid is a String in MongoDB (not ObjectId)
    rows = []
    emission_livres_pairs: set[tuple[str, str]] = set()
    skipped = 0

    for a in avis_list:
        aid = str_id(a["_id"])
        emission_oid = a.get("emission_oid", "")
        livre_oid = a.get("livre_oid", "")
        critique_oid = a.get("critique_oid", "")

        # emission_oid in avis is a String = str(ObjectId)
        emission_id = emission_oid  # already a string

        if (
            emission_id not in valid_emission_ids
            or livre_oid not in valid_livre_ids
            or critique_oid not in valid_critique_ids
        ):
            logger.warning(
                f"  Avis orphelin ignoré (id={aid}): emission_oid={emission_oid!r}, "
                f"livre_oid={livre_oid!r}, critique_oid={critique_oid!r}"
            )
            skipped += 1
            continue

        if emission_id and livre_oid:
            emission_livres_pairs.add((emission_id, livre_oid))

        critique_nom = critique_noms.get(
            critique_oid, a.get("critique_nom_extrait", "")
        )

        rows.append(
            (
                aid,
                emission_id,
                livre_oid,
                critique_oid,
                a.get("note"),
                a.get("commentaire"),
                a.get("livre_titre_extrait"),
                a.get("auteur_nom_extrait"),
                critique_nom,
                a.get("match_phase"),
                a.get("section"),
                iso_date(a.get("created_at")),
            )
        )

    cur.executemany(
        "INSERT OR REPLACE INTO avis VALUES (?,?,?,?,?,?,?,?,?,?,?,?)", rows
    )
    if skipped:
        logger.warning(f"  → {skipped} avis orphelins ignorés")

    # Populate emission_livres junction table
    cur.executemany(
        "INSERT OR IGNORE INTO emission_livres VALUES (?,?)",
        list(emission_livres_pairs),
    )

    # Update nb_avis on emissions
    cur.execute("""
        UPDATE emissions SET nb_avis = (
            SELECT COUNT(*) FROM avis WHERE avis.emission_id = emissions.id
        )
    """)

    logger.info(
        f"  → {len(rows)} avis, {len(emission_livres_pairs)} emission-livre pairs"
    )


def export_passages(mongo_db: Any, cur: sqlite3.Cursor) -> None:
    """Exporte les Passages : portion de l'audio d'un épisode consacrée à un livre.

    Seuls les Passages rattachés à un livre et non supprimés sont exportés (un
    Passage sans livre attend une validation dans le back-office). Clé naturelle
    (episode_id, livre_id, debut_ms) : l'_id MongoDB n'est pas stable, le back-office
    recalcule les Passages d'un épisode à chaque écriture, et un livre peut avoir
    plusieurs Passages dans une émission (issue #217). Un doublon exact de la clé
    est écarté avec un WARNING, le premier gagne. Les orphelins et les
    bornes manquantes ou inversées sont ignorés avec un WARNING, comme les avis
    (issue #127) : un document incohérent ne bloque pas l'export. Contrat : #195.

    `verifie` (issue #211, règle de back-office-lmelp#446, non stockée dans
    MongoDB) : le Passage est figé, ou les Passages de son épisode ont été validés
    (`episodes.passages_valides_le`).
    """
    logger.info("Exporting passages...")
    valid_episode_ids = {row[0] for row in cur.execute("SELECT id FROM episodes")}
    episodes_valides = {
        str_id(ep["_id"])
        for ep in mongo_db.episodes.find(
            {"passages_valides_le": {"$ne": None}}, {"passages_valides_le": 1}
        )
        if ep.get("passages_valides_le")
    }
    valid_livre_ids = {row[0] for row in cur.execute("SELECT id FROM livres")}

    rows = []
    vus: set[tuple[str, str, int]] = set()
    skipped = 0
    for p in mongo_db.passages.find({}):
        if p.get("supprime") or not p.get("livre_oid"):
            continue
        episode_id = str_id(p.get("episode_oid", ""))
        livre_id = str_id(p["livre_oid"])
        debut_ms, fin_ms = p.get("debut_ms"), p.get("fin_ms")
        if episode_id not in valid_episode_ids or livre_id not in valid_livre_ids:
            raison = "orphelin"
        elif debut_ms is None or fin_ms is None or fin_ms <= debut_ms:
            raison = f"bornes invalides ({debut_ms!r}, {fin_ms!r})"
        elif (episode_id, livre_id, int(debut_ms)) in vus:
            raison = f"doublon de clé (début {int(debut_ms)})"
        else:
            vus.add((episode_id, livre_id, int(debut_ms)))
            verifie = 1 if p.get("fige") or episode_id in episodes_valides else 0
            rows.append(
                (
                    episode_id,
                    livre_id,
                    int(debut_ms),
                    int(fin_ms),
                    p.get("origine"),
                    verifie,
                )
            )
            continue
        logger.warning(
            f"  Passage ignoré, {raison}: episode_oid={episode_id!r}, "
            f"livre_oid={livre_id!r}"
        )
        skipped += 1

    cur.executemany("INSERT INTO passages VALUES (?,?,?,?,?,?)", rows)
    if skipped:
        logger.warning(f"  → {skipped} passages ignorés")
    logger.info(f"  → {len(rows)} passages")


def export_avis_critiques(
    mongo_db: Any,
    cur: sqlite3.Cursor,
    episode_to_emission: dict[str, str],
) -> None:
    logger.info("Exporting avis_critiques (LLM summaries)...")
    avis_critiques = list(mongo_db.avis_critiques.find({}))
    rows = []
    emission_ids_with_summary: set[str] = set()

    for ac in avis_critiques:
        acid = str_id(ac["_id"])
        episode_oid = ac.get("episode_oid", "")
        # episode_oid in avis_critiques is a String
        emission_id = episode_to_emission.get(episode_oid)

        if emission_id:
            emission_ids_with_summary.add(emission_id)

        meta = ac.get("metadata_source") or {}
        critiques_list = meta.get("critiques", [])

        rows.append(
            (
                acid,
                emission_id,
                ac.get("episode_title"),
                ac.get("episode_date"),
                ac.get("summary"),
                meta.get("animateur"),
                json.dumps(critiques_list, ensure_ascii=False),
            )
        )

    cur.executemany(
        "INSERT OR REPLACE INTO avis_critiques VALUES (?,?,?,?,?,?,?)", rows
    )

    # Update has_summary on emissions
    for eid in emission_ids_with_summary:
        cur.execute("UPDATE emissions SET has_summary = 1 WHERE id = ?", (eid,))

    logger.info(f"  → {len(rows)} avis_critiques")


# ---------------------------------------------------------------------------
# Precalculation: palmares
# ---------------------------------------------------------------------------


def compute_palmares(cur: sqlite3.Cursor) -> None:
    logger.info("Computing palmares (tous livres avec au moins 1 avis noté)...")
    cur.execute("""
        INSERT INTO palmares (rank, livre_id, titre, auteur_nom,
                              note_moyenne, nb_avis, nb_critiques)
        SELECT
            ROW_NUMBER() OVER (ORDER BY AVG(a.note) DESC, COUNT(DISTINCT a.critique_id) DESC),
            l.id,
            l.titre,
            l.auteur_nom,
            ROUND(AVG(a.note), 2),
            COUNT(a.id),
            COUNT(DISTINCT a.critique_id)
        FROM avis a
        JOIN livres l ON l.id = a.livre_id
        WHERE a.note IS NOT NULL
        GROUP BY l.id
        ORDER BY AVG(a.note) DESC
    """)
    count = cur.execute("SELECT COUNT(*) FROM palmares").fetchone()[0]
    logger.info(f"  → {count} livres in palmares")


_DATE_LECTURE_RE = re.compile(r"\b(\d{2})/(\d{2})/(\d{4})\b")
_DATE_KOREADER_RE = re.compile(r"^(\d{4}-\d{2}-\d{2})")


def extract_date_lecture(commentaire: str | None) -> str | None:
    """Extrait la première date DD/MM/YYYY du champ Commentaire Calibre.

    Retourne une date ISO YYYY-MM-DD, ou None si aucune date trouvée.
    """
    if not commentaire:
        return None
    m = _DATE_LECTURE_RE.search(str(commentaire))
    if m:
        day, month, year = m.group(1), m.group(2), m.group(3)
        return f"{year}-{month}-{day}"
    return None


def extract_date_koreader(value: str | None) -> str | None:
    """Extrait la date locale (Europe/Paris) depuis un champ datetime KOReader Calibre.

    KOReader stocke les dates en UTC au format "YYYY-MM-DD HH:MM:SS+00:00".
    Les dates arrondies à minuit heure locale sont stockées à 22h00 UTC (UTC+2 en été)
    ou 23h00 UTC (UTC+1 en hiver) — la conversion UTC→Europe/Paris est donc nécessaire
    pour obtenir la date correcte.
    """
    if not value:
        return None
    if not _DATE_KOREADER_RE.match(str(value)):
        return None
    try:
        import zoneinfo
        from datetime import datetime

        dt = datetime.fromisoformat(str(value))
        if dt.tzinfo is not None:
            dt = dt.astimezone(zoneinfo.ZoneInfo("Europe/Paris"))
        return dt.strftime("%Y-%m-%d")
    except Exception:
        return None


def _normalize_title(titre: str) -> str:
    """Normalise un titre pour le matching : minuscules, sans accents ni ligatures.

    Même logique que back-office-lmelp normalize_for_matching :
    - Ligatures œ→oe, æ→ae
    - Décomposition NFD + retrait des accents
    - Apostrophes typographiques → apostrophe droite (conservées, pas supprimées)
    - Tirets typographiques → tiret simple
    - Minuscules + collapse whitespace
    """
    import re

    result = titre.replace("œ", "oe").replace("Œ", "Oe")
    result = result.replace("æ", "ae").replace("Æ", "Ae")
    nfd = unicodedata.normalize("NFD", result)
    result = "".join(c for c in nfd if unicodedata.category(c) != "Mn")
    result = result.replace("\u2013", "-").replace("\u2014", "-")
    result = result.replace("\u2019", "'").replace("\u2018", "'")
    result = result.lower().strip()
    return re.sub(r"\s+", " ", result)


def import_calibre_data(
    cur: sqlite3.Cursor,
    calibre_db_path: str,
    virtual_library_tag: str | None = None,
) -> None:
    """Croise les livres du palmarès avec la bibliothèque Calibre.

    Met à jour calibre_in_library, calibre_lu, calibre_rating et date_lecture dans palmares.
    """
    logger.info(f"Importing Calibre data from: {calibre_db_path}")

    try:
        cal_con = sqlite3.connect(calibre_db_path)
        cal_con.row_factory = sqlite3.Row
        cal_cur = cal_con.cursor()

        # Trouve l'id de la colonne personnalisée 'read'
        read_col_id: int | None = None
        row = cal_cur.execute(
            "SELECT id FROM custom_columns WHERE label = 'read'"
        ).fetchone()
        if row:
            read_col_id = row["id"]
            logger.info(f"  Calibre 'read' custom column id: {read_col_id}")
        else:
            logger.warning("  Colonne 'read' non trouvée dans Calibre")

        # Trouve l'id de la colonne personnalisée 'text' (Commentaire — contient les dates de lecture)
        comment_col_id: int | None = None
        row = cal_cur.execute(
            "SELECT id FROM custom_columns WHERE label = 'text'"
        ).fetchone()
        if row:
            comment_col_id = row["id"]
            logger.info(
                f"  Calibre 'text' (Commentaire) custom column id: {comment_col_id}"
            )
        else:
            logger.warning("  Colonne 'text' (Commentaire) non trouvée dans Calibre")

        # Trouve les colonnes KOReader (ko_finish = date fin, ko_start = date début)
        ko_finish_col_id: int | None = None
        row = cal_cur.execute(
            "SELECT id FROM custom_columns WHERE label = 'ko_finish'"
        ).fetchone()
        if row:
            ko_finish_col_id = row["id"]
            logger.info(f"  Calibre 'ko_finish' column id: {ko_finish_col_id}")

        ko_start_col_id: int | None = None
        row = cal_cur.execute(
            "SELECT id FROM custom_columns WHERE label = 'ko_start'"
        ).fetchone()
        if row:
            ko_start_col_id = row["id"]
            logger.info(f"  Calibre 'ko_start' column id: {ko_start_col_id}")

        # Charge les livres Calibre (avec filtre bibliothèque virtuelle si fourni)
        if virtual_library_tag:
            cal_cur.execute(
                """
                SELECT b.id, b.title FROM books b
                JOIN books_tags_link btl ON b.id = btl.book
                JOIN tags t ON btl.tag = t.id
                WHERE t.name = ?
            """,
                (virtual_library_tag,),
            )
        else:
            cal_cur.execute("SELECT id, title FROM books")

        calibre_books = cal_cur.fetchall()

        # Index Calibre : titre normalisé → id
        calibre_index: dict[str, int] = {}
        for book in calibre_books:
            norm = _normalize_title(book["title"])
            calibre_index[norm] = book["id"]

        logger.info(f"  {len(calibre_index)} livres Calibre chargés")

        # Palmares livres
        palmares_rows = cur.execute("SELECT livre_id, titre FROM palmares").fetchall()
        matched = 0

        for livre_id, titre in palmares_rows:
            norm = _normalize_title(titre)
            calibre_id = calibre_index.get(norm)
            if calibre_id is None:
                continue

            # Statut lu
            calibre_lu = 0
            if read_col_id is not None:
                lu_row = cal_cur.execute(
                    f"SELECT value FROM custom_column_{read_col_id} WHERE book = ?",
                    (calibre_id,),
                ).fetchone()
                if lu_row and lu_row["value"]:
                    calibre_lu = 1

            # Rating
            calibre_rating: float | None = None
            rating_row = cal_cur.execute(
                """SELECT r.rating FROM ratings r
                   JOIN books_ratings_link brl ON r.id = brl.rating
                   WHERE brl.book = ?""",
                (calibre_id,),
            ).fetchone()
            if rating_row and rating_row["rating"] is not None:
                calibre_rating = float(rating_row["rating"])

            # Date de fin de lecture : KOReader ko_finish en priorité, sinon Commentaire
            date_lecture: str | None = None
            if ko_finish_col_id is not None:
                ko_row = cal_cur.execute(
                    f"SELECT value FROM custom_column_{ko_finish_col_id} WHERE book = ?",
                    (calibre_id,),
                ).fetchone()
                if ko_row:
                    date_lecture = extract_date_koreader(ko_row["value"])
            if date_lecture is None and comment_col_id is not None:
                comment_row = cal_cur.execute(
                    f"SELECT value FROM custom_column_{comment_col_id} WHERE book = ?",
                    (calibre_id,),
                ).fetchone()
                if comment_row:
                    date_lecture = extract_date_lecture(comment_row["value"])

            # Date de début de lecture : KOReader ko_start
            date_debut_lecture: str | None = None
            if ko_start_col_id is not None:
                ko_row = cal_cur.execute(
                    f"SELECT value FROM custom_column_{ko_start_col_id} WHERE book = ?",
                    (calibre_id,),
                ).fetchone()
                if ko_row:
                    date_debut_lecture = extract_date_koreader(ko_row["value"])

            cur.execute(
                """UPDATE palmares
                   SET calibre_in_library = 1, calibre_lu = ?, calibre_rating = ?,
                       date_lecture = ?, date_debut_lecture = ?
                   WHERE livre_id = ?""",
                (
                    calibre_lu,
                    calibre_rating,
                    date_lecture,
                    date_debut_lecture,
                    livre_id,
                ),
            )
            matched += 1

        cal_con.close()
        logger.info(f"  → {matched} livres matchés avec Calibre")

    except Exception as e:
        logger.error(f"Erreur import Calibre : {e}")


# Largeur des vignettes de couverture, alignée sur les couvertures Babelio
# des livres du Masque (~200-250 px), issue #145.
COVER_THUMBNAIL_WIDTH = 225


def make_cover_thumbnail(cover_path: Path) -> bytes | None:
    """Réduit une couverture Calibre en vignette JPEG (largeur COVER_THUMBNAIL_WIDTH).

    Ne l'agrandit jamais. Renvoie None si le fichier est absent ou illisible
    (ex. container d'export qui ne monte que metadata.db).
    """
    try:
        with Image.open(cover_path) as img:
            thumb = img.convert("RGB")
    except (OSError, ValueError):
        return None
    if thumb.width > COVER_THUMBNAIL_WIDTH:
        height = round(thumb.height * COVER_THUMBNAIL_WIDTH / thumb.width)
        thumb = thumb.resize((COVER_THUMBNAIL_WIDTH, height), Image.Resampling.LANCZOS)
    buffer = io.BytesIO()
    thumb.save(buffer, "JPEG", quality=75, optimize=True)
    return buffer.getvalue()


def _calibre_book_cover(calibre_library: Path, book_path: str | None) -> bytes | None:
    """Vignette de <bibliothèque Calibre>/<books.path>/cover.jpg, ou None."""
    if not book_path:
        return None
    return make_cover_thumbnail(calibre_library / book_path / "cover.jpg")


def build_calibre_hors_masque_table(
    cur: sqlite3.Cursor,
    calibre_db_path: str,
    virtual_library_tag: str | None = None,
) -> None:
    """Construit la table calibre_hors_masque.

    Contient les livres Calibre lus (calibre_lu=1) dont le titre normalisé
    n'est PAS présent dans palmares. Ce sont des livres lus par l'utilisateur
    mais non discutés au Masque et la Plume.
    """
    logger.info("Building calibre_hors_masque table...")
    # Les dossiers des livres (et leur cover.jpg) sont à côté de metadata.db
    calibre_library = Path(calibre_db_path).parent

    try:
        cal_con = sqlite3.connect(calibre_db_path)
        cal_con.row_factory = sqlite3.Row
        cal_cur = cal_con.cursor()

        # Trouve les colonnes personnalisées (read, text/Commentaire, KOReader)
        read_col_id: int | None = None
        row = cal_cur.execute(
            "SELECT id FROM custom_columns WHERE label = 'read'"
        ).fetchone()
        if row:
            read_col_id = row["id"]

        comment_col_id: int | None = None
        row = cal_cur.execute(
            "SELECT id FROM custom_columns WHERE label = 'text'"
        ).fetchone()
        if row:
            comment_col_id = row["id"]

        ko_finish_col_id: int | None = None
        row = cal_cur.execute(
            "SELECT id FROM custom_columns WHERE label = 'ko_finish'"
        ).fetchone()
        if row:
            ko_finish_col_id = row["id"]

        ko_start_col_id: int | None = None
        row = cal_cur.execute(
            "SELECT id FROM custom_columns WHERE label = 'ko_start'"
        ).fetchone()
        if row:
            ko_start_col_id = row["id"]

        # Charge les livres Calibre (avec filtre bibliothèque virtuelle si fourni)
        if virtual_library_tag:
            cal_cur.execute(
                """
                SELECT b.id, b.title, b.path, a.name as author_name
                FROM books b
                JOIN books_tags_link btl ON b.id = btl.book
                JOIN tags t ON btl.tag = t.id
                LEFT JOIN books_authors_link bal ON b.id = bal.book
                LEFT JOIN authors a ON bal.author = a.id
                WHERE t.name = ?
            """,
                (virtual_library_tag,),
            )
        else:
            cal_cur.execute(
                """
                SELECT b.id, b.title, b.path, a.name as author_name
                FROM books b
                LEFT JOIN books_authors_link bal ON b.id = bal.book
                LEFT JOIN authors a ON bal.author = a.id
            """
            )

        calibre_books = cal_cur.fetchall()

        # Index des titres palmares déjà présents (normalisés)
        palmares_norms = {
            _normalize_title(row[0])
            for row in cur.execute("SELECT titre FROM palmares").fetchall()
        }

        # Vide la table avant reconstruction
        cur.execute("DELETE FROM calibre_hors_masque")

        inserted = 0
        with_cover = 0
        seen_norms: set[str] = set()  # dédoublonnage par titre normalisé

        for book in calibre_books:
            cal_id = book["id"]
            titre = book["title"]
            auteur_nom = book["author_name"]
            norm = _normalize_title(titre)

            # Ignorer les livres déjà dans palmares
            if norm in palmares_norms:
                continue

            # Dédoublonnage (un livre peut avoir plusieurs auteurs dans Calibre)
            if norm in seen_norms:
                continue

            # Vérifier si lu
            calibre_lu = 0
            if read_col_id is not None:
                lu_row = cal_cur.execute(
                    f"SELECT value FROM custom_column_{read_col_id} WHERE book = ?",
                    (cal_id,),
                ).fetchone()
                if lu_row and lu_row["value"]:
                    calibre_lu = 1

            if not calibre_lu:
                continue

            # Rating
            calibre_rating: float | None = None
            rating_row = cal_cur.execute(
                """SELECT r.rating FROM ratings r
                   JOIN books_ratings_link brl ON r.id = brl.rating
                   WHERE brl.book = ?""",
                (cal_id,),
            ).fetchone()
            if rating_row and rating_row["rating"] is not None:
                calibre_rating = float(rating_row["rating"])

            # Date de fin de lecture : KOReader ko_finish en priorité, sinon Commentaire
            date_lecture: str | None = None
            if ko_finish_col_id is not None:
                ko_row = cal_cur.execute(
                    f"SELECT value FROM custom_column_{ko_finish_col_id} WHERE book = ?",
                    (cal_id,),
                ).fetchone()
                if ko_row:
                    date_lecture = extract_date_koreader(ko_row["value"])
            if date_lecture is None and comment_col_id is not None:
                comment_row = cal_cur.execute(
                    f"SELECT value FROM custom_column_{comment_col_id} WHERE book = ?",
                    (cal_id,),
                ).fetchone()
                if comment_row:
                    date_lecture = extract_date_lecture(comment_row["value"])

            # Date de début de lecture : KOReader ko_start
            date_debut_lecture: str | None = None
            if ko_start_col_id is not None:
                ko_row = cal_cur.execute(
                    f"SELECT value FROM custom_column_{ko_start_col_id} WHERE book = ?",
                    (cal_id,),
                ).fetchone()
                if ko_row:
                    date_debut_lecture = extract_date_koreader(ko_row["value"])

            cover = _calibre_book_cover(calibre_library, book["path"])
            if cover is not None:
                with_cover += 1

            cur.execute(
                """INSERT OR REPLACE INTO calibre_hors_masque
                   (id, titre, auteur_nom, calibre_rating, date_lecture, date_debut_lecture, cover)
                   VALUES (?, ?, ?, ?, ?, ?, ?)""",
                (
                    norm,
                    titre,
                    auteur_nom,
                    calibre_rating,
                    date_lecture,
                    date_debut_lecture,
                    cover,
                ),
            )
            seen_norms.add(norm)
            inserted += 1

        cal_con.close()
        logger.info(
            f"  → {inserted} livres hors Masque insérés ({with_cover} avec couverture)"
        )
        if inserted and not with_cover:
            logger.warning(
                f"  Aucune cover.jpg trouvée sous {calibre_library} : "
                "le dossier Calibre complet est-il monté (pas seulement metadata.db) ?"
            )

    except Exception as e:
        logger.error(f"Erreur build_calibre_hors_masque_table : {e}")


def build_onkindle_table(
    cur: sqlite3.Cursor,
    calibre_db_path: str,
    virtual_library_tag: str | None = None,
) -> None:
    """Construit la table onkindle à partir des livres tagués 'onkindle' dans Calibre.

    Pour chaque livre Calibre avec ce tag :
    - Récupère calibre_lu, calibre_rating
    - Croise avec palmares pour note_moyenne / nb_avis
    - Croise avec livres pour url_babelio et auteur_nom

    Si virtual_library_tag est fourni (ex: 'guillaume'), seuls les livres ayant
    à la fois le tag 'onkindle' ET le tag de la virtual library sont inclus.
    """
    logger.info(f"Building onkindle table from Calibre: {calibre_db_path}")
    calibre_library = Path(calibre_db_path).parent

    try:
        cal_con = sqlite3.connect(calibre_db_path)
        cal_con.row_factory = sqlite3.Row
        cal_cur = cal_con.cursor()

        # Trouve l'id de la colonne personnalisée 'read'
        read_col_id: int | None = None
        row = cal_cur.execute(
            "SELECT id FROM custom_columns WHERE label = 'read'"
        ).fetchone()
        if row:
            read_col_id = row["id"]

        # Trouve l'id de la colonne personnalisée 'ko_progfloat' (progression KOReader précise)
        ko_progfloat_col_id: int | None = None
        row = cal_cur.execute(
            "SELECT id FROM custom_columns WHERE label = 'ko_progfloat'"
        ).fetchone()
        if row:
            ko_progfloat_col_id = row["id"]

        # Charge les livres avec le tag 'onkindle' + auteur Calibre (premier auteur)
        # Si virtual_library_tag fourni : filtre onkindle AND virtual_library_tag
        if virtual_library_tag:
            cal_cur.execute(
                """
                SELECT b.id, b.title, b.path, a.name as auteur_calibre
                FROM books b
                JOIN books_tags_link btl_ok ON b.id = btl_ok.book
                JOIN tags t_ok ON btl_ok.tag = t_ok.id AND t_ok.name = 'onkindle'
                JOIN books_tags_link btl_vl ON b.id = btl_vl.book
                JOIN tags t_vl ON btl_vl.tag = t_vl.id AND t_vl.name = ?
                LEFT JOIN books_authors_link bal ON b.id = bal.book
                LEFT JOIN authors a ON bal.author = a.id
                GROUP BY b.id
                """,
                (virtual_library_tag,),
            )
        else:
            cal_cur.execute(
                """
                SELECT b.id, b.title, b.path, a.name as auteur_calibre
                FROM books b
                JOIN books_tags_link btl ON b.id = btl.book
                JOIN tags t ON btl.tag = t.id
                LEFT JOIN books_authors_link bal ON b.id = bal.book
                LEFT JOIN authors a ON bal.author = a.id
                WHERE t.name = 'onkindle'
                GROUP BY b.id
                """
            )
        kindle_books = cal_cur.fetchall()
        logger.info(
            f"  {len(kindle_books)} livres avec tag 'onkindle' trouvés dans Calibre"
        )

        # Index des palmares (titre normalisé → row)
        palmares_rows = cur.execute(
            "SELECT livre_id, titre, note_moyenne, nb_avis FROM palmares"
        ).fetchall()
        palmares_index: dict[str, tuple[str, float, int]] = {}
        for livre_id, titre, p_note_moyenne, p_nb_avis in palmares_rows:
            norm = _normalize_title(titre)
            palmares_index[norm] = (livre_id, p_note_moyenne, p_nb_avis)

        # Index des livres (titre normalisé → row)
        livres_rows = cur.execute(
            "SELECT id, titre, auteur_nom, url_babelio, url_cover FROM livres"
        ).fetchall()
        livres_index: dict[str, tuple[str, str | None, str | None, str | None]] = {}
        for livre_id, titre, l_auteur_nom, l_url_babelio, l_url_cover in livres_rows:
            norm = _normalize_title(titre)
            livres_index[norm] = (livre_id, l_auteur_nom, l_url_babelio, l_url_cover)

        # Index des avis (livre_id → (note_moyenne, nb_avis)) — fallback pour les livres
        # ayant des avis mais absents de palmares (coups de cœur, nb_avis < 2, etc.)
        avis_rows = cur.execute(
            "SELECT livre_id, note FROM avis WHERE note IS NOT NULL"
        ).fetchall()
        avis_by_livre: dict[str, list[float]] = {}
        for livre_id, note in avis_rows:
            avis_by_livre.setdefault(livre_id, []).append(note)
        avis_index: dict[str, tuple[float, int]] = {
            lid: (sum(notes) / len(notes), len(notes))
            for lid, notes in avis_by_livre.items()
        }

        inserted = 0
        for book in kindle_books:
            calibre_id = book["id"]
            calibre_titre = book["title"]
            calibre_auteur: str | None = book["auteur_calibre"]
            norm = _normalize_title(calibre_titre)

            # Statut lu
            calibre_lu = 0
            if read_col_id is not None:
                lu_row = cal_cur.execute(
                    f"SELECT value FROM custom_column_{read_col_id} WHERE book = ?",
                    (calibre_id,),
                ).fetchone()
                if lu_row and lu_row["value"]:
                    calibre_lu = 1

            # En cours de lecture : progression KOReader strictement entre 0 et 1
            # (exclut jamais-ouvert et terminé), voir issue #131
            en_cours_lecture = 0
            if ko_progfloat_col_id is not None:
                prog_row = cal_cur.execute(
                    f"SELECT value FROM custom_column_{ko_progfloat_col_id} WHERE book = ?",
                    (calibre_id,),
                ).fetchone()
                if (
                    prog_row
                    and prog_row["value"] is not None
                    and 0 < prog_row["value"] < 1
                ):
                    en_cours_lecture = 1

            # Rating
            calibre_rating: float | None = None
            rating_row = cal_cur.execute(
                """SELECT r.rating FROM ratings r
                   JOIN books_ratings_link brl ON r.id = brl.rating
                   WHERE brl.book = ?""",
                (calibre_id,),
            ).fetchone()
            if rating_row and rating_row["rating"] is not None:
                calibre_rating = float(rating_row["rating"])

            # Croisement palmares
            note_moyenne: float | None = None
            nb_avis: int = 0
            livre_id_from_palmares: str | None = None
            if norm in palmares_index:
                livre_id_from_palmares, note_moyenne, nb_avis = palmares_index[norm]

            # Croisement livres (url_babelio, url_cover, auteur_nom)
            auteur_nom: str | None = None
            url_babelio: str | None = None
            url_cover: str | None = None
            final_livre_id: str | None = None
            if norm in livres_index:
                final_livre_id, auteur_nom, url_babelio, url_cover = livres_index[norm]
            elif livre_id_from_palmares:
                final_livre_id = livre_id_from_palmares

            # Fallback auteur depuis Calibre si non trouvé dans livres
            if auteur_nom is None and calibre_auteur:
                auteur_nom = calibre_auteur

            # Fallback avis : si pas dans palmares mais des avis existent pour ce livre_id
            if (
                note_moyenne is None
                and final_livre_id is not None
                and final_livre_id in avis_index
            ):
                note_moyenne, nb_avis = avis_index[final_livre_id]

            # Utilise un id synthétique si le livre n'est pas dans notre base
            if final_livre_id is None:
                final_livre_id = f"calibre_{calibre_id}"

            # Vignette Calibre seulement à défaut de couverture Babelio (issue #145)
            cover: bytes | None = None
            if url_cover is None:
                cover = _calibre_book_cover(calibre_library, book["path"])

            cur.execute(
                """INSERT OR REPLACE INTO onkindle
                   (livre_id, titre, auteur_nom, url_babelio, url_cover, calibre_lu, calibre_rating, note_moyenne, nb_avis, en_cours_lecture, cover)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                (
                    final_livre_id,
                    calibre_titre,
                    auteur_nom,
                    url_babelio,
                    url_cover,
                    calibre_lu,
                    calibre_rating,
                    note_moyenne,
                    nb_avis,
                    en_cours_lecture,
                    cover,
                ),
            )
            inserted += 1

        cal_con.close()
        logger.info(f"  → {inserted} livres insérés dans la table onkindle")

    except Exception as e:
        logger.error(f"Erreur build_onkindle_table : {e}")


# ---------------------------------------------------------------------------
# Precalculation: recommendations (SVD)
# ---------------------------------------------------------------------------


def compute_recommendations(
    cur: sqlite3.Cursor,
    n_factors: int = 20,
    calibre_db_path: str | None = None,
) -> None:
    """
    Collaborative filtering SVD (Surprise) sur la matrice critiques × livres.

    Même algorithme que l'appli desktop (back-office-lmelp) :
    - surprise.SVD avec n_factors=20, n_epochs=50, lr_all=0.01, reg_all=0.1, random_state=42
    - Injection des notes Calibre de l'utilisateur ("Moi") via matching titre→livre_id
      (352 livres Calibre, pas seulement les 122 dans palmares)
    - Filtres : critiques avec ≥ 10 avis, livres notés par ≥ 2 critiques
    - Prédiction pour l'utilisateur "Moi" sur les livres non vus
    - Score hybride : 70% SVD + 30% moyenne Masque

    Fix bug #70 : l'ancienne implémentation utilisait scipy.sparse.linalg.svds
    avec centrage incluant les zéros (matrix.mean) et un "critique moyen"
    au lieu de prédire pour l'utilisateur réel avec ses notes Calibre.
    """
    import pandas as pd
    from surprise import SVD, Dataset, Reader

    svd_params = {
        "n_factors": n_factors,
        "n_epochs": 50,
        "lr_all": 0.01,
        "reg_all": 0.1,
        "random_state": 42,
    }
    user_id = "Moi"
    min_avis_per_critique = 10
    min_critiques_per_livre = 2

    logger.info("Computing SVD recommendations (Surprise)...")

    # Load avis data
    rows_data = cur.execute(
        "SELECT critique_id, livre_id, note FROM avis WHERE note IS NOT NULL"
    ).fetchall()

    if not rows_data:
        logger.warning("No avis with notes — skipping recommendations")
        return

    # Filter critiques with >= MIN_AVIS_PER_CRITIQUE avis
    critique_counts: dict[str, int] = {}
    for critique_id, _, _ in rows_data:
        critique_counts[critique_id] = critique_counts.get(critique_id, 0) + 1
    active_critiques = {
        c for c, n in critique_counts.items() if n >= min_avis_per_critique
    }
    rows_filtered = [(c, lid, n) for c, lid, n in rows_data if c in active_critiques]

    if not rows_filtered:
        logger.warning("No active critiques — skipping recommendations")
        return

    # Compute masque_means (before Calibre injection) — only from filtered avis
    masque_sums: dict[str, float] = {}
    masque_counts: dict[str, int] = {}
    for _, livre_id, note in rows_filtered:
        masque_sums[livre_id] = masque_sums.get(livre_id, 0.0) + float(note)
        masque_counts[livre_id] = masque_counts.get(livre_id, 0) + 1
    masque_means = {lid: masque_sums[lid] / masque_counts[lid] for lid in masque_sums}

    # Load Calibre notes — read directly from Calibre DB for full coverage (352 livres)
    # then match titre→livre_id against LMELP livres table.
    # Fallback: palmares.calibre_rating (122 livres, LMELP-matched only).
    calibre_notes: dict[str, float] = {}
    if calibre_db_path:
        try:
            cal_con = sqlite3.connect(calibre_db_path)
            cal_con.row_factory = sqlite3.Row
            cal_cur = cal_con.cursor()
            cal_rated = cal_cur.execute(
                """SELECT b.title, r.rating
                   FROM books b
                   JOIN books_ratings_link brl ON b.id = brl.book
                   JOIN ratings r ON brl.rating = r.id
                   WHERE r.rating IS NOT NULL AND r.rating > 0"""
            ).fetchall()
            cal_con.close()
            # Build titre_norm → note
            cal_by_titre: dict[str, float] = {}
            for row in cal_rated:
                norm = _normalize_title(row["title"])
                cal_by_titre[norm] = float(row["rating"])
            # Match against LMELP livres
            lmelp_livres = cur.execute("SELECT id, titre FROM livres").fetchall()
            for livre_id, titre in lmelp_livres:
                norm = _normalize_title(titre)
                if norm in cal_by_titre:
                    calibre_notes[livre_id] = cal_by_titre[norm]
            logger.info(
                f"  {len(calibre_notes)} Calibre notes matched from {len(cal_by_titre)} rated books"
            )
        except Exception as e:
            logger.warning(
                f"  Calibre DB unavailable ({e}), falling back to palmares.calibre_rating"
            )

    if not calibre_notes:
        calibre_rows_db = cur.execute(
            "SELECT livre_id, calibre_rating FROM palmares WHERE calibre_rating IS NOT NULL AND calibre_rating > 0"
        ).fetchall()
        calibre_notes = {
            livre_id: float(rating) for livre_id, rating in calibre_rows_db
        }
        logger.info(f"  {len(calibre_notes)} Calibre notes from palmares (fallback)")

    livre_oids_seen = set(calibre_notes.keys())

    logger.info(
        f"  {len(active_critiques)} active critiques, {len(calibre_notes)} Calibre notes"
    )

    # Build training dataset: filtered avis + Calibre injection
    training_rows = [(c, lid, float(n)) for c, lid, n in rows_filtered]
    for livre_id, note in calibre_notes.items():
        training_rows.append((user_id, livre_id, note))

    df = pd.DataFrame(training_rows, columns=["user", "item", "rating"])
    reader = Reader(rating_scale=(1, 10))
    dataset = Dataset.load_from_df(df[["user", "item", "rating"]], reader)
    trainset = dataset.build_full_trainset()

    algo = SVD(**svd_params)
    algo.fit(trainset)
    logger.info(
        f"  SVD trained on {trainset.n_ratings} ratings "
        f"({trainset.n_users} users, {trainset.n_items} items)"
    )

    # Candidates: not seen by user, >= min_critiques_per_livre masque critiques
    candidates = [
        lid
        for lid, cnt in masque_counts.items()
        if lid not in livre_oids_seen and cnt >= min_critiques_per_livre
    ]

    # Score candidates
    scored = []
    for livre_id in candidates:
        svd_score = algo.predict(user_id, livre_id).est
        masque_mean = masque_means[livre_id]
        masque_count = masque_counts[livre_id]
        hybrid = 0.7 * svd_score + 0.3 * masque_mean
        scored.append((livre_id, hybrid, svd_score, masque_mean, masque_count))

    scored.sort(key=lambda x: x[1], reverse=True)

    # Fetch livre titles
    livre_titles: dict[str, tuple[str, str]] = {
        row[0]: (row[1], row[2])
        for row in cur.execute("SELECT id, titre, auteur_nom FROM livres").fetchall()
    }

    rows_to_insert = []
    for rank, (livre_id, hybrid, svd, masque_mean, masque_count) in enumerate(
        scored[:500], start=1
    ):
        titre, auteur_nom = livre_titles.get(livre_id, ("", ""))
        rows_to_insert.append(
            (
                rank,
                livre_id,
                titre,
                auteur_nom,
                round(hybrid, 4),
                round(svd, 4),
                round(masque_mean, 2),
                masque_count,
            )
        )

    cur.executemany(
        "INSERT INTO recommendations VALUES (?,?,?,?,?,?,?,?)", rows_to_insert
    )
    logger.info(f"  → {len(rows_to_insert)} recommendations computed")


# ---------------------------------------------------------------------------
# Full-text search index (FTS5)
# ---------------------------------------------------------------------------


def _strip_accents(text: str) -> str:
    """Supprime les accents d'un texte (NFD → ASCII) en conservant la casse et la ponctuation.

    Utilisé pour l'index FTS4 afin de rendre la recherche insensible aux accents :
    "Aliene" trouvera "Aliène", "Helene" trouvera "Hélène", etc.
    """
    nfd = unicodedata.normalize("NFD", text)
    return "".join(c for c in nfd if unicodedata.category(c) != "Mn")


def build_search_index(cur: sqlite3.Cursor) -> None:
    logger.info("Building FTS4 search index (accent-normalized)...")

    rows: list[tuple[str, str, str, str]] = []

    # Emissions (titre de l'épisode + description)
    for row in cur.execute("""
        SELECT em.id, COALESCE(ep.titre, '') || ' ' || COALESCE(ep.description, '')
        FROM emissions em
        JOIN episodes ep ON ep.id = em.episode_id
    """).fetchall():
        display = row[1]
        rows.append(("emission", row[0], _strip_accents(display), display))

    # Livres
    for row in cur.execute("""
        SELECT id, COALESCE(titre, '') || ' ' || COALESCE(auteur_nom, '') || ' ' || COALESCE(editeur, '')
        FROM livres
    """).fetchall():
        display = row[1]
        rows.append(("livre", row[0], _strip_accents(display), display))

    # Auteurs
    for row in cur.execute("SELECT id, COALESCE(nom, '') FROM auteurs").fetchall():
        display = row[1]
        rows.append(("auteur", row[0], _strip_accents(display), display))

    # Critiques
    for row in cur.execute("SELECT id, COALESCE(nom, '') FROM critiques").fetchall():
        display = row[1]
        rows.append(("critique", row[0], _strip_accents(display), display))

    cur.executemany(
        "INSERT INTO search_index(type, ref_id, content, display_content) VALUES (?, ?, ?, ?)",
        rows,
    )

    count = cur.execute("SELECT COUNT(*) FROM search_index").fetchone()[0]
    logger.info(f"  → {count} entries in search index")


# ---------------------------------------------------------------------------
# Update nb_avis on critiques
# ---------------------------------------------------------------------------


def update_critique_stats(cur: sqlite3.Cursor) -> None:
    cur.execute("""
        UPDATE critiques SET nb_avis = (
            SELECT COUNT(*) FROM avis WHERE avis.critique_id = critiques.id
        )
    """)


# ---------------------------------------------------------------------------
# Metadata
# ---------------------------------------------------------------------------

# Tables de contenu métier incluses dans compute_content_hash. Exclut
# db_metadata (contient des timestamps qui varient à chaque export) et
# search_index (table virtuelle FTS4 dérivée, non pertinente à re-hasher).
_CONTENT_HASH_TABLES = [
    "episodes",
    "emissions",
    "auteurs",
    "livres",
    "critiques",
    "avis",
    "emission_livres",
    "avis_critiques",
    "palmares",
    "recommendations",
    "onkindle",
    "calibre_hors_masque",
    "passages",
]


def compute_content_hash(cur: sqlite3.Cursor) -> str:
    """Calcule une empreinte SHA-256 du contenu métier exporté.

    Indépendante de l'heure d'exécution et de l'ordre d'insertion des lignes
    (chaque table est triée avant hashage) — permet de détecter si le contenu
    réellement exporté a changé d'un run à l'autre, voir write_metadata.
    """
    digest = hashlib.sha256()
    for table in _CONTENT_HASH_TABLES:
        columns = [
            row[1] for row in cur.execute(f"PRAGMA table_info({table})").fetchall()
        ]
        order_by = ", ".join(columns)
        rows = cur.execute(f"SELECT * FROM {table} ORDER BY {order_by}").fetchall()
        digest.update(f"--{table}--".encode())
        for row in rows:
            digest.update(repr(row).encode())
    return digest.hexdigest()


def write_metadata(
    cur: sqlite3.Cursor,
    previous_content_hash: str | None = None,
    previous_version: str | None = None,
) -> None:
    """Écrit les métadonnées d'export dans db_metadata.

    `version` (timestamp Unix) n'est régénérée que si le contenu métier a
    changé depuis le run précédent — sinon `previous_version` est réutilisée
    telle quelle. Sans quoi l'anacron du NAS republiait un nouveau timestamp
    chaque jour même à contenu identique, faisant croire à l'app mobile
    qu'une mise à jour était disponible quotidiennement (issue #128).
    """
    now = datetime.now()
    content_hash = compute_content_hash(cur)

    if (
        previous_content_hash is not None
        and content_hash == previous_content_hash
        and previous_version
    ):
        version_str = previous_version
    else:
        version_str = str(int(time.time()))

    nb_emissions = cur.execute("SELECT COUNT(*) FROM emissions").fetchone()[0]
    nb_livres = cur.execute("SELECT COUNT(*) FROM livres").fetchone()[0]
    nb_avis = cur.execute("SELECT COUNT(*) FROM avis").fetchone()[0]

    metadata = [
        ("version", version_str),
        ("content_hash", content_hash),
        ("export_date", now.strftime("%Y-%m-%d")),
        ("export_datetime", now.isoformat()),
        ("source_db", MONGO_DB),
        ("nb_emissions", str(nb_emissions)),
        ("nb_livres", str(nb_livres)),
        ("nb_avis", str(nb_avis)),
    ]
    cur.executemany("INSERT OR REPLACE INTO db_metadata VALUES (?,?)", metadata)

    cur.execute(f"PRAGMA user_version = {ROOM_VERSION}")

    reused = version_str == previous_version and content_hash == previous_content_hash
    logger.info(
        f"  Metadata: version={version_str} ({'réutilisée, contenu inchangé' if reused else 'nouvelle'}), "
        f"date={now.strftime('%Y-%m-%d')}, emissions={nb_emissions}, livres={nb_livres}, avis={nb_avis}"
    )


# ---------------------------------------------------------------------------
# Verify
# ---------------------------------------------------------------------------


def verify_database(db_path: Path) -> None:
    """Print a summary of the generated database."""
    con = sqlite3.connect(db_path)
    cur = con.cursor()

    tables = [
        "episodes",
        "emissions",
        "livres",
        "auteurs",
        "critiques",
        "avis",
        "palmares",
        "recommendations",
        "avis_critiques",
        "onkindle",
        "calibre_hors_masque",
        "passages",
    ]

    click.echo(f"\n{'=' * 50}")
    click.echo(f"Database: {db_path}")
    click.echo(f"Size: {db_path.stat().st_size / 1024 / 1024:.1f} MB")
    click.echo(f"{'=' * 50}")
    for table in tables:
        count = cur.execute(f"SELECT COUNT(*) FROM {table}").fetchone()[0]
        click.echo(f"  {table:<25} {count:>6} rows")

    meta = dict(cur.execute("SELECT key, value FROM db_metadata").fetchall())
    click.echo(f"\nExport date  : {meta.get('export_date', 'unknown')}")
    click.echo(f"Version      : {meta.get('version', 'unknown')}")
    click.echo(f"{'=' * 50}\n")
    con.close()


# ---------------------------------------------------------------------------
# CLI
# ---------------------------------------------------------------------------


@click.command()
@click.option(
    "--mongo-uri",
    default="mongodb://localhost:27017",
    show_default=True,
    envvar="LMELP_MONGO_URI",
    help="MongoDB connection URI",
)
@click.option(
    "--output",
    default="lmelp.db",
    show_default=True,
    type=click.Path(),
    envvar="LMELP_OUTPUT",
    help="Output SQLite file path",
)
@click.option(
    "--force",
    is_flag=True,
    default=False,
    help="Overwrite output file if it exists",
)
@click.option(
    "--verify",
    type=click.Path(exists=True),
    default=None,
    help="Verify existing SQLite file and exit",
)
@click.option(
    "--print-room-version",
    "print_room_version",
    is_flag=True,
    default=False,
    help=(
        "Print ROOM_VERSION and exit (no MongoDB/Calibre connection needed) — "
        "used by docker_export_and_publish_release.sh to resolve the data-v{N} "
        "release tag (issue #132)"
    ),
)
@click.option(
    "--svd-factors",
    default=20,
    show_default=True,
    help="Number of SVD factors for recommendations",
)
@click.option(
    "--calibre-db",
    type=click.Path(exists=True),
    default=None,
    envvar="LMELP_CALIBRE_DB",
    help="Path to Calibre metadata.db (optional, enriches palmares with lu/rating)",
)
@click.option(
    "--calibre-virtual-library",
    default=None,
    envvar="LMELP_CALIBRE_VIRTUAL_LIBRARY",
    help="Calibre virtual library tag to filter books (e.g. 'guillaume')",
)
@click.option(
    "--previous-content-hash",
    default=None,
    help="content_hash of the previously published export (issue #128) — "
    "if it matches the new export's content, --previous-version is reused "
    "instead of generating a new version timestamp",
)
@click.option(
    "--previous-version",
    default=None,
    help="version of the previously published export, reused when "
    "--previous-content-hash matches (issue #128)",
)
def main(
    mongo_uri: str,
    output: str,
    force: bool,
    verify: str | None,
    print_room_version: bool,
    svd_factors: int,
    calibre_db: str | None,
    calibre_virtual_library: str | None,
    previous_content_hash: str | None,
    previous_version: str | None,
) -> None:
    """Export MongoDB masque_et_la_plume to SQLite for lmelp-mobile."""

    if print_room_version:
        click.echo(ROOM_VERSION)
        return

    if verify:
        verify_database(Path(verify))
        return

    _check_room_version_consistency()

    output_path = Path(output)

    if output_path.exists():
        if not force:
            click.echo(
                f"Error: {output_path} already exists. Use --force to overwrite."
            )
            raise SystemExit(1)
        output_path.unlink()

    output_path.parent.mkdir(parents=True, exist_ok=True)

    logger.info(f"Connecting to MongoDB: {mongo_uri}")
    client: MongoClient[dict[str, Any]] = MongoClient(mongo_uri)
    mongo_db = client[MONGO_DB]

    logger.info(f"Creating SQLite database: {output_path}")
    con = sqlite3.connect(output_path)
    cur = con.cursor()

    # Schema
    cur.executescript(SCHEMA_SQL)

    # Export collections
    export_episodes(mongo_db, cur)
    auteur_noms = export_auteurs(mongo_db, cur)
    export_livres(mongo_db, cur, auteur_noms)
    critique_noms = export_critiques(mongo_db, cur)
    episode_to_emission = export_emissions(mongo_db, cur)
    export_avis(mongo_db, cur, episode_to_emission, critique_noms)
    export_avis_critiques(mongo_db, cur, episode_to_emission)
    export_passages(mongo_db, cur)

    # Precalculations
    compute_palmares(cur)
    if calibre_db:
        import_calibre_data(cur, calibre_db, calibre_virtual_library)
        build_calibre_hors_masque_table(cur, calibre_db, calibre_virtual_library)
        build_onkindle_table(cur, calibre_db, calibre_virtual_library)
    compute_recommendations(cur, n_factors=svd_factors, calibre_db_path=calibre_db)
    build_search_index(cur)
    update_critique_stats(cur)
    write_metadata(
        cur,
        previous_content_hash=previous_content_hash,
        previous_version=previous_version,
    )

    con.commit()
    con.close()
    client.close()

    logger.info("Export complete.")
    verify_database(output_path)


if __name__ == "__main__":
    main()
