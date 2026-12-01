# TuxedoSSH for Android — profil d’implémentation de TuxedoUI protocol v1

[English](PROTOCOL.md) · **Français**

> **Spécification normative :** [TuxedoUI protocol — version 1](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/PROTOCOL.fr.md) ([English](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/PROTOCOL.md) · [Español](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/PROTOCOL.es.md)). Copie locale : `../00-TuxedoUIProtocol/PROTOCOL.fr.md`.
>
> Ce document est **non normatif**. Il décrit le sous-ensemble implémenté par TuxedoSSH for Android et indique, pour chaque point, la ou les sections de la référence sur lesquelles il se base. En cas de divergence, la spécification de référence prévaut.

Dans les termes de la référence (§0), TuxedoSSH for Android est un **moteur Tuxedo** : il analyse, valide, met en page de façon minimale, affiche et distribue les événements. Le script serveur qui émet les documents est le **requêteur**. Le transport implémenté est la liaison optionnelle sur flux de terminal (§1.1) ; le JSON strict est le format de base et l’entrée JSON5 est activable (§1.3).

Le cœur correspond globalement au **niveau A (« Static »)** des [niveaux de conformité](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/README.md#conformance-levels) de la référence, avec les écarts listés en §8. Les niveaux B, C et D ne sont pas implémentés ni revendiqués.

---

## 1. Transport et encadrement (référence §§1, 1.1, 1.3)

Les transports et encadrements décrits par la référence sont indicatifs et non exhaustifs : un implémenteur PEUT en spécifier un autre, à condition d’en documenter le fonctionnement et de préserver les formats de document et de réponse qu’il déclare (§1). TuxedoSSH for Android implémente une liaison : les documents sont des blocs OSC dans le flux de sortie SSH ; les réponses sont écrites sur l’entrée standard, une ligne par message. La vue **Brut** est un détail d’interface, pas une règle du protocole.

```text
ESC ] 7770 ; <payload> BEL          ESC = 0x1B, BEL = 0x07
ESC ] 7770 ; <payload> ESC \        le terminateur « ST » est aussi accepté
```

- OSC (Operating System Command) est une séquence de contrôle de terminal générale ; `7770` est un identifiant propre à cette application pour cette liaison optionnelle, et non un format propre à un produit.
- `<payload>` DOIT être un objet UTF-8 : JSON strict par défaut, ou JSON5 lorsqu’il est explicitement activé. Il NE DOIT PAS contenir de `BEL` ni d’`ESC` bruts ; en JSON ils s’écrivent `\u0007` et `\u001b`, les retours à la ligne `\n` (§1.1).
- Taille maximale d’un bloc : **1 Mio** (actuellement comptée en caractères UTF-16 par cette implémentation). Au-delà, le bloc est ignoré et signalé comme diagnostic. Le flux peut être coupé n’importe où entre deux lectures : les morceaux sont recollés.
- Les données de document invalides ne sont jamais perdues en silence : le moteur affiche une carte de diagnostic avec la cause et le début du texte fautif (§1.1).
- **Le JSON strict est le format de données de base et le défaut, pour les documents comme pour les réponses** (§1.3). L’entrée JSON5 s’active dans les réglages généraux ou pour une connexion (`Use general setting` / `Enable JSON5` / `Strict JSON`). Elle accepte les commentaires, virgules finales, clés non citées, guillemets simples, nombres hexadécimaux / signés / commençant par un point, `Infinity`, `NaN` et les échappements étendus ; les échappements ES6 `\u{...}` sont refusés. Le HJSON n’est pas implémenté. Le dialecte activé est donc documenté explicitement, comme l’exige §1.3.
- Les réponses sont des objets JSON stricts, un par ligne. Le moteur n’annonce pas `replyFormat` ; d’après §1.3 et §7, le défaut JSON strict s’applique.

## 2. Document (référence §§2.1, 2.2, 2.3)

```json
{
  "v": 1,
  "spec": "tuxedo-ui/1",
  "id": "menu",
  "title": "Menu principal",
  "mode": "replace",
  "reset": false,
  "widgets": []
}
```

`v` est informatif (§2.1). `spec` est l’identifiant optionnel de spécification défini en §2.1 : il PEUT être présent et est sinon ignoré comme tout champ inconnu. Les bibliothèques serveur de [`server/`](server/README.md) ne l’émettent pas encore.

| Champ | État dans cette implémentation | Référence |
|---|---|---|
| `id` (défaut `"main"`) | Implémenté ; réutiliser un `id` met à jour l’écran | §2.1, §2.2 |
| `title`, `icon` | Implémentés : absent = conserve, `null` = retire | §2.1, §2.3 |
| `mode` | `replace`, `append`, `clear` implémentés (valeurs insensibles à la casse) ; `update` **non** implémenté | §2.1, §2.2 |
| `reset` | Implémenté : oublie les valeurs déjà saisies | §2.1 |
| `widgets` | Implémenté ; un élément utilisé comme racine du document est accepté comme écran à un seul élément | §2.2 |
| `ping`, `exit` | Implémentés (`exit` : `true`/`"session"`/`"app"` ; `"app"` l’emporte dans un lot) | §2.1, §7 |
| `layout`, `theme`, `state`, `on`, `scripts`, `meta` | Ignorés sans erreur, sans effet sur l’affichage | §2.1, §3, §5 |
| champs inconnus | Ignorés (compatibilité ascendante) | §2.2 |

Les écrans apparaissent dans l’ordre de première apparition ; un nouvel écran fait défiler la vue jusqu’à lui, une mise à jour non. Les valeurs saisies sont conservées tant que les `id` d’éléments ne changent pas, et effacées par `clear` ou `reset` (§2.2). Un bloc sans `widgets` ne crée aucun écran.

### Icônes (§2.3)

Le champ `icon` d’un écran ou d’un bouton accepte une URI de données PNG en base64, une URI de données SVG en base64 ou du SVG brut. L’image est affichée dans un carré (20 dp sur un bouton, 32 dp sur un titre ou une fenêtre de confirmation), en conservant les proportions ; un SVG a besoin d’un `viewBox` ou de `width`/`height`. Taille maximale : 200 000 caractères ; les PNG de plus de 4 millions de pixels sont refusés. Une icône illisible ne produit pas d’icône plutôt qu’une erreur ; les scripts SVG et les ressources externes ne sont pas chargés. Les bibliothèques serveur fournissent les fonctions `sm_icon_file` / `sm.icon_file` / `sm.iconFile`.

## 3. Éléments (référence §4)

Chaque élément est un objet avec un champ `type` ; les éléments inconnus sont affichés « (élément inconnu : …) » et ne provoquent jamais d’erreur (§2.2, §4). Types implémentés :

- `text` avec les styles `normal`, `title`, `subtitle`, `muted`, `error`, `success`, `warning`, `code` (§4) ;
- `divider`, `table` (défilement horizontal, cellules `null` → vide), `kv` (forme objet ou liste) (§4) ;
- `button` avec `label`, `id`, `style`, `send`, `newline`, `confirm`, `icon` (§4). Avec `send`, le texte est envoyé à la session et **aucun** `click` n’est émis ; les boutons consécutifs sont regroupés sur une ligne ;
- `input` (`secret` masque la saisie, `numeric` ouvre le clavier numérique), `select` (options chaîne ou `{label, value}`), `checkbox`, `progress` (`value` de 0 à 1 ou `percent` de 0 à 100, indéterminé sans valeur) (§4). `secret: true` et `numeric: true` sont les synonymes définis en §4 ; le champ `kind` n’est pas encore lu.

Non implémentés : l’élément `image`, `table.dense`, `input.kind`, l’interpolation `{{state.key}}` / `{{values.key}}` (§4), ainsi que les champs de mise en page communs `span`, `order`, `show`, `hide`, `grow`, `class` (§3.3). Les conteneurs `row`, `column`, `grid`, `tabs` (§3.4) ne sont pas pris en charge : leurs enfants ne sont pas affichés.

## 4. Messages vers le requêteur (référence §7)

Chaque réponse est un objet terminé par `\n` sur le canal de retour ; le JSON strict s’applique puisqu’aucun `replyFormat` n’est annoncé (§1.3, §7).

```json
{"event":"hello","app":"TuxedoSSH","protocol":1}
```

```json
{"event":"click","screen":"form","button":"submit","values":{"name":"backup","mode":"fast","dry":true}}
```

`hello` répond à `{"v":1,"ping":true}` et sert à détecter le moteur avant d’émettre des blocs (§7, §8). `click` porte la cible dans `button`, l’alias autorisé par §7 pour les événements `click`, et `values` contient la valeur courante de chaque `input`, `select` et `checkbox` ayant un `id` sur cet écran (§7). Aucun autre événement n’est émis pour l’instant : `change`, `custom`, `viewport` et `t` ne sont pas implémentés (§§5.1, 7). L’ordre `exit` est traité comme un champ de document (§2.1) et ferme la session ou l’application.

## 5. Bonnes pratiques côté requêteur (référence §8)

Les recommandations générales de §8 s’appliquent : détecter le moteur avec `ping`/`hello` plutôt que de supposer sa présence, utiliser des `id` stables et mettre à jour une carte par sujet, ne jamais mettre de secret dans un bloc et garder des icônes petites. Quand la liaison SSH de §1.1 est utilisée, deux points pratiques supplémentaires concernent le **script côté serveur** (pas le protocole) :

- désactiver l’écho du terminal pendant le dialogue évite que les lignes de réponse soient réaffichées dans le flux (`NoEcho` dans `tuxssh.py`, `sm_echo_off` dans `tuxssh.sh`) ;
- un requêteur qui lit ce flux PEUT ignorer les lignes qui ne sont pas du JSON, puisque l’utilisateur peut aussi taper dans le terminal.

## 6. Comportement propre au client (hors spécification de référence)

- La vue **Interprétée** s’affiche à la connexion. Si aucun document valide n’arrive pendant le délai réglé (*Réglages → Délai sans JSON*, 10 s par défaut, `0` = jamais), le client passe à la vue **Brut** ; un document valide le ramène en vue Interprétée (désactivable). Une saisie manuelle relance le délai. C’est un choix d’interface, pas une règle du protocole.
- Une session peut être relancée en tirant l’écran vers le bas ; une bannière propose **Reconnecter** à la fermeture de la session.

## 7. Exemples et harnais de conformité (référence §9)

Le dossier [`server/`](server/README.md) fournit des bibliothèques d’émission et de lecture en bash, Python et Node.js, avec les exemples `salut`, `monitor` et `demo_complete`, ainsi qu’un exemple JSON5 écrit à la main. Ces exemples illustrent **ce profil d’implémentation**, et non toutes les fonctionnalités de la spécification de référence ; ils sont fournis à titre indicatif.

La référence §9 exige un harnais de conformité pour chaque niveau revendiqué. Ce dépôt fournit `tools/CoreSelfTest.kt`, `tools/Conformance.kt` avec `tools/scenarios/*.steps` et `tools/coverage.py` : ils vérifient les cas de ce profil (transport, JSON/JSON5, éléments, valeurs, icônes, `exit`) sur le vrai cœur du moteur. Ils n’exercent **pas** les fonctionnalités TuxedoUI listées comme non implémentées en §8.

## 8. Écarts avec TuxedoUI protocol v1

| Fonctionnalité absente ou partielle | Section de référence | Conséquence |
|---|---|---|
| `spec` non émis ; `hello` sans `spec`, `engine`, `replyFormat`, `languages` ni `viewport` | §2.1, §5.4, §7 | Interopérabilité limitée ; `languages` est un MUST en §5.4 |
| `mode: "update"` retombe sur un remplacement complet | §2.2 | Un correctif peut silencieusement supprimer des éléments |
| `layout`, points de rupture, `span`, ordre, visibilité, conteneurs | §3 | Aucune mise en page responsive (niveau B) |
| `theme`, `state`, interpolation, `on`, `scripts`, API de contexte, hôtes de langages | §§2.1, 4, 5 | Aucun scripting (niveau C) |
| Mode fichier et `mount`/`unmount` | §1.2 | Non pris en charge (niveau D) |
| `image`, `input.kind`, `table.dense` | §4 | Affiché comme inconnu ou ignoré |
| `change` et autres événements | §5.1, §7 | Seul `click` est émis |

TuxedoUI protocol v1 est publié sous licence MIT ; son logo est Copyright © Denis LALANNE (voir le [`assets/README.md`](https://github.com/2nil-web/TuxedoUIProtocol/blob/master/assets/README.md) de référence). Ce document et les exemples qu’il décrit sont fournis sous la même licence.
