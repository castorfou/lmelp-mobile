"""Tests TDD pour l'export des Passages et du chemin audio des épisodes (issue #197).

Un Passage est la portion de l'audio d'un épisode où les critiques parlent
d'un livre (collection MongoDB `passages`, écrite par back-office-lmelp).
Contrat : castorfou/lmelp-mobile#195.
"""

import sqlite3
import sys
from pathlib import Path
from unittest.mock import MagicMock


sys.path.insert(0, str(Path(__file__).parent.parent / "scripts"))

import export_mongo_to_sqlite as script


def _make_db() -> sqlite3.Connection:
    """Base au schéma réel, avec un épisode et un livre existants."""
    con = sqlite3.connect(":memory:")
    con.executescript(script.SCHEMA_SQL)
    con.execute(
        "INSERT INTO episodes (id, titre) VALUES ('ep1', 'Épisode 1'), ('ep2', 'Épisode 2')"
    )
    con.execute(
        "INSERT INTO livres (id, titre) VALUES ('l1', 'Livre 1'), ('l2', 'Livre 2')"
    )
    con.commit()
    return con


def _passage(**overrides: object) -> dict:
    doc = {
        "_id": "p_instable",
        "episode_oid": "ep1",
        "titre": "Livre 1",
        "livre_oid": "l1",
        "debut_ms": 267480,
        "fin_ms": 934740,
        "origine": "auto",
        "supprime": False,
    }
    doc.update(overrides)
    return doc


def _export(con: sqlite3.Connection, docs: list[dict]) -> list[tuple]:
    mongo_db = MagicMock()
    mongo_db.passages.find.return_value = docs
    script.export_passages(mongo_db, con.cursor())
    con.commit()
    return con.execute(
        "SELECT episode_id, livre_id, debut_ms, fin_ms, origine FROM passages "
        "ORDER BY episode_id, livre_id, debut_ms"
    ).fetchall()


def test_passage_avec_livre_est_exporte_avec_ses_bornes_en_ms():
    rows = _export(_make_db(), [_passage()])
    assert rows == [("ep1", "l1", 267480, 934740, "auto")]


def test_passage_sans_livre_n_est_pas_exporte():
    """Un Passage sans livre attend une validation dans le back-office."""
    rows = _export(
        _make_db(),
        [_passage(livre_oid=None), _passage(episode_oid="ep2", livre_oid="l2")],
    )
    assert rows == [("ep2", "l2", 267480, 934740, "auto")]


def test_passage_supprime_n_est_pas_exporte():
    rows = _export(_make_db(), [_passage(supprime=True)])
    assert rows == []


def test_passage_orphelin_est_ignore_sans_planter():
    """Épisode ou livre absent de l'export : ignoré, comme les avis orphelins (#127)."""
    rows = _export(
        _make_db(),
        [
            _passage(livre_oid="livre_fantome"),
            _passage(episode_oid="episode_fantome"),
            _passage(episode_oid="ep2", livre_oid="l2"),
        ],
    )
    assert rows == [("ep2", "l2", 267480, 934740, "auto")]


def test_bornes_ecrites_en_flottant_sont_exportees_en_entiers():
    rows = _export(_make_db(), [_passage(debut_ms=1000.0, fin_ms=2000.0)])
    assert rows == [("ep1", "l1", 1000, 2000, "auto")]
    assert isinstance(rows[0][2], int)


def test_deux_passages_d_un_meme_livre_dans_une_emission_sont_exportes():
    """Issue #217 : deux coups de cœur séparés dans le temps, deux Passages."""
    con = _make_db()
    rows = _export(
        con,
        [
            _passage(debut_ms=900000, fin_ms=1000000),
            _passage(_id="autre", debut_ms=100000, fin_ms=200000),
        ],
    )
    assert rows == [
        ("ep1", "l1", 100000, 200000, "auto"),
        ("ep1", "l1", 900000, 1000000, "auto"),
    ]
    columns = [row[1] for row in con.execute("PRAGMA table_info(passages)")]
    assert "id" not in columns  # pas d'_id Mongo : il n'est pas stable


def test_deux_passages_au_meme_debut_n_en_font_qu_un_avec_un_warning(caplog):
    """Même (épisode, livre, début) : le doublon est écarté, l'export continue."""
    con = _make_db()
    with caplog.at_level("WARNING"):
        rows = _export(
            con, [_passage(), _passage(_id="doublon", fin_ms=999999, origine="manuel")]
        )
    assert rows == [("ep1", "l1", 267480, 934740, "auto")]
    assert "doublon" in caplog.text.lower()


def test_passages_entrent_dans_le_content_hash():
    """Une correction de Passage doit produire une nouvelle release (#128)."""
    con = _make_db()
    _export(con, [_passage()])
    avant = script.compute_content_hash(con.cursor())
    con.execute("UPDATE passages SET fin_ms = fin_ms + 1000")
    assert script.compute_content_hash(con.cursor()) != avant


def test_audio_rel_filename_exporte_dans_episodes():
    con = sqlite3.connect(":memory:")
    con.executescript(script.SCHEMA_SQL)
    mongo_db = MagicMock()
    mongo_db.episodes.find.return_value = [
        {
            "_id": "ep1",
            "titre": "Épisode 1",
            "audio_rel_filename": "2026/24613-15.11.2026-ITEMA_x.m4a",
        },
        {"_id": "ep2", "titre": "Épisode 2"},
    ]
    script.export_episodes(mongo_db, con.cursor())
    rows = con.execute(
        "SELECT id, audio_rel_filename FROM episodes ORDER BY id"
    ).fetchall()
    assert rows == [("ep1", "2026/24613-15.11.2026-ITEMA_x.m4a"), ("ep2", None)]


def test_passage_sans_bornes_ou_bornes_inversees_est_ignore_sans_planter():
    """Un document incohérent ne doit pas bloquer tout l'export (même logique que #127)."""
    sans_fin = _passage()
    del sans_fin["fin_ms"]
    rows = _export(
        _make_db(),
        [
            sans_fin,
            _passage(livre_oid="l2", debut_ms=5000, fin_ms=4000),
            _passage(episode_oid="ep2", livre_oid="l2"),
        ],
    )
    assert rows == [("ep2", "l2", 267480, 934740, "auto")]


# --- Passage vérifié (issue #211, suite de back-office-lmelp#446) ---------------


def _verifie_par_livre(docs: list[dict], episodes: list[dict]) -> dict[str, int]:
    """Exporte [docs] avec [episodes] côté Mongo ; renvoie livre_id → verifie."""
    con = _make_db()
    mongo_db = MagicMock()
    mongo_db.passages.find.return_value = docs
    mongo_db.episodes.find.return_value = episodes
    script.export_passages(mongo_db, con.cursor())
    return dict(con.execute("SELECT livre_id, verifie FROM passages").fetchall())


def test_passage_fige_est_verifie():
    assert _verifie_par_livre([_passage(fige=True)], []) == {"l1": 1}


def test_passage_d_un_episode_valide_est_verifie():
    episodes = [{"_id": "ep1", "passages_valides_le": "2026-12-02T19:08:19"}]
    assert _verifie_par_livre([_passage(fige=False)], episodes) == {"l1": 1}


def test_passage_ni_fige_ni_valide_n_est_pas_verifie():
    episodes = [{"_id": "ep2", "passages_valides_le": "2026-12-02T19:08:19"}]
    assert _verifie_par_livre([_passage()], episodes) == {"l1": 0}


def test_validation_nulle_ne_rend_pas_le_passage_verifie():
    episodes = [{"_id": "ep1", "passages_valides_le": None}]
    assert _verifie_par_livre([_passage()], episodes) == {"l1": 0}
