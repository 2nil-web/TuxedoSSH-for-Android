# TuxedoSSH

**Give your SSH session a smart and fancy look !**

[English](README.md) · **Français** · [Español](README.es.md)

*Si vous voulez la version pour PC, Windows ou Android, [allez là](https://github.com/2nil-web/TuxedoSSH).*

![](SmartTuxSSH.png "TuxedoSSH")

## Le point de départ

L'idée initiale était de créer une application Android permettant aux utilisateurs d'exécuter des commandes via une session SSH et d'interagir avec ses résultats à l'aide d'une interface graphique configurable et personnalisable.

J'ai d'abord testé plusieurs applications qui semblaient correspondre à mon idée, comme « SSH Button » ou « SSH Command Widget »… Mais aucune ne m'a pleinement convaincu, ou alors il s'agissait d'applications payantes, ce qui, pour moi, revient au même, n'étant pas disposé à payer pour cela.

J'ai donc décidé de solliciter une IA pour développer ce type d'application… Et après plusieurs itérations, j'ai obtenu quelque chose qui, du moins pour moi, répond aux besoins.

Il s'agit donc, d'une application qui interprète les sorties d'une série de commandes provenant du serveur SSH, commandes qui peuvent être intégrées à des scripts ou des programmes de toute nature, mais doivent être au format JSON.

On peut donc la considérer comme un navigateur web (très limité), mais via une session SSH et avec des données JSON comme langage de définition et structuration de son interface côté client, le choix du langage côté serveur restant complétement ouvert.

Voilà donc, après cette brève digression, commençons par une …

## Introduction formelle

Client SSH pour Android qui interprète des blocs JSON émis par le serveur pour construire une interface interactive (boutons, champs, tableaux, listes, cases à cocher, barres de progression), avec une vue « Brut » pour le terminal classique.

- Spécification normative : [TuxedoUI protocol version 1](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/PROTOCOL.fr.md) (`"spec": "tuxedo-ui/1"` ; copie locale : `../00-TuxedoUIProtocol/PROTOCOL.fr.md`). Le [PROTOCOL.md](PROTOCOL.md) de ce dépôt est un **profil d’implémentation non normatif** : il recense le sous-ensemble pris en charge et, pour chaque point, la section de la référence sur laquelle il se base ([profil français](PROTOCOL.fr.md)). [TuxedoSSH for PC](https://github.com/2nil-web/TuxedoSSH) implémente le même sous-ensemble de TuxedoUI protocol version 1.
- **Le JSON strict est le format de données de base et le défaut** pour les documents comme pour les réponses (référence §1.3). L’entrée JSON5 est activable dans les **Réglages** ou pour une seule connexion (`Use general setting` / `Enable JSON5` / `Strict JSON`). La grammaire acceptée est JSON5 (ECMAScript 5.1) : commentaires, virgules finales, clés non citées, guillemets simples, nombres hexadécimaux, échappements `\uXXXX` et espaces/terminateurs de ligne JSON5 ; les échappements ES6 `\u{...}` ne sont pas acceptés. Le HJSON n’est pas implémenté. Les réponses sont des lignes JSON strict ; aucun `replyFormat` n’est annoncé, ce que la référence définit comme le défaut (§§1.3, 7). Voir [PROTOCOL.md](PROTOCOL.md) §§1–4.
- Exemples serveur en **bash, Python et Node.js** : [server/](server/README.md) (bibliothèque d'émission, `salut`, `monitor`, et `demo_complete` qui illustre tous les cas de ce profil d’implémentation)
- Langues de l'application : anglais, français, espagnol, allemand, italien, portugais, arabe et chinois simplifié, avec un sélecteur dans l'application (immédiat et persistant) ainsi que le réglage par appli d'Android 13+
- Licence : MIT

## Compiler et installer (Windows 11)

Prérequis : Android Studio (il fournit le JDK 17, le SDK et `adb`).

1. Dans le SDK Manager, installez **Android SDK Platform 36** et **Build-Tools 36.0.0** (le projet utilise `compileSdk = 36`). Si une licence manque, Gradle le dit : acceptez-la.
2. Ouvrez le dossier `TuxedoSSH` dans Android Studio (*Open*), attendez la synchronisation Gradle.
3. Branchez le téléphone (débogage USB activé) et appuyez sur *Run*. Ou en ligne de commande :
   ```
   gradlew.bat assembleDebug
   adb install -r app\build\outputs\apk\debug\app-debug.apk
   ```
   Le wrapper Gradle (8.14.3) est fourni ; il télécharge Gradle au premier lancement.

Compatibilité : `minSdk = 24` (Android 7.0) jusqu'à `targetSdk = 36` (Android 16).

### Si la synchronisation Gradle échoue

Les versions des dépendances sont dans `gradle/libs.versions.toml` (AGP 8.13.0, Kotlin 2.2.20, Compose BOM 2025.09.00, sshlib 2.2.52, AndroidSVG 1.4). Elles n'ont pas pu être résolues sur Maven depuis l'environnement où le projet a été écrit : une erreur de version ou d'API est donc possible au premier build. Copiez le message d'erreur complet pour le correctif. Cas prévisibles :

- *« minSdkVersion 24 cannot be smaller than version XX declared in library »* : relevez `minSdk` dans `app/build.gradle.kts` à la valeur indiquée.
- *Erreur de compilation dans `ssh/SshTransport.kt`* : c'est le seul fichier qui touche à la bibliothèque SSH ; l'API a pu changer entre versions de sshlib.

## Utilisation

1. **+** : ajoutez une connexion (hôte, port, utilisateur, mot de passe **ou** fichier de clé privée). Les clés PEM/OpenSSH sont acceptées ; `.ppk` (PuTTY) ne l'est pas : convertissez avec `puttygen clé.ppk -O private-openssh -o id_rsa`.
2. Touchez la connexion. Avec un mot de passe, il est demandé ; avec une clé, la phrase secrète n'est demandée **que si la clé en a une** (détection automatique du chiffrement des clés OpenSSH, PEM et PKCS#8, sans la déchiffrer) : une clé sans phrase secrète connecte directement. Rien de tout cela n'est enregistré. Option « Commande à lancer » (dans la connexion) : texte envoyé au shell dès la connexion, comme tapé au clavier, par exemple `bash ~/salut.sh`. Avec `exec bash ~/salut.sh`, la session se ferme à la fin du script.
3. À la première connexion, l'empreinte de la clé du serveur est affichée : comparez-la avec `ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub` puis acceptez. Si elle change plus tard, l'application prévient et demande une nouvelle confirmation.
4. Sur le serveur, copiez le dossier `server/` puis lancez `bash bash/demo_complete.sh`, `python3 python/demo_complete.py` ou `node node/demo_complete.js` (détails dans [server/README.md](server/README.md)). Pour un lancement automatique, mettez cette commande dans « Commande à lancer » de la connexion.
5. Le serveur peut aussi **ordonner la sortie** du client : bloc `{"v":1,"exit":"session"}` (ferme la session et revient à la liste des connexions) ou `"app"` (ferme aussi l'application), voir `PROTOCOL.md`. Quand la session se ferme (fin du script, coupure réseau, serveur redémarré…), une bannière propose **Reconnecter** : la connexion est relancée en un appui, avec la même commande de démarrage. Le mot de passe (ou la phrase secrète) déjà saisi est réutilisé **sans être enregistré** : il reste en mémoire seulement tant que cette page de session est ouverte, et est effacé par *Fermer* / *Retour*. Il n'est redemandé que si la connexion n'avait jamais abouti (mot de passe probablement faux).
6. **Relancer depuis le début** : tirez l'écran de la session vers le bas, qu'elle soit ouverte, fermée ou en cours de connexion. Une confirmation n'est demandée que si la session est **ouverte et affiche une interface JSON** (la relance interrompt les programmes qui s'y exécutent) ; sur une session fermée, ou qui n'a reçu aucun bloc JSON, la relance est immédiate.
7. **Liste des connexions** : un appui connecte ; un appui long (ou le bouton ⋮ dans les modes Liste, Détails et Mosaïques) ouvre le menu **Se connecter / Modifier / Dupliquer / Créer un raccourci / Supprimer**. La vue Brut est toujours disponible ; le bouton *Mode debug* / *Mode normal* permet de basculer entre l'interface interprétée et le flux brut pendant la session. *Créer un raccourci* épingle la connexion sur l'écran d'accueil Android (comme « Ajouter à l'écran d'accueil » de Chrome) : un appui sur l'icône lance directement la connexion, après avoir demandé le mot de passe ou la phrase secrète si nécessaire. Sur Xiaomi (HyperOS/MIUI) : Paramètres > Applications > TuxedoSSH > Autres autorisations > Raccourcis écran d'accueil > Toujours autoriser. Un message avec un bouton *Paramètres* s'affiche désormais après chaque demande ; les connexions sont aussi proposées lors d'un appui long sur l'icône de l'application (il suffit alors de glisser la connexion sur l'écran d'accueil). *Dupliquer* crée « X (copie) » juste après l'original, avec une copie de la clé privée importée. *Supprimer* demande une confirmation et efface aussi la clé importée.
8. **Icône d'une connexion** : dans l'édition, choisissez un emoji ou un caractère (ou saisissez le vôtre) et une couleur ; l'icône apparaît dans tous les modes d'affichage et sur les raccourcis.
9. **Sauvegarde** : Réglages > *Exporter…* écrit les connexions (et les empreintes d'hôtes connues, avec en option les clés privées, **en clair** dans le fichier) ; *Importer…* les ajoute sans toucher aux connexions déjà présentes. Une désinstallation efface les données de l'appli : exportez avant, importez après. Une mise à jour d'une installation TuxedoSSH existante (`adb install -r` ou *Run* d'Android Studio) ne perd rien. Pour récupérer vos connexions depuis l'application précédente, exportez-les là-bas puis importez le fichier ici. La sauvegarde automatique Android (compte Google) est aussi activée pour les connexions et réglages, **jamais pour les clés privées** ; après une restauration automatique, réimportez la clé dans chaque connexion concernée.
10. Réglages : **mode d'affichage des connexions** (Liste, Détails, Mosaïques, Grandes icônes, Petites icônes, à la manière de l'explorateur Windows), délai de bascule vers la vue Brut, retour automatique sur l'interface interprétée, taille de police. Le clavier virtuel ne recouvre plus les champs de saisie : les écrans remontent et défilent.
11. **Langue** : les Réglages proposent un sélecteur (Système / English / Français / Español / Deutsch / Italiano / Português / العربية / 中文), appliqué immédiatement et mémorisé. *Système* suit la langue de l'appareil, avec l'anglais en repli. Sur Android 13+, le réglage par application (Paramètres Android > Applications > TuxedoSSH > Langue) fonctionne aussi.

## Versions

TuxedoSSH suit le [versionnage sémantique 2.0.0](https://semver.org/lang/fr/) : l’API publique est le sous-ensemble pris en charge de **TuxedoUI protocol version 1** (`"spec": "tuxedo-ui/1"`, `"v": 1` ; voir [PROTOCOL.md](PROTOCOL.md) §8 pour les écarts actuels), les fonctions des bibliothèques serveur (`server/`) et le comportement documenté ci-dessus. Une évolution compatible du protocole (nouveau champ ou nouvel élément optionnel, ignoré par les anciennes applications) incrémente la version mineure ; une évolution qui casserait des scripts serveur existants incrémente la version majeure.

- **2.0.0** : passage à **TuxedoSSH**, nouvel identifiant `org.tuxssh` et icône `SmartTuxSSH` ; huit langues avec sélecteur intégré ; bascule Normal/Debug de la vue et retour de copie.
- **1.1.0** : le **serveur peut ordonner la sortie du client** (`{"v":1,"exit":"session"}` ferme la session, `"exit":"app"` ferme aussi l'application ; fonctions `sm_exit`, `exit_client`, `exitClient`) ; nouvelle icône de l'application (fond de l'icône adaptative `#FFCCFF`).
- **1.0.0** : première version stable, avec l'interface en **anglais, français et espagnol**. Elle réunit : connexion SSH par mot de passe ou clé (phrase secrète demandée seulement si la clé est chiffrée) ; onglets Interprété / Brut avec bascule automatique ; protocole de blocs JSON `ESC ] 7770` (éléments, formulaires, confirmations, **icônes PNG et SVG**) ; relance de la connexion en tirant vers le bas et bouton Reconnecter ; liste des connexions en cinq modes d'affichage, avec duplication, suppression confirmée, icône personnalisée et raccourci d'écran d'accueil ; sauvegarde et restauration des connexions ; exemples serveur en bash, Python et Node.js.
- **0.1.0 à 0.4.0** : versions de mise au point précédant la 1.0.0.

## Limites de cette version

- Pas de service d'arrière-plan : si Android suspend l'application longtemps, la session peut être coupée.
- La vue Brut n'est pas un émulateur complet : couleurs, `\r`, effacement de ligne, déplacements horizontaux fonctionnent ; les applications plein écran (vim, htop, nano) ne s'affichent pas correctement.
- Pas de redimensionnement du pseudo-terminal après la connexion (largeur réglable dans les réglages).
- Pas de transfert de ports, SFTP, ni agent SSH.

## Icône

`SmartTuxSSH.svg` (à la racine) est la source. Les icônes Android (adaptative pour Android 8+, classiques carrée et ronde pour Android 7) et `SmartTuxSSH.png` (512 px) en sont dérivées par `bash tools/make_icons.sh` (rsvg-convert et ImageMagick) ; elles sont déjà dans le projet, ce script ne sert que si vous modifiez le SVG. Le fond de l'icône adaptative est le rose clair `#FFCCFF` (`ic_launcher_background` dans `colors.xml`, à garder égal à `BG` dans le script).

`SmartTuxSSH.svg` est la variante TuxedoSSH de la mascotte fournie avec TuxedoUI protocol. Celui-ci est publié sous licence MIT et son logo (`SmartTux.png` et `SmartTux.svg`) est Copyright © Denis LALANNE ; voir la [note sur les ressources](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/assets/README.md) de référence.

## Langues

Les textes de l'application sont dans `app/src/main/res/values/strings.xml` (anglais, langue par défaut) et sept dossiers `values-*` : `fr`, `es`, `de`, `it`, `pt`, `ar` et `zh-rCN`. Le slogan est marqué `translatable="false"` et doit rester identique octet pour octet dans toutes les langues : `Give your SSH session a smart and fancy look !`. Pour ajouter une langue : copiez `values/strings.xml` dans `values-xx/`, traduisez, ajoutez `<locale android:name="xx" />` dans `res/xml/locales_config.xml`, ajoutez le code dans `org.tuxssh.i18n.AppLanguage`, puis lancez `python3 tools/check_i18n.py`. Les messages détaillés de l'analyseur JSON (« unexpected end »…) restent en anglais : ce sont des diagnostics pour l'auteur du script serveur. Les textes d'exemple des scripts `server/` et `server/README.md` sont en français ; la **spécification normative trilingue** (anglais, français, espagnol) est maintenue dans le [dépôt TuxedoUIProtocol](https://github.com/2nil-web/TuxedoUIProtocol), tandis que [PROTOCOL.md](PROTOCOL.md) et [PROTOCOL.fr.md](PROTOCOL.fr.md) sont ici des profils d’implémentation.

## Tests hors Android

Le cœur du protocole (`app/src/main/kotlin/org/tuxssh/core/`, sans dépendance Android) est testé en dehors d'Android :

- `tools/CoreSelfTest.kt` : analyse JSON, découpage du flux, terminal ANSI, éléments, collecte des valeurs saisies, titres, bloc trop gros, bascule des onglets, détection des clés chiffrées ;
- `tools/Conformance.kt` + `tools/scenarios/*.steps` : joue des scénarios de clics sur un script serveur **à travers le vrai cœur de l'application**, comme le ferait le téléphone, et vérifie ce qui s'affiche ;
- `tools/check_i18n.py` : vérifie que les huit fichiers de traduction ont les mêmes clés et les mêmes paramètres, que le slogan est identique partout, que chaque `R.string.xxx` du code existe, et qu'aucun texte n'est resté « en dur » dans l'interface ;
- `tools/check_imports.py` : repère les imports Compose manquants dans le code Android (que l'on ne peut pas compiler hors Android Studio) ;
- `tools/reflow_md.py` : supprime les retours à la ligne inutiles des fichiers Markdown ;
- `tools/coverage.py` : mesure, sur la sortie brute des trois `demo_complete`, que **chaque cas de ce profil d’implémentation** ([`PROTOCOL.md`](PROTOCOL.md) §7) est émis ;
- `tools/run_demos.sh` : lance les scénarios `demo_complete`, `monitor`, `send` et `salut` en bash, Python et Node.js, puis la mesure de couverture ;
- `tools/KeyCheck.kt` + `tools/gen_keys.py` : génère de vraies clés (OpenSSH, PEM, PKCS#8, avec et sans phrase secrète ; modules Python `cryptography` et `bcrypt`) et vérifie la détection du chiffrement ;
- `tools/Replay.kt`, `tools/E2E.kt` : outils plus simples (rejeu d'une sortie, test d'un clic).

```
bash tools/run_demos.sh        # avec kotlinc dans le PATH ; sinon voir l'en-tête du script
kotlinc app/src/main/kotlin/org/tuxssh/core/*.kt tools/CoreSelfTest.kt -d out && kotlin -cp out CoreSelfTestKt
```
Chaque outil a son propre `main` : compilez-les séparément, avec les sources du cœur. Ces tests ne couvrent pas l'interface Compose ni la couche SSH, qui ne se vérifient que sur un téléphone.
