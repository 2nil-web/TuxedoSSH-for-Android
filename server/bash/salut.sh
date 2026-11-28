#!/usr/bin/env bash
# salut.sh : un champ « Prénom » et deux boutons (Bonjour / Au revoir).
# À lancer dans une session ouverte depuis l'application TuxedoSSH :  bash salut.sh
# Arrêt : bouton Ctrl+C de l'application.

esc()  { local s=$1; s=${s//\\/\\\\}; s=${s//\"/\\\"}; s=${s//$'\n'/\\n}; s=${s//$'\r'/\\r}; s=${s//$'\t'/\\t}; printf '%s' "$s"; }
emit() { printf '\033]7770;%s\007' "$1"; }

# Affiche (ou met à jour) la carte. $1 = style du message (success|warning), $2 = message (facultatif).
# Même id d'écran => la carte est mise à jour et le prénom déjà saisi est conservé.
screen() {
    local msg=""
    [[ -n $2 ]] && msg=',{"type":"text","style":"'"$1"'","text":"'"$(esc "$2")"'"}'
    emit '{"v":1,"id":"salut","title":"Salutations","widgets":['\
'{"type":"input","id":"prenom","label":"Prénom","placeholder":"Votre prénom"},'\
'{"type":"button","id":"bonjour","label":"Bonjour"},'\
'{"type":"button","id":"aurevoir","label":"Au revoir","style":"secondary"}'"$msg"']}'
}

# Pas d'écho : sinon les réponses JSON de l'application s'afficheraient dans l'onglet Brut.
trap 'stty echo 2>/dev/null' EXIT
stty -echo 2>/dev/null

# L'application est-elle présente ? (ping -> hello, 2 s maximum)
emit '{"v":1,"ping":true}'
ok=0
while read -r -t 2 line; do
    [[ $line == *'"event":"hello"'* ]] && { ok=1; break; }
done
if ((!ok)); then
    echo "L'application TuxedoSSH ne répond pas : ce script nécessite son onglet « Interprété »."
    exit 1
fi

screen success ""

# Boucle : une ligne JSON « click » par appui sur un bouton.
while read -r line; do
    [[ $line == *'"event":"click"'* ]] || continue

    bouton=$(sed -n 's/.*"button":"\([^"]*\)".*/\1/p' <<<"$line")
    prenom=$(sed -n 's/.*"prenom":"\(\(\\.\|[^"\\]\)*\)".*/\1/p' <<<"$line")
    # dé-échappement JSON (\\ puis \")
    prenom=${prenom//\\\\/$'\001'}; prenom=${prenom//\\\"/\"}; prenom=${prenom//$'\001'/\\}

    if [[ -z $prenom ]]; then
        screen warning "Saisissez d'abord un prénom."
        continue
    fi
    case $bouton in
        bonjour)  screen success "Bonjour $prenom !" ;;
        aurevoir) screen success "Au revoir $prenom !" ;;
    esac
done
