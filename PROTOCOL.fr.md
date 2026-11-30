# Protocole TuxedoSSH (version 1)

TuxedoSSH est un client SSH qui affiche, en plus du terminal, des **interfaces décrites en JSON** par le serveur. Le serveur écrit des *blocs* dans la sortie normale de la session ; l'application les retire du flux, construit l'interface correspondante et renvoie les actions de l'utilisateur sous forme de lignes JSON.

Tout ce qui n'est pas un bloc reste du texte de terminal ordinaire (couleurs ANSI comprises) et s'affiche dans l'onglet **Brut**.

## 1. Encadrement d'un bloc

```
ESC ] 7770 ; <json> BEL            ESC = 0x1B, BEL = 0x07
ESC ] 7770 ; <json> ESC \          terminateur « ST » accepté aussi
```

- C'est une séquence OSC (Operating System Command) : un terminal ordinaire qui ne la connaît pas l'ignore, donc un script qui émet des blocs reste utilisable dans un terminal classique.
- `<json>` est **un objet JSON** (UTF-8). Il ne doit contenir **ni BEL ni ESC bruts** : en JSON valide ces caractères sont de toute façon écrits `\u0007` et `\u001b` (c'est ce que font `json.dumps` et `sm_esc`). Les retours à la ligne internes doivent être écrits `\n`.
- Le format **JSON5** est accepté uniquement si l'utilisateur l'a activé, soit dans les réglages généraux, soit pour la connexion en cours (`Enable JSON5` > `Use general setting`). Le défaut reste le **JSON strict**. JSON5 autorise les commentaires `//` et `/* */`, les virgules finales, les clés non citées, les guillemets simples, les nombres hexadécimaux / signés / `.5`, `Infinity` et `NaN`, ainsi que les échappements étendus. Les commentaires ne doivent jamais contenir de BEL ni d'ESC bruts : ces octets terminent le bloc avant l'analyse.
- Taille maximale d'un bloc : 1 Mo. Au-delà, il est ignoré et signalé dans l'onglet Brut.
- Le flux peut être coupé n'importe où entre deux lectures : l'application recolle les morceaux.
- Un bloc dont le JSON est invalide n'est pas perdu en silence : l'application affiche une carte « Bloc JSON invalide » (avec la cause et le début du texte fautif) et une ligne dans l'onglet Brut.

## 2. Contenu d'un bloc : l'écran

```json
{
  "v": 1,
  "id": "menu",
  "title": "Menu principal",
  "mode": "replace",
  "reset": false,
  "widgets": [ ... ]
}
```

| Champ     | Défaut      | Rôle |
|-----------|-------------|------|
| `v`       | 1           | Version du protocole (informatif). |
| `id`      | `"main"`    | Identifiant de l'écran. Un bloc avec un `id` déjà affiché **met à jour** cet écran. |
| `title`   | —           | Titre de la carte. **Omis : le titre actuel est conservé**, en `replace` comme en `append`. `null` : retire le titre. |
| `mode`    | `"replace"` | `replace` : remplace les éléments. `append` : ajoute à la suite. `clear` : supprime l'écran. |
| `icon`    | —           | Icône affichée à gauche du titre de la carte (section 3, « Icônes »). **Omis : l'icône actuelle est conservée.** `null` : la retire. |
| `reset`   | `false`     | `true` : oublie les valeurs déjà saisies dans les champs de cet écran. |
| `widgets` | —           | Liste d'éléments (section 3). |
| `ping`    | `false`     | `true` : l'application répond par `hello` (section 4). |
| `exit`    | —           | Ordre de sortie, voir ci-dessous : `"session"` (ou `true`) ferme la session et revient à la liste des connexions ; `"app"` ferme aussi l'application. Toute autre valeur est ignorée. |

Remarques :
- Les écrans s'affichent dans l'ordre de première apparition. Un **nouvel** écran fait défiler la vue jusqu'à lui ; la mise à jour d'un écran existant ne déplace pas la vue.
- Les valeurs saisies sont conservées entre deux mises à jour d'un même écran tant que l'`id` des champs ne change pas. Elles sont effacées par `mode: "clear"` ou `reset: true`.
- Un bloc sans `widgets` (par exemple `{"v":1,"ping":true}`) ne crée aucun écran.
- **Ordre de sortie** : `{"v":1,"exit":"session"}` demande à l'application de fermer la session en cours et de revenir à la liste des connexions (comme le bouton *Fermer*), sans confirmation ; `{"v":1,"exit":"app"}` ferme en plus l'application. Émettez-le en dernier, juste avant la fin du script : la fermeture est immédiate et les blocs qui le suivraient sont perdus. Il peut accompagner un écran dans le même bloc, mais celui-ci disparaît aussitôt avec la session. Si plusieurs ordres arrivent dans un même lot de données, `"app"` l'emporte. Un bloc JSON invalide ne produit jamais d'ordre de sortie. Cet ordre ne vient que d'un serveur auquel l'utilisateur s'est volontairement connecté (même confiance que pour le reste du protocole) ; il ne peut fermer que TuxedoSSH lui-même.
- Un bloc sans `widgets` est ignoré **même s'il porte un `title`** : pour changer ou retirer le titre sans toucher au contenu, envoyez `{"id":"x","title":null,"mode":"append","widgets":[]}`.
- Un bloc qui est lui-même un élément (porte un `type` mais pas de `widgets`) est accepté comme écran à un seul élément. Attention : le champ `id` de ce bloc est alors lu comme **l'identifiant de l'écran**. Un élément qui a lui-même un `id` (`button`, `input`, `select`, `checkbox`) ne peut donc pas être envoyé seul sans changer le nom de l'écran : placez-le dans `widgets`.
- Éléments inconnus : affichés en gris « (élément inconnu : …) », jamais d'erreur. Champs inconnus : ignorés. Une version future du protocole peut donc ajouter des éléments sans casser les anciennes applications.

## 3. Éléments

Chaque élément est un objet avec un champ `type`.

### `text`
```json
{"type":"text","text":"Bonjour","style":"normal"}
```
`style` : `normal`, `title`, `subtitle`, `muted`, `error`, `success`, `warning`, `code` (police à chasse fixe, fond grisé).

### `divider`
```json
{"type":"divider"}
```

### `table`
```json
{"type":"table","columns":["Disque","Taille"],"rows":[["sda","1T"],["sdb",500]]}
```
Les cellules sont converties en texte (`null` → vide). Défilement horizontal si le tableau est large.

### `kv` (paires libellé / valeur)
```json
{"type":"kv","items":{"Noyau":"6.18","Charge":"0.4"}}
{"type":"kv","items":[["Noyau","6.18"],{"k":"Charge","v":"0.4"}]}
```

### `button`
```json
{"type":"button","label":"Redémarrer","id":"reboot","style":"danger","confirm":"Vraiment ?"}
{"type":"button","label":"Disques","send":"lsblk","newline":true}
```
| Champ     | Défaut      | Rôle |
|-----------|-------------|------|
| `label`   | `id`        | Texte du bouton. |
| `id`      | `label`     | Identifiant renvoyé dans l'événement `click`. |
| `style`   | `primary`   | `primary`, `secondary`, `outline`, `danger`. |
| `send`    | —           | **Si présent**, le bouton envoie ce texte tel quel à la session (suivi d'un `\n` si `newline` ≠ `false`) : le shell l'exécute comme une commande tapée. Aucun événement `click` n'est émis. |
| `newline` | `true`      | Avec `send` : ajoute ou non l'Entrée finale. |
| `confirm` | —           | `true` ou un message : demande une confirmation avant l'action. Avec `true`, le message par défaut est fourni par l'application, dans la langue de l'utilisateur. |
| `icon`    | —           | Icône affichée avant le libellé, et dans la fenêtre de confirmation (voir « Icônes » ci-dessous). |

Les boutons consécutifs sont regroupés sur une même ligne (qui passe à la ligne suivante si nécessaire).

#### Icônes (PNG et SVG)

Le champ `icon` d'un `button` ou d'un écran est une chaîne, sous l'une de ces trois formes :

| Forme | Exemple |
|---|---|
| PNG en base64 | `data:image/png;base64,iVBORw0KGgo…` |
| SVG en base64 | `data:image/svg+xml;base64,PHN2ZyB4bWxucz0i…` |
| SVG brut | `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">…</svg>` |

Règles :
- L'image est affichée dans un carré (20 dp sur un bouton, 32 dp sur un titre de carte ou une fenêtre de confirmation), proportions conservées ; un SVG a besoin d'une `viewBox` ou de `width` / `height` pour être mis à l'échelle. Les couleurs sont celles de l'image (pas de teinte appliquée).
- Une icône est limitée à 200 000 caractères (base64 compris), et le bloc entier à 1 Mo : gardez les icônes petites, quelques Ko suffisent. Un PNG de plus de 4 millions de pixels est refusé.
- Une icône invalide (autre type d'image, base64 incorrect, trop grosse, image illisible) est **ignorée sans erreur** : le bouton ou la carte s'affiche normalement, sans icône.
- Les scripts SVG et les ressources externes ne sont pas exécutés ni chargés.
- Les bibliothèques serveur fournissent `sm_icon_file` / `sm.icon_file` / `sm.iconFile`, qui lisent un `.png` ou un `.svg` et produisent la chaîne attendue.

### `input` (champ de saisie)
```json
{"type":"input","id":"name","label":"Nom","default":"x","placeholder":"…","secret":false,"numeric":false}
```
`secret` masque la saisie ; `numeric` ouvre le clavier numérique. La valeur est envoyée avec les `click`.

### `select` (liste de choix)
```json
{"type":"select","id":"mode","label":"Mode","options":["a",{"label":"Complet","value":"full"}],"default":"a"}
```
Une option est une chaîne ou `{label, value}`. Sans `default`, la première option est choisie.

### `checkbox`
```json
{"type":"checkbox","id":"dry","label":"Simulation","default":true}
```

### `progress`
```json
{"type":"progress","label":"Copie","value":0.4,"text":"40 %"}
{"type":"progress","label":"Attente"}
```
`value` de 0 à 1 (ou `percent` de 0 à 100). Sans valeur : barre indéterminée. Pour animer, ré-émettez l'écran avec la nouvelle valeur.

## 4. Messages de l'application vers le serveur

Chaque message est **une ligne JSON strict terminée par `\n`**, écrite sur l'entrée standard de la session. Le serveur la lit comme n'importe quelle ligne tapée au clavier. Même quand JSON5 est activé pour les blocs reçus, l'application n'écrit jamais de JSON5.

### `hello` (réponse à `ping`)
```json
{"event":"hello","app":"TuxedoSSH","protocol":1}
```
Permet de savoir si l'application est présente : émettez `{"v":1,"ping":true}` puis attendez `hello` quelques secondes ; sans réponse, retombez sur une interface texte classique.

### `click` (bouton sans `send`)
```json
{"event":"click","screen":"form","button":"submit","values":{"name":"sauvegarde","mode":"fast","dry":true}}
```
`values` contient, pour l'écran du bouton, la valeur courante de chaque `input` (chaîne), `select` (la `value` de l'option, chaîne) et `checkbox` (booléen) ayant un `id`.

## 5. Bonnes pratiques côté serveur

1. **Désactivez l'écho** (`stty -echo`) pendant le dialogue, sinon les lignes JSON de l'application s'affichent aussi dans l'onglet Brut et dans l'historique du terminal. Rétablissez-le en sortant (`NoEcho` dans `tuxssh.py` s'en charge).
2. **Détectez l'application** avec `ping`/`hello` plutôt que de supposer sa présence.
3. **Ignorez les lignes qui ne sont pas du JSON** quand vous lisez l'entrée (l'utilisateur peut aussi taper dans l'onglet Brut).
4. **Une carte par sujet** : utilisez des `id` stables et mettez à jour la carte plutôt que d'en créer une nouvelle à chaque fois.
5. **Ne mettez pas de secret dans un bloc** : ils apparaissent dans l'onglet Brut.

## 6. Bascule automatique des onglets

- À la connexion, l'onglet **Interprété** est affiché.
- Si aucun bloc JSON valide n'arrive (et si l'utilisateur ne fait rien) pendant le délai réglé dans *Réglages → Délai sans JSON* (10 s par défaut, `0` = jamais), l'application passe sur l'onglet **Brut**.
- Dès qu'un bloc JSON valide arrive, elle revient sur l'onglet Interprété (désactivable dans les réglages).
- Un choix manuel d'onglet, une saisie ou un clic relancent le délai.

## 7. Exemples serveur

Le dossier [`server/`](server/) contient, en bash, Python et Node.js, une petite bibliothèque d'émission (`tuxssh.sh`, `tuxssh.py`, `tuxssh.js`) et les mêmes exemples dans chaque langage :

- `salut.*` : un champ « prénom » et deux boutons ;
- `monitor.*` : un moniteur système qui se met à jour ;
- `demo_complete.*` : **tous les cas de ce document** (chaque élément et chacun de ses champs, les trois modes d'écran, `reset`, `ping`/`hello`, les deux terminateurs, JSON invalide, bloc trop gros, texte brut en couleur…).

`tools/coverage.py` contrôle automatiquement, sur la sortie brute des trois `demo_complete`, que chacun des cas listés ici est bien émis (voir `tools/run_demos.sh`).
