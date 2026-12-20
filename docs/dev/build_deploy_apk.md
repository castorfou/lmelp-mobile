# Build / Deploy apk

Cette page couvre la boucle de développement : compiler un APK **debug** dans le devcontainer, l'installer en USB sur le téléphone et le tester, éventuellement avec une base de données locale. La publication d'une version de l'appli (APK **release** signé, tag `vX.Y.Z`) est décrite dans [Développer, livrer, mettre à jour](livrer_appli.md).

```bash
scripts/build.sh && scripts/deploy.sh
```

## L'APK debug

| | APK debug | APK release |
|---|---|---|
| Identifiant | `com.lmelp.mobile.debug` | `com.lmelp.mobile` |
| Sur le téléphone | « LMELP debug », icône sur fond orange | « Le Masque et la Plume », icône sur fond bleu nuit |
| Signé avec | la clé debug de la machine qui compile | la clé de release `lmelp-release.jks` |

Les deux apps s'installent côte à côte, chacune avec ses propres données (base téléchargée, épingles, palmarès personnel). Tout ce qui est décrit sur cette page vise l'app debug et ne touche jamais à la version release installée.

Les données ne passent pas par l'APK : l'app télécharge la base publiée sur la release `data-v{N}` depuis son écran À propos (voir l'[ADR 0001](adr/0001-separation-maj-appli-donnees.md)). L'APK n'embarque qu'un [extrait minimal](#extrait-minimal-embarque).

## Compiler

```bash
scripts/build.sh
```

`build.sh` lance `./gradlew assembleDebug` depuis la racine du projet (il peut être appelé de n'importe quel sous-dossier) et produit `app/build/outputs/apk/debug/app-debug.apk`. `JAVA_HOME` et `ANDROID_HOME` sont définis par le devcontainer ; à défaut, le script prend `/usr/lib/jvm/java-17-openjdk-amd64` et `/home/vscode/android-sdk`.

Après l'ajout ou le renommage d'un dossier de ressources (`app/src/*/res/...`), faire `./gradlew clean` avant de compiler : le build incrémental peut produire un APK sans les nouvelles ressources.

## Installer sur le téléphone

### Prérequis

- Mode développeur activé sur le téléphone : Paramètres → À propos du téléphone → appuyer 7 fois sur **Numéro de build**.
- **Débogage USB** activé : Paramètres → Options pour les développeurs.
- Téléphone branché en USB, en mode **Transfert de fichiers**, et popup « Autoriser le débogage USB » validée.

`adb devices` doit lister le téléphone. `adb` n'est pas dans le `PATH` : il se trouve dans `~/android-sdk/platform-tools/adb`.

```bash
~/android-sdk/platform-tools/adb devices
```

### deploy.sh

```bash
scripts/deploy.sh
```

`deploy.sh` :

1. vérifie que l'APK debug existe et qu'un téléphone est connecté ;
2. installe l'APK (`adb install -r` si l'app debug est déjà là, ce qui conserve ses données) ;
3. si l'app debug installée a été compilée sur une autre machine (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`, signature différente), la désinstalle puis réinstalle ;
4. lance l'app debug.

Équivalent manuel :

```bash
ADB=~/android-sdk/platform-tools/adb
$ADB install -r app/build/outputs/apk/debug/app-debug.apk
$ADB shell am start -n com.lmelp.mobile.debug/com.lmelp.mobile.MainActivity
$ADB uninstall com.lmelp.mobile.debug      # désinstaller l'app debug
```

`am start` exige le nom de classe complet `com.lmelp.mobile.MainActivity` : la forme courte `com.lmelp.mobile.debug/.MainActivity` se résout en `com.lmelp.mobile.debug.MainActivity`, qui n'existe pas.

### Le téléphone n'apparaît pas dans `adb devices`

Commencer par regarder si le laptop voit le téléphone au niveau USB :

```bash
lsusb | grep -i google
```

Pour suivre les branchements en direct : `journalctl -kf | grep -i usb`. Un branchement réussi affiche `New USB device found, idVendor=18d1` puis `Product: Pixel 9 Pro`.

#### `lsusb` ne voit pas le téléphone

Le téléphone peut charger sans qu'aucune connexion de données ne passe. Dans ce cas, ni le redémarrage du téléphone, ni `adb kill-server`, ni le redémarrage du laptop n'y changent quoi que ce soit. Le problème est physique :

1. changer de câble : utiliser un câble qui transmet les données, pas un câble de charge seule ;
2. nettoyer le port USB-C du téléphone (les peluches de poche bloquent souvent les données alors que la charge passe) ;
3. essayer un autre port du laptop, branché directement et non via un hub.

Si le lien USB reste instable, passer au [débogage sans fil](#debogage-sans-fil).

#### `lsusb` voit le téléphone mais `adb devices` reste vide

Dans l'ordre :

1. déverrouiller le téléphone : la popup « Autoriser le débogage USB » n'apparaît qu'écran déverrouillé ;
2. vérifier que le débogage USB est activé et ne pas changer de mode USB pendant la manipulation, car chaque changement déconnecte puis reconnecte le téléphone ;
3. révoquer les autorisations de débogage USB sur le téléphone, puis relancer `adb devices` : la popup d'autorisation doit réapparaître ;
4. `adb kill-server && adb -a start-server` ;
5. redémarrer le téléphone.

### Débogage sans fil

Le débogage sans fil évite complètement le câble. Le téléphone et le laptop doivent être sur le même réseau Wi-Fi, et **le VPN du téléphone doit être coupé** (icône de clé dans la barre d'état). Sinon, l'écran affiche l'IP du tunnel VPN (par exemple `10.111.222.1`), qui n'est pas joignable depuis le laptop.

Sur le téléphone : Options pour les développeurs → **Débogage sans fil** → activer, puis **Associer l'appareil avec un code d'association**. L'écran affiche une adresse `IP:port` et un code à 6 chiffres.

```bash
adb pair 192.168.50.156:PORT_ASSOCIATION CODE
```

Après l'association, adb se connecte en général tout seul. `adb devices` liste alors un appareil `adb-<série>-xxxx._adb-tls-connect._tcp`. Sinon, se connecter avec l'adresse « Adresse IP et port » de l'écran principal, dont le port est différent de celui de l'association :

```bash
adb connect 192.168.50.156:PORT
```

L'association est mémorisée. Les fois suivantes, il suffit de réactiver le débogage sans fil sur le téléphone, mais le port change à chaque activation.

`adb mdns services` ne trouve rien avec l'adb du paquet Debian. Pour retrouver l'IP du téléphone, résoudre plutôt le nom mDNS affiché à l'écran :

```bash
getent hosts Android_XXXXXXXX.local
```

`deploy.sh` fonctionne de la même façon en Wi-Fi.

Avec l'adb du SDK Android (`/home/vscode/android-sdk/platform-tools/adb`), `adb mdns services` annonce bien le téléphone et son port du moment. Quand le téléphone apparaît deux fois dans `adb devices` (transport mDNS et adresse IP), `adb install` répond `more than one device/emulator` : viser `adb -s IP:PORT`.

#### Le Wi-Fi marche quelques secondes, puis plus rien (lien direct TDLS)

Cas vécu le 5 décembre 2026, pendant l'issue #217. Le téléphone est annoncé en mDNS, `adb connect` réussit parfois, puis la liaison se fige.

**Symptômes**

- `adb install` se fige, et même `adb shell echo ok` n'obtient plus de réponse.
- Le TCP expire vers le port du téléphone, y compris vers des ports fermés (on attendrait un refus). Le `ping` perd 100 % des paquets, et l'ARP du téléphone répond plusieurs secondes en retard.
- Une reconnexion du Wi-Fi **du laptop** (ou un redémarrage du laptop) ouvre une fenêtre de quelques secondes à une minute où tout passe. Redémarrer le téléphone, relancer le débogage sans fil ou couper le VPN du téléphone n'y change rien.
- Le laptop atteint la box, le téléphone atteint la box, mais le laptop n'atteint pas le téléphone. Le port du débogage sans fil change à chaque reconnexion : c'est normal, ce n'est pas la panne.

**Cause**

Le laptop et le téléphone établissent un **lien Wi-Fi direct TDLS** (802.11z), qui contourne la box. Ce lien n'est utilisable que dans un sens : le laptop envoie par là, le téléphone ne répond pas. `iw dev wlp1s0 station dump` liste alors, en plus de la box, une station qui porte l'adresse MAC du téléphone, avec `TDLS peer: yes` et des compteurs déséquilibrés (726 paquets émis, 7 reçus lors du diagnostic). Le lien se recrée dès qu'un trafic notable circule, par exemple l'envoi d'un APK, d'où les fenêtres brèves juste après une nouvelle association.

**Diagnostic**

Le conteneur est en `--network=host` : il voit le vrai Wi-Fi du laptop. `.devcontainer/postCreateCommand.sh` y installe `iw`, `ping`, `arping`, `tcpdump` (à lancer avec `sudo`, `CAP_NET_RAW` est disponible), `traceroute`, `nc` et `ethtool`. `nmcli` ne fonctionne pas dans le conteneur, faute du D-Bus de NetworkManager.

```bash
iw dev wlp1s0 link                                  # borne (BSSID), bande, signal, débits
iw dev wlp1s0 station dump | grep -E "^Station|TDLS|tx packets|rx packets"
ping -c 30 -i 0.2 192.168.1.254                     # vers la box : sain = 0 % de perte, 2 à 5 ms
ping -c 5 IP_DU_TELEPHONE
sudo tcpdump -ni wlp1s0 host IP_DU_TELEPHONE        # des SYN partent, aucun SYN-ACK ne revient
```

**Correctif**

À lancer dans un terminal **du laptop** : le conteneur n'a pas `CAP_NET_ADMIN`.

```bash
sudo wpa_cli -i wlp1s0 tdls_teardown ADRESSE_MAC_DU_TELEPHONE   # casse le lien existant
sudo wpa_cli -i wlp1s0 set tdls_disabled 1                      # interdit d'en créer d'autres
iw dev wlp1s0 station dump | grep -E "^Station|TDLS"            # seule la box doit rester, TDLS peer: no
```

Après cela, le téléphone répond au ping (5 paquets sur 5), `adb connect` aboutit, l'installation de l'APK (24 Mo) prend 10 secondes et un `adb push` de 9,8 Mo atteint 39 Mo/s.

⚠️ `tdls_disabled` ne vaut que jusqu'au redémarrage de `wpa_supplicant` (redémarrage du laptop, ou parfois reconnexion du Wi-Fi). Pour que la protection tienne, il faut la reposer à chaque connexion : voir le correctif durable ci-dessous.

**Correctif durable** (en place depuis le 6 décembre 2026, vérifié le 20 décembre)

Un script NetworkManager rejoue le correctif chaque fois que l'interface Wi-Fi passe à `up`. Il se pose une fois sur le laptop, avec `sudo`, dans `/etc/NetworkManager/dispatcher.d/90-wifi-no-tdls` (propriétaire `root`, droits `755` : NetworkManager ignore un script modifiable par d'autres) :

```sh
#!/bin/sh
# Lien TDLS laptop <-> Pixel unidirectionnel : casse adb sans fil
[ "$1" = "wlp1s0" ] && [ "$2" = "up" ] || exit 0
wpa_cli -i "$1" set tdls_disabled 1
iw dev "$1" set power_save off
logger -t 90-wifi-no-tdls "tdls_disabled=1 et power_save off posés sur $1"
```

La veille Wi-Fi se coupe aussi dans la configuration de NetworkManager, dans `/etc/NetworkManager/conf.d/zz-wifi-powersave-off.conf` :

```ini
[connection]
wifi.powersave = 2
```

⚠️ Le nom du fichier compte : Ubuntu fournit `default-wifi-powersave-on.conf`, et NetworkManager lit les fichiers de `conf.d` dans l'ordre alphabétique, le dernier gagnant. Un fichier nommé `99-…` est lu **avant** celui d'Ubuntu et perd ; `zz-…` est lu après.

Remplacer `wlp1s0` par le nom de l'interface si besoin (`ip -br link`). Vérification, après une reconnexion du Wi-Fi :

```bash
iw dev wlp1s0 get power_save                      # Power save: off
iw dev wlp1s0 station dump | grep -i tdls         # TDLS peer: no (jamais yes)
journalctl -b -t 90-wifi-no-tdls | tail -3        # une ligne à chaque connexion
```

**Ce qui a été écarté**

| Piste | Verdict |
|---|---|
| VPN du téléphone | coupé, aucun effet |
| Économie d'énergie du téléphone | vidéo en cours pendant le test, aucun effet |
| État du téléphone | redémarrage, aucun effet |
| Débogage sans fil désactivé par Android | resté actif en permanence |
| Signal ou portée du laptop | −44 dBm en 5 GHz, aucune perte radio |
| Économie d'énergie Wi-Fi du laptop (`iw dev wlp1s0 get power_save`) | la couper (`sudo iw dev wlp1s0 set power_save off`) a ramené les pertes vers la box de 10 % à 0 %, mais n'a pas rétabli le téléphone |

**Latence en dents de scie après le correctif TDLS**

Après le correctif, la latence vers la box restait en dents de scie (de 2 ms à plus de 100 ms, moyenne d'environ 37 ms) alors qu'elle devrait rester sous 5 ms. Trois causes distinctes, traitées séparément :

| Cause | Symptôme | Correctif |
|---|---|---|
| Balayage de reconnexion Bluetooth du contrôleur, qui partage la radio avec le Wi-Fi (MediaTek MT7922) | latence en dents de scie sur le laptop, même avec un Wi-Fi sain | `/etc/bluetooth/main.conf`, section `[LE]` : `ScanIntervalAutoConnect=1024` et `ScanWindowAutoConnect=32`, puis redémarrer le service Bluetooth |
| Scan Wi-Fi périodique de NetworkManager (`bgscan simple:30:-65:300`, dès que plusieurs bornes sont visibles) | une salve de pics d'environ 5 s toutes les 5 minutes | verrouiller le profil sur la borne (ci-dessous) |
| Borne lointaine, signal faible, changements de borne entre une box et un répéteur | pics, pertes de paquets, coupures | rester près de la borne choisie |

Pour verrouiller le profil sur la borne (NetworkManager supprime alors les scans périodiques) :

```bash
sudo nmcli connection modify "NOM_DU_PROFIL" 802-11-wireless.bssid ADRESSE_MAC_DE_LA_BORNE
nmcli connection up "NOM_DU_PROFIL"          # coupe le Wi-Fi une ou deux secondes
# retour arrière : la même commande modify avec "" à la place de l'adresse
```

⚠️ Verrouillé, le laptop ne bascule plus sur un répéteur : à ne faire que si l'on reste près de la borne choisie. Le profil contient le mot de passe Wi-Fi : ne pas le versionner.

Résultat (mesures du 15 décembre 2026, laptop dans le salon, verrouillé sur la box) : 0,06 % à 0,3 % des pings vers la box dépassent 30 ms. La cause du démarrage de la panne (environ une semaine avant le diagnostic) n'a pas été établie.

## Tester avec une base complète

L'app debug télécharge la base publiée, comme la release. Pour tester une base qui n'est pas encore publiée (modification du script d'export, nouvelle donnée), il faut la générer localement puis la pousser sur le téléphone.

### Générer une base complète locale

Les paramètres d'export (URI MongoDB, chemin Calibre, virtual library) sont lus dans `scripts/.env` (modèle : `scripts/.env.example`).

```bash
python scripts/export_mongo_to_sqlite.py --force --output /tmp/lmelp_complete.db
```

`LMELP_CALIBRE_DB` doit être renseigné dans `scripts/.env` : sans Calibre, `calibre_in_library` et `calibre_lu` valent 0 pour tous les livres, le filtre « Lus » est vide et aucun ✓ n'est affiché. `LMELP_CALIBRE_DB` doit désigner le `metadata.db` d'une bibliothèque complète : l'export y lit aussi les couvertures des livres.

Les tests Python qui ont besoin de volume réel (recherche plein texte, recommandations SVD) utilisent cette base via `LMELP_DB_PATH` :

```bash
LMELP_DB_PATH=/tmp/lmelp_complete.db pytest
```

### Pousser une base sur le téléphone

Le conteneur `lmelp-export` (stack `docker-lmelp`) exporte la base et la pousse directement dans l'app debug d'un téléphone branché au laptop, puis relance l'app :

```bash
# Sur le laptop, téléphone branché en USB
adb -a start-server                          # -a obligatoire : le daemon écoute sur 0.0.0.0
docker exec lmelp-export export-and-push
```

La commande vise `com.lmelp.mobile.debug` (variable `APP_PACKAGE` du conteneur) : elle remplace la base avec `adb shell run-as`, qui n'est autorisé que sur une app debuggable. La version release n'est pas concernée.

Sans le conteneur `lmelp-export`, on peut pousser à la main la base générée plus haut (vérifié le 5 décembre 2026, en Wi-Fi comme en USB). L'app doit avoir été lancée une fois, pour que Room crée `databases/` :

```bash
A="adb -s IP:PORT"        # ou simplement adb en USB
$A shell am force-stop com.lmelp.mobile.debug
$A push /tmp/lmelp_complete.db /data/local/tmp/lmelp.db
$A shell "run-as com.lmelp.mobile.debug sh -c 'rm -f databases/lmelp.db-shm databases/lmelp.db-wal && cp /data/local/tmp/lmelp.db databases/lmelp.db'"
$A shell "rm -f /data/local/tmp/lmelp.db"
$A shell am start -n com.lmelp.mobile.debug/com.lmelp.mobile.MainActivity
```

⚠️ **`adb shell` perd les guillemets internes** : `adb shell run-as pkg sh -c 'rm -f a && cp b c'` exécute `sh -c rm`, qui échoue avec `rm: Needs 1 argument` et ne copie rien, **sans que la commande sorte en erreur**. Toute la commande distante doit tenir dans une seule chaîne entre guillemets, comme ci-dessus. Vérifier la taille après coup : `adb shell "run-as com.lmelp.mobile.debug ls -l databases/"` doit montrer la taille de la base complète (environ 9,8 Mo), pas celle de la mini-DB (225 Ko). Les fichiers `-shm` et `-wal` sont supprimés avant la copie, sinon Room rejoue un journal de l'ancienne base (même bug WAL que l'issue #101). Le nom de classe doit être complet pour `am start` (voir plus haut).

L'image `ghcr.io/castorfou/lmelp-mobile-export` est construite par `.github/workflows/build-export-image.yml`. Sur `main`, le workflow appelle ensuite l'API Watchtower du NAS, qui redémarre `lmelp-export` sur la nouvelle image (secret `WATCHTOWER_TOKEN`). Le service est défini dans le dépôt [castorfou/docker-lmelp](https://github.com/castorfou/docker-lmelp).

## Extrait minimal embarqué

`app/src/main/assets/lmelp.db` est un extrait réel minimal (les 3 émissions les plus anciennes), pas la base complète (voir l'[ADR 0002](adr/0002-distribution-app-mini-db-embarquee.md)) : l'app télécharge la vraie base, et un extrait minimal rend visible toute panne de ce téléchargement.

Pour le régénérer à partir d'une base complète :

```bash
python scripts/build_mini_db.py --source /tmp/lmelp_complete.db --output app/src/main/assets/lmelp.db --nb-emissions 3
```

!!! warning "Ne jamais exporter la base complète dans les assets"
    `python scripts/export_mongo_to_sqlite.py --force --output app/src/main/assets/lmelp.db` produirait une base complète : le test `TestTailleMinimale` (`tests/test_lmelp_db_integrity.py`) échoue. Toujours passer par `build_mini_db.py`.

Room ne copie l'asset qu'à la première ouverture de la base. Après une régénération sans changement de version Room, `deploy.sh` (`adb install -r`) ne suffit pas : désinstaller l'app debug d'abord.

```bash
~/android-sdk/platform-tools/adb uninstall com.lmelp.mobile.debug
scripts/build.sh && scripts/deploy.sh
```

## Cache des couvertures (Coil)

Les couvertures sont chargées depuis `url_cover` et mises en cache par Coil dans `getExternalFilesDir()/coil_image_cache` (25 MB maximum).

Android Backup sauvegarde ce cache sur Google Drive et le restaure à la réinstallation. En usage normal, Android fait cette sauvegarde automatiquement, environ toutes les 24 h, téléphone en charge et en Wi-Fi.

En développement, forcer la sauvegarde avant de désinstaller l'app debug pour ne pas perdre les images :

```bash
ADB=~/android-sdk/platform-tools/adb
$ADB shell "bmgr backupnow com.lmelp.mobile.debug"
$ADB uninstall com.lmelp.mobile.debug
scripts/build.sh && scripts/deploy.sh      # les images sont restaurées depuis Google Drive
```

Nombre d'images en cache :

```bash
~/android-sdk/platform-tools/adb shell "ls /sdcard/Android/data/com.lmelp.mobile.debug/files/coil_image_cache/*.1 2>/dev/null | wc -l"
```

## Environnement Python

Le venv de travail est `/tmp/venv`. Les dépendances sont déclarées dans `pyproject.toml` et figées dans `uv.lock` :

```bash
uv sync --active --all-extras     # installer / mettre à jour le venv
uv lock                           # après une modification de pyproject.toml (commiter uv.lock)
```
