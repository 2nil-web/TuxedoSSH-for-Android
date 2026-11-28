#!/usr/bin/env bash
# sshmask.sh : bibliothèque bash du protocole SshMask (voir PROTOCOL.md). Bash seul, sans jq.
# À inclure avec :  source ./sshmask.sh
#
# Un « élément » est une chaîne JSON produite par une fonction sm_* (ou écrite à la main : tout fragment JSON
# valide convient). sm_screen assemble des éléments en une carte et l'envoie à l'application.
#
# Limites de la version bash : les cellules de tableau sont du texte ; les caractères de contrôle autres que
# \n \r \t sont supprimés des textes (ils casseraient le JSON et l'encadrement du bloc).

SM_DELAY=${SM_DELAY:-0.3}      # pause (secondes) utilisée par les démos pour les animations

# ------------------------------------------------------------------ JSON

# Échappe une chaîne pour l'inclure entre guillemets dans du JSON.
sm_esc() {
    local s=$1
    s=${s//\\/\\\\}
    s=${s//\"/\\\"}
    s=${s//$'\n'/\\n}
    s=${s//$'\r'/\\r}
    s=${s//$'\t'/\\t}
    s=${s//[[:cntrl:]]/}       # ESC, BEL... : jamais dans un bloc
    printf '%s' "$s"
}

# Joint les arguments par des virgules.
sm_join() {
    local out="" a
    for a in "$@"; do out+="${out:+,}$a"; done
    printf '%s' "$out"
}

# Découpe "a|b|c" en tableau SM_PARTS (le séparateur est « | »).
_sm_split() {
    local s=$1'|'
    SM_PARTS=()
    while [[ $s == *'|'* ]]; do SM_PARTS+=("${s%%|*}"); s=${s#*|}; done
}

# ------------------------------------------------------------------ envoi de blocs

# Envoie un bloc (terminateur BEL). Argument : l'objet JSON complet.
sm_emit()    { printf '\033]7770;%s\007' "$1"; }
# Même chose avec le terminateur ST (ESC \) ; les deux sont équivalents pour l'application.
sm_emit_st() { printf '\033]7770;%s\033\\' "$1"; }

# ------------------------------------------------------------------ éléments

# sm_text TEXTE [style]   style : normal title subtitle muted error success warning code
sm_text()    { printf '{"type":"text","style":"%s","text":"%s"}' "${2:-normal}" "$(sm_esc "$1")"; }
sm_divider() { printf '{"type":"divider"}'; }

# sm_table "col1|col2" "a|b" "c|d" ...   (cellules séparées par « | »)
#   Premier argument vide ('') : tableau sans ligne d'en-tête (la clé « columns » est omise).
#   Les cellules partent toutes comme des chaînes ; pour des nombres ou null, écrivez le JSON à la main.
sm_table() {
    local cols=() rows=() c r head=""
    if [[ -n $1 ]]; then
        _sm_split "$1"; for c in "${SM_PARTS[@]}"; do cols+=("\"$(sm_esc "$c")\""); done
        head="\"columns\":[$(sm_join "${cols[@]}")],"
    fi
    shift
    for r in "$@"; do
        _sm_split "$r"
        local cells=()
        for c in "${SM_PARTS[@]}"; do cells+=("\"$(sm_esc "$c")\""); done
        rows+=("[$(sm_join "${cells[@]}")]")
    done
    printf '{"type":"table",%s"rows":[%s]}' "$head" "$(sm_join "${rows[@]}")"
}

# sm_kv "clé=valeur" ...    (forme « objet »)
sm_kv() {
    local items=() p
    for p in "$@"; do items+=("\"$(sm_esc "${p%%=*}")\":\"$(sm_esc "${p#*=}")\""); done
    printf '{"type":"kv","items":{%s}}' "$(sm_join "${items[@]}")"
}

# sm_icon_file FICHIER
#   Affiche l'icône d'un fichier .png ou .svg au format attendu par le champ « icon » (URI data: en base64), à
#   passer en dernier argument de sm_button / sm_send, ou dans SM_ICON pour sm_screen :
#       sm_button "Étoile" star secondary "" "$(sm_icon_file star.svg)"
#   Un SVG écrit dans une chaîne (« <svg ... > ») peut aussi être passé tel quel. Gardez les icônes petites (quelques
#   Ko) : elles voyagent dans le bloc JSON (1 Mo au plus pour tout le bloc, 200 000 caractères par icône).
sm_icon_file() {
    local mime
    case "${1,,}" in
        *.png) mime=image/png ;;
        *.svg) mime=image/svg+xml ;;
        *) echo "sm_icon_file : seuls .png et .svg sont pris en charge" >&2; return 1 ;;
    esac
    printf 'data:%s;base64,%s' "$mime" "$(base64 < "$1" | tr -d '\n\r')"
}

# sm_button LIBELLÉ ID [style] [confirm] [icône]
#   Renvoie un événement « click » à lire avec sm_read_event.
#   style : primary secondary outline danger.  confirm : « true » (message par défaut) ou un message.
#   icône : voir sm_icon_file (affichée avant le libellé et dans la confirmation).
sm_button() {
    local conf="" ico=""
    if [[ ${4:-} == true ]]; then conf=',"confirm":true'
    elif [[ -n ${4:-} ]]; then conf=",\"confirm\":\"$(sm_esc "$4")\""; fi
    [[ -n ${5:-} ]] && ico=",\"icon\":\"$(sm_esc "$5")\""
    printf '{"type":"button","style":"%s","label":"%s","id":"%s"%s%s}' \
        "${3:-primary}" "$(sm_esc "$1")" "$(sm_esc "$2")" "$conf" "$ico"
}

# sm_send LIBELLÉ COMMANDE [style] [newline 1|0] [icône]
#   Le bouton envoie COMMANDE (+ Entrée) au shell, sans événement « click » : à utiliser quand le script a
#   rendu la main au shell. Tant que le script tourne, c'est lui qui reçoit ce texte sur son entrée.
sm_send() {
    local nl=true ico=""
    [[ ${4:-1} == 0 ]] && nl=false
    [[ -n ${5:-} ]] && ico=",\"icon\":\"$(sm_esc "$5")\""
    printf '{"type":"button","style":"%s","label":"%s","send":"%s","newline":%s%s}' \
        "${3:-primary}" "$(sm_esc "$1")" "$(sm_esc "$2")" "$nl" "$ico"
}

# sm_input ID LIBELLÉ [défaut] [placeholder] [secret 1|0] [numérique 1|0]
sm_input() {
    local sec=false num=false
    [[ ${5:-0} == 1 ]] && sec=true
    [[ ${6:-0} == 1 ]] && num=true
    printf '{"type":"input","id":"%s","label":"%s","default":"%s","placeholder":"%s","secret":%s,"numeric":%s}' \
        "$(sm_esc "$1")" "$(sm_esc "${2:-}")" "$(sm_esc "${3:-}")" "$(sm_esc "${4:-}")" "$sec" "$num"
}

# sm_select ID LIBELLÉ DÉFAUT option...   option : « texte » ou « libellé=valeur »
sm_select() {
    local id=$1 label=$2 def=$3 opts=() o
    shift 3
    for o in "$@"; do
        if [[ $o == *=* ]]; then
            opts+=("{\"label\":\"$(sm_esc "${o%%=*}")\",\"value\":\"$(sm_esc "${o#*=}")\"}")
        else
            opts+=("\"$(sm_esc "$o")\"")
        fi
    done
    printf '{"type":"select","id":"%s","label":"%s","default":"%s","options":[%s]}' \
        "$(sm_esc "$id")" "$(sm_esc "$label")" "$(sm_esc "$def")" "$(sm_join "${opts[@]}")"
}

# sm_checkbox ID LIBELLÉ [true|false]
sm_checkbox() {
    printf '{"type":"checkbox","id":"%s","label":"%s","default":%s}' \
        "$(sm_esc "$1")" "$(sm_esc "$2")" "$([[ ${3:-false} == true ]] && echo true || echo false)"
}

# sm_progress LIBELLÉ VALEUR(0..1, vide = indéterminé) [texte]
sm_progress() {
    local v=""
    [[ -n ${2:-} ]] && v=",\"value\":$2"
    printf '{"type":"progress","label":"%s","text":"%s"%s}' "$(sm_esc "$1")" "$(sm_esc "${3:-}")" "$v"
}

# sm_progress_percent LIBELLÉ POURCENT(0..100) [texte]
sm_progress_percent() {
    printf '{"type":"progress","label":"%s","text":"%s","percent":%s}' "$(sm_esc "$1")" "$(sm_esc "${3:-}")" "$2"
}

# ------------------------------------------------------------------ cartes (écrans)

# sm_screen ID TITRE élément...        remplace (ou crée) la carte ID.
#   Variables facultatives : SM_MODE=replace|append|clear   SM_RESET=1 (oublie les valeurs saisies)
#                            SM_ICON=icône affichée à gauche du titre (voir sm_icon_file)
sm_screen() {
    local id=$1 title=$2 ico=""
    shift 2
    [[ -n ${SM_ICON:-} ]] && ico=",\"icon\":\"$(sm_esc "$SM_ICON")\""
    sm_emit "{\"v\":1,\"id\":\"$(sm_esc "$id")\",\"title\":\"$(sm_esc "$title")\"$ico,\"mode\":\"${SM_MODE:-replace}\"${SM_RESET:+,\"reset\":true},\"widgets\":[$(sm_join "$@")]}"
}

# sm_append ID élément...              ajoute à la suite de la carte ID (le titre est conservé).
sm_append() {
    local id=$1
    shift
    sm_emit "{\"v\":1,\"id\":\"$(sm_esc "$id")\",\"mode\":\"append\",\"widgets\":[$(sm_join "$@")]}"
}

# sm_clear ID                          supprime la carte ID (et oublie ses valeurs saisies).
# sm_exit [session|app]
#   Ordonne à l'application de sortir : « session » (défaut : ferme la session et revient à la liste des connexions)
#   ou « app » (ferme aussi l'application). À émettre en dernier : le script peut ensuite se terminer.
sm_exit() {
    case "${1:-session}" in
        session|app) sm_emit "{\"v\":1,\"exit\":\"${1:-session}\"}" ;;
        *) echo "sm_exit : argument « session » ou « app »" >&2; return 1 ;;
    esac
}

sm_clear() { sm_emit "{\"v\":1,\"id\":\"$(sm_esc "$1")\",\"mode\":\"clear\"}"; }

# sm_bare ÉLÉMENT                      bloc réduit à un seul élément (sans « widgets »), carte « main ».
#   Réservé aux éléments sans « id » (text, divider, table, kv, progress) : le « id » d'un champ
#   serait pris pour celui de la carte.
sm_bare() { sm_emit "$1"; }

# ------------------------------------------------------------------ entrées

# Désactive l'écho pendant le dialogue (sinon les réponses JSON de l'application s'affichent dans l'onglet
# Brut). Rétablissez-le avec sm_echo_on, par exemple :  trap sm_echo_on EXIT
sm_echo_off() { SM_STTY=$(stty -g 2>/dev/null) && stty -echo 2>/dev/null; return 0; }
sm_echo_on()  { [[ -n ${SM_STTY:-} ]] && stty "$SM_STTY" 2>/dev/null; return 0; }

# sm_detect [délai_s]    0 si l'application répond à un ping dans le délai, 1 sinon.
sm_detect() {
    local t=${1:-2} line
    sm_emit '{"v":1,"ping":true}'
    while IFS= read -r -t "$t" line; do
        [[ $line == *'"event":"hello"'* ]] && return 0
    done
    return 1
}

# sm_read_event [délai_s]   lit la prochaine ligne JSON de l'application dans SM_LINE (les autres lignes,
#   tapées au clavier dans l'onglet Brut, sont ignorées). Code retour : 0 événement, 1 fin du flux, 2 délai écoulé.
sm_read_event() {
    local rc
    while true; do
        if [[ -n ${1:-} ]]; then IFS= read -r -t "$1" SM_LINE; rc=$?; else IFS= read -r SM_LINE; rc=$?; fi
        if ((rc > 128)); then return 2; fi
        if ((rc != 0)); then return 1; fi
        [[ $SM_LINE == '{'* ]] && return 0
    done
}

# Dé-échappe une chaîne JSON (résultat dans SM_RESULT).
_sm_unesc() {
    local s=$1 out="" c
    while [[ $s == *\\* ]]; do
        out+=${s%%\\*}
        s=${s#*\\}
        c=${s:0:1}
        s=${s:1}
        case $c in
            n) out+=$'\n' ;;
            t) out+=$'\t' ;;
            r) out+=$'\r' ;;
            b) out+=$'\b' ;;
            f) out+=$'\f' ;;
            u) out+=$(printf '%b' "\\u${s:0:4}"); s=${s:4} ;;
            *) out+=$c ;;        # \" \\ \/
        esac
    done
    SM_RESULT=$out$s
}

# _sm_find JSON CLÉ : cherche "CLÉ":valeur (chaîne ou littéral) ; résultat dans SM_RESULT ; 0 si trouvé.
_sm_find() {
    local json=$1 key=$2 re
    re='"'$key'":"(([^"\\]|\\.)*)"'
    if [[ $json =~ $re ]]; then _sm_unesc "${BASH_REMATCH[1]}"; return 0; fi
    re='"'$key'":(true|false|null|-?[0-9][0-9.eE+-]*)'
    if [[ $json =~ $re ]]; then SM_RESULT=${BASH_REMATCH[1]}; return 0; fi
    SM_RESULT=""
    return 1
}

# sm_get CLÉ      champ de premier niveau de SM_LINE : event, screen, button...  (affiche la valeur)
sm_get() { _sm_find "${SM_LINE%%\"values\":*}" "$1"; printf '%s' "$SM_RESULT"; }

# sm_value CLÉ    valeur d'un champ du formulaire (objet « values » de SM_LINE) ; true/false pour une case.
sm_value() {
    local vals=
    [[ $SM_LINE == *'"values":'* ]] && vals=${SM_LINE#*\"values\":}
    _sm_find "$vals" "$1"
    printf '%s' "$SM_RESULT"
}
