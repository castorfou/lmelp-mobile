# Issue #211 — Passages vérifiés : rond doré, pas de signalement

Suite de [back-office-lmelp#446](https://github.com/castorfou/back-office-lmelp/issues/446). Spécification retenue : [commentaire de l'issue](https://github.com/castorfou/lmelp-mobile/issues/211#issuecomment-7382725832).

## Règle

Un Passage est **vérifié** s'il est figé (`passages.fige: true`) **ou** si son épisode est validé (`episodes.passages_valides_le` non nul). back-office-lmelp ne stocke pas ce résultat (il le calcule dans son API) : le mobile le recalcule **à l'export**.

## Décisions

- Calcul à l'export, colonne `passages.verifie INTEGER NOT NULL DEFAULT 0` → **schéma Room 11** (`ROOM_VERSION` dans `scripts/export_mongo_to_sqlite.py`, `version = 11` dans `app/src/main/java/com/lmelp/mobile/data/db/LmelpDatabase.kt`). Alternative écartée : exporter `fige` et `passages_valides_le` bruts et calculer côté appli (règle dupliquée).
- Rendu repris de lmelp : fond or `#ffd700`, bord 2 dp et icône ▶ bleus `#0d6efd`, description « Écouter le Passage — Passage vérifié ».
- Pas repris : l'état « en lecture » du rond (fond bleu, icône dorée), car le rond mobile n'a pas d'état de lecture.

## Modifications

### Export Python
- `scripts/export_mongo_to_sqlite.py` : `export_passages` lit d'abord les épisodes validés (`episodes.find({"passages_valides_le": {"$ne": None}})`, puis re-filtre en Python sur `ep.get("passages_valides_le")` pour que le test « validation nulle » ait du sens avec un mock), puis `verifie = 1 if p.get("fige") or episode_id in episodes_valides else 0`. INSERT à 6 colonnes.
- `scripts/build_mini_db.py` inchangé (copie `SELECT *`).
- Tests : `tests/test_export_passages.py` (figé, épisode validé, ni l'un ni l'autre, validation `None`), `tests/test_build_mini_db.py` (la fixture insère `verifie`, et la mini-DB le conserve).

### Appli
- `PassageEntity.verifie: Int` (`@ColumnInfo(defaultValue = "0")`, même convention que `calibre_lu`) dans `data/model/Entities.kt`. `PassageUi.verifie: Boolean` et `PassageEntity.toUi` dans `data/model/UiModels.kt`. `PassageEcoute.verifie` recopié par `passageEcoute()` dans `data/ecoute/PassageEcoute.kt` (le Passage suivant en hérite, car il est construit par la même fonction).
- `ui/lecteur/LecteurPassageBar.kt` :
  - constantes `OR_PASSAGE_VERIFIE` et `BLEU_PASSAGE_VERIFIE` ;
  - fonction pure `styleRondEcoute(verifie, primaire, surPrimaire)` → `StyleRondEcoute(fond, bord?, icone, description)` ;
  - `BoutonEcouterPassage(..., verifie = false)` ;
  - `peutSignaler(state)` ;
  - dans la barre du lecteur, l'étiquette « ✓ Passage vérifié » remplace le drapeau Signaler.
- `ui/emissions/EmissionDetailScreen.kt` (`LivreCard`) et `ui/emissions/LivreDetailScreen.kt` (`EmissionGroupHeader`) passent `passage.verifie` au rond.
- Tests : `app/src/test/java/com/lmelp/mobile/PassageVerifieTest.kt`. Pas de tests Compose dans le projet : la logique visuelle est isolée dans des fonctions pures testables (`Color` fonctionne en test JVM).

### Données
- Mini-DB `app/src/main/assets/lmelp.db` régénérée au schéma 11 (0 Passage vérifié sur 9 : elle ne permet pas de voir le rond doré).
- Base complète (Mongo du NAS) : 88 Passages vérifiés sur 2040.
- Release `data-v11` publiée à la main pour le test sur appareil (procédure de `docs/dev/schema-migration-workflow.md`). Le pipeline du NAS la remplace après le merge.

## Pièges

- Sur ce poste, deux transports adb existent vers le même Pixel (IP:5555 et mDNS `adb-tls-connect`) → `adb: more than one device/emulator`. Cibler avec `ANDROID_SERIAL=192.168.1.173:5555`.
- Après le merge, les applis encore au schéma 10 ne reçoivent plus de mises à jour de données (`data-v10` n'est plus publiée) tant qu'elles ne sont pas mises à jour (comportement voulu depuis #132).

Validé sur le Pixel 9 Pro par l'utilisateur : « ça marche parfaitement ».
