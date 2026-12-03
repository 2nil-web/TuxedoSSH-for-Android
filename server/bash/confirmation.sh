#!/usr/bin/env bash
# confirmation.sh : une question et deux boutons (Oui / Non), sans séparateur.
#
# À lancer dans une session ouverte depuis TuxedoSSH :
#     bash confirmation.sh
#
# La carte utilise un conteneur « column » : le texte vient d'abord, puis un
# conteneur « row » regroupe les deux boutons sur la ligne suivante. Ainsi les
# boutons restent TOUJOURS sous le texte, quelle que soit la largeur de la
# fenêtre :
#   - TuxedoSSH for Android aplatit les conteneurs et empile les éléments ;
#   - TuxedoSSH for PC (moteur à jour) respecte « column » et empile ses enfants.
# Aucun sm_divider n'est émis.

cd "$(dirname "$0")" || exit 1
# shellcheck source=tuxssh.sh
source ./tuxssh.sh

# Élément « column » : [message facultatif,] question, puis rangée de boutons.
#   confirm_card [MESSAGE] [STYLE_MESSAGE]
confirm_card() {
    local msg=${1:-} style=${2:-normal} elems=()
    [[ -n $msg ]] && elems+=("$(sm_text "$msg" "$style")")
    elems+=("$(sm_text 'Confirmez-vous cette action ?')")
    elems+=("{\"type\":\"row\",\"children\":[$(sm_join \
        "$(sm_button 'Oui' 'oui' primary)" \
        "$(sm_button 'Non' 'non' secondary)")]}")
    printf '{"type":"column","children":[%s]}' "$(sm_join "${elems[@]}")"
}

# Pas d'écho : sinon les réponses JSON s'affichent dans l'onglet Brut.
sm_echo_off
trap sm_echo_on EXIT

# Détecte le moteur (ping -> hello, 2 s maximum).
if ! sm_detect 2; then
    echo "L'application TuxedoSSH ne répond pas : ce script nécessite son onglet « Interprété »."
    exit 1
fi

# Carte initiale : la question, puis les deux boutons en dessous.
sm_screen "confirmation" "Confirmation" "$(confirm_card)"

# Boucle : chaque clic met à jour la même carte avec le résultat, sans la faire
# disparaître. Arrêt : bouton Ctrl+C de l'application.
while sm_read_event; do
    [[ $(sm_get event) == click ]] || continue

    case $(sm_get button) in
        oui) msg='Action confirmée.'; style=success ;;
        non) msg='Action annulée.';   style=muted   ;;
        *)   continue ;;
    esac

    sm_screen "confirmation" "Confirmation" "$(confirm_card "$msg" "$style")"
done
