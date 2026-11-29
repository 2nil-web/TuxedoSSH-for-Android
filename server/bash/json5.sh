#!/usr/bin/env bash
# json5.sh : exemples de blocs JSON5 pour TuxedoSSH.
# À lancer dans une session ouverte depuis l'application :  bash json5.sh
#
# JSON5 n'est accepté que si l'utilisateur l'a activé dans les réglages généraux ou pour la connexion
# (« Enable JSON5 »). Le défaut reste le JSON strict. Les fonctions sm_* de tuxssh.sh écrivent toujours
# du JSON strict ; pour envoyer du JSON5, on écrit le bloc à la main et on le passe à sm_emit.
# Aucun BEL ni ESC brut ne doit figurer dans un bloc : sm_emit ajoute l'encadrement.

cd "$(dirname "$0")" || exit 1
# shellcheck source=tuxssh.sh
source ./tuxssh.sh

trap sm_echo_on EXIT
sm_echo_off
if ! sm_detect 2; then
    echo "L'application TuxedoSSH ne répond pas : cette démo a besoin de son onglet « Interprété »."
    exit 1
fi

# Écran d'accueil : du JSON strict, donc lisible même si JSON5 est désactivé.
sm_screen json5 "Exemples JSON5" \
    "$(sm_text "Activez JSON5 dans les réglages généraux ou pour cette connexion avant de continuer." muted)" \
    "$(sm_text "Les blocs suivants sont écrits à la main : commentaires, clés non citées, guillemets simples, nombres hexadécimaux et virgules finales." muted)" \
    "$(sm_button "J'ai activé JSON5" start)"

# Bloc 1 : syntaxe. Les commentaires, les clés non citées et les virgules finales sont du JSON5 valide.
syntaxe=$(cat <<'JSON5'
{
  // Commentaire sur une ligne
  /* Commentaire
     sur plusieurs lignes */
  v: 1,
  id: 'json5',
  title: 'JSON5 : la syntaxe',
  mode: 'replace',
  widgets: [
    {
      type: 'text',
      style: 'muted',
      text: 'Clés non citées, guillemets simples, doubles "guillemets" et apostrophe \' : tout est valide.',
    },
    {
      type: 'kv',
      items: {
        hexadecimal: 0x1F600,
        signePlus: +1,
        pointDevant: .5,
        pointDerriere: 5.,
        expose: 1.2e+3,
        infini: Infinity,
        nan: NaN,
      },
    },
    {
      type: 'button',
      id: 'chaines',
      label: 'Chaînes et clés',
      style: 'secondary',
    },
  ],
}
JSON5
)

# Bloc 2 : chaînes et identifiants. '\xHH' et '\uXXXX' sont des échappements JSON5.
chaines=$(cat <<'JSON5'
{
  v: 1,
  id: 'json5',
  title: 'JSON5 : chaînes et clés',
  mode: 'replace',
  widgets: [
    {
      type: 'text',
      text: 'Échappements : \x41 donne A et \u00e9 donne é. Une clé peut aussi être échappée.',
    },
    {
      type: 'kv',
      items: {
        if: 'mot réservé accepté comme clé',
        é: 'lettre unicode non citée',
        '\u0061': 'clé échappée',
      },
    },
    {
      type: 'text',
      style: 'muted',
      text: 'Une continuation de ligne dans une chaîne : \
ne produit aucun caractère.',
    },
    {
      type: 'button',
      id: 'fin',
      label: 'Terminer',
      style: 'secondary',
    },
  ],
}
JSON5
)

# Dernier écran : du JSON strict à nouveau, pour montrer que les deux formats coexistent.
fin=$(cat <<'JSON5'
{
  "v": 1,
  "id": "json5",
  "title": "Terminé",
  "mode": "replace",
  "widgets": [
    { "type": "text", "style": "success", "text": "Vous avez affiché des blocs JSON5 valides." },
    { "type": "button", "id": "fermer", "label": "Fermer la carte", "style": "outline" },
  ],
}
JSON5
)

while sm_read_event; do
    [[ $(sm_get event) == click ]] || continue
    case $(sm_get button) in
        start)   sm_emit "$syntaxe" ;;
        chaines) sm_emit "$chaines" ;;
        fin)     sm_emit "$fin" ;;
        fermer)  sm_clear json5; break ;;
    esac
done
