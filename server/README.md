# Exemples serveur (bash, Python, Node.js)

Ces dossiers montrent comment **émettre des blocs** et **lire les clics** du moteur TuxedoSSH for Android. La spécification normative est [TuxedoUI protocol version 1](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/PROTOCOL.fr.md) (`"spec": "tuxedo-ui/1"` ; copie locale : `../00-TuxedoUIProtocol/PROTOCOL.fr.md`). Les exemples ci-dessous suivent le [profil d’implémentation](../PROTOCOL.fr.md) de ce dépôt, qui indique pour chaque point la section de la référence utilisée ([profil anglais](../PROTOCOL.md)). Chaque langage a la même organisation et les mêmes exemples ; un exemple JSON5 supplémentaire est propre à bash (voir plus bas) :

| Fichier | Rôle |
|---|---|
| `bash/tuxssh.sh`, `python/tuxssh.py`, `node/tuxssh.js` | Bibliothèque d'émission et de lecture (aucune dépendance ; testées avec bash 5, Python 3.13 et Node.js 22) |
| `*/salut.*` | Le plus petit dialogue : un champ « prénom » et deux boutons (Bonjour / Au revoir) |
| `*/monitor.*` | Un moniteur système (CPU, mémoire, disque) qui se met à jour, avec des boutons Actualiser / Pause / Arrêter |
| `*/demo_complete.*` | **Tous les cas du protocole**, répartis en pages : Éléments · Formulaire · Modes d'écran · Progression · Cas limites · Icônes · Boutons « send » |

Le dossier `icons/` contient de petites icônes d'exemple (`star.svg`, `bell.svg`, `check.png`) utilisées par la page « Icônes PNG / SVG » de `demo_complete`. Un bouton avec icône s'écrit par exemple `sm.button("Étoile", id="star", icon=sm.icon_file("icons/star.svg"))` ; une chaîne `<svg …>` est aussi acceptée telle quelle (voir « Icônes » dans [`../PROTOCOL.md`](../PROTOCOL.md)).

`bash/json5.sh` est un exemple propre à bash : il montre des blocs JSON5 **écrits à la main** (commentaires, clés non citées, guillemets simples, nombres hexadécimaux, virgules finales, échappements `\xHH` / `\uXXXX`). Les fonctions `sm_*` produisent du JSON strict, format de base et défaut de la référence (§1.3) : pour du JSON5, écrivez le bloc vous-même et envoyez-le avec `sm_emit` (ou `sm_emit_st`). JSON5 doit être activé dans les réglages généraux de l'application ou pour la connexion en cours ; sans cela, ces blocs sont refusés et remplacés par une carte d'erreur. Les bibliothèques n'émettent pas `spec` ni `replyFormat` : les réponses restent en JSON strict, ce qui correspond au défaut défini en §§1.3 et 7 de la référence.

## Lancer un exemple

Copiez le dossier `server/` sur la machine, puis, dans une session ouverte depuis l'application :

```
bash bash/salut.sh            python3 python/salut.py            node node/salut.js
bash bash/json5.sh            # JSON5 : activer l'option dans l'application au préalable
bash bash/demo_complete.sh    python3 python/demo_complete.py    node node/demo_complete.js
```

Ou mettez la commande dans **« Commande à lancer »** de la connexion (par exemple `exec python3 ~/server/python/demo_complete.py`) : elle part toute seule à la connexion, et avec `exec` la session se ferme à la fin du script (l'application propose alors **Reconnecter**).

Si le moteur TuxedoUI n'est pas là (terminal ordinaire), les exemples le détectent avec `ping`/`hello` (référence §§7, 8) et affichent un message texte au lieu de blocs illisibles.

## Les trois bibliothèques

Les noms changent selon les usages de chaque langage ; le contenu envoyé est identique.

| Besoin | bash | Python | Node.js |
|---|---|---|---|
| Écran (carte) | `sm_screen ID TITRE élément…` (icône du titre : variable `SM_ICON`) | `sm.screen(id, [..], title=, mode=, reset=, icon=)` | `sm.screen(id, [..], {title, mode, reset, icon})` |
| Ajouter à la suite | `sm_append ID élément…` | `sm.append(id, [..])` | `sm.append(id, [..])` |
| Supprimer | `sm_clear ID` | `sm.clear(id)` | `sm.clear(id)` |
| Élément seul (sans `widgets`) | `sm_bare ÉLÉMENT` | `sm.bare(w)` | `sm.bare(w)` |
| Texte | `sm_text TEXTE [style]` | `sm.text(t, style)` | `sm.text(t, style)` |
| Séparateur | `sm_divider` | `sm.divider()` | `sm.divider()` |
| Tableau | `sm_table 'a\|b' 'x\|y'…` (`''` = sans en-tête) | `sm.table(cols, rows)` (`None` = sans en-tête) | `sm.table(cols, rows)` (`null` = sans en-tête) |
| Paires libellé/valeur | `sm_kv 'clé=valeur'…` | `sm.kv({..})` ou liste | `sm.kv({..})` ou tableau |
| Bouton (renvoie un `click`) | `sm_button LIBELLÉ ID [style] [confirm] [icône]` | `sm.button(label, id=, style=, confirm=, icon=)` | `sm.button(label, {id, style, confirm, icon})` |
| Bouton `send` (texte au shell) | `sm_send LIBELLÉ COMMANDE [style] [0\|1] [icône]` | `sm.button(label, send=, newline=, icon=)` | `sm.button(label, {send, newline, icon})` |
| Ordre de sortie (`session` ou `app`) | `sm_exit [session\|app]` | `sm.exit_client("session"\|"app")` | `sm.exitClient('session'\|'app')` |
| Icône PNG / SVG d'un fichier | `sm_icon_file FICHIER` | `sm.icon_file(chemin)` | `sm.iconFile(chemin)` |
| Champ de saisie | `sm_input ID LIBELLÉ [déf] [placeholder] [secret] [num]` | `sm.input_(id, label, default=, placeholder=, secret=, numeric=)` | `sm.input(id, label, {default, placeholder, secret, numeric})` |
| Liste de choix | `sm_select ID LIBELLÉ DÉFAUT opt…` (`texte` ou `libellé=valeur`) | `sm.select(id, options, label=, default=)` | `sm.select(id, options, {label, default})` |
| Case à cocher | `sm_checkbox ID LIBELLÉ [true\|false]` | `sm.checkbox(id, label, default=)` | `sm.checkbox(id, label, default)` |
| Progression | `sm_progress LIBELLÉ 0..1 [texte]`, `sm_progress_percent` | `sm.progress(label, value=, percent=, text=)` | `sm.progress(label, {value, percent, text})` |
| Détecter l'application | `sm_detect [s]` | `sm.detect(timeout)` | `await sm.detect(s)` |
| Lire un événement | `sm_read_event [s]` puis `sm_get event`, `sm_get button`, `sm_value champ` | `sm.read_event(timeout)` → dict | `await sm.readEvent(s)` → objet |
| Couper l'écho | `sm_echo_off` / `trap sm_echo_on EXIT` | `with sm.NoEcho():` | `const restore = sm.noEcho()` |
| Bloc brut (tests) | `sm_emit`, `sm_emit_st` | `sm.emit_raw(s)`, `sm.emit(obj, st=True)` | `sm.emitRaw(s)`, `sm.emit(obj, true)` |

Squelette minimal (Python) ; les deux autres langages s'écrivent de la même façon :

```python
import tuxssh as sm

with sm.NoEcho():                       # sinon les réponses JSON s'afficheraient dans l'onglet Brut
    if not sm.detect():
        print("TuxedoSSH absent : interface texte.")
    else:
        sm.screen("hello", [sm.input_("nom", "Nom"), sm.button("Dire bonjour", id="go")], title="Bonjour")
        while True:
            ev = sm.read_event()                 # None = fin de la session
            if ev is None:
                break
            if ev.get("event") == "click" and ev["button"] == "go":
                sm.screen("hello", [sm.text("Bonjour " + ev["values"]["nom"] + " !", "success"),
                                    sm.input_("nom", "Nom"), sm.button("Dire bonjour", id="go")])
```

## Particularités de la version bash

- Aucun outil externe (pas de `jq`) : les réponses sont lues par `sm_get` et `sm_value`, qui savent dé-échapper les guillemets, antislash, `\n` et `\uXXXX` du JSON.
- `sm_table` envoie toutes les cellules comme des chaînes ; pour des nombres ou `null`, écrivez le JSON à la main (voir `demo_complete.sh`) : l'application les affiche de la même façon.
- Tout caractère de contrôle (ESC, BEL…) est retiré des textes par `sm_esc` : il ne pourrait de toute façon pas figurer dans un bloc.

## Tester ces exemples

`tools/run_demos.sh` (à la racine du projet) joue, pour chaque langage, des scénarios de clics à travers le vrai cœur du moteur, puis `tools/coverage.py` vérifie que `demo_complete` émet chacun des cas du **profil d’implémentation** ([`../PROTOCOL.md`](../PROTOCOL.md) §7), c’est-à-dire le sous-ensemble de TuxedoUI protocol v1 réellement pris en charge. Pour ajouter un cas, ajoutez-le aux trois `demo_complete` et au scénario `tools/scenarios/demo_complete.steps`.
