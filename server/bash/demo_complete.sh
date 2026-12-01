#!/usr/bin/env bash
# demo_complete.sh : démonstration de TOUS les cas du protocole TuxedoSSH, en bash pur.
# À lancer dans une session ouverte depuis l'application TuxedoSSH :   bash demo_complete.sh
# (ou comme « Commande à lancer » de la connexion : bash ~/tuxssh/demo_complete.sh)
#
# Pages :  Éléments · Formulaire · Modes d'écran · Progression · Cas limites · Protocole v1 · Icônes · Boutons « send »
cd "$(dirname "$0")" || exit 1
# shellcheck source=tuxssh.sh
source ./tuxssh.sh

LANG_NAME=bash
LOG_COUNT=0
ICONS=../icons
# SVG écrit directement dans le script : une chaîne « <svg ... > » est acceptée telle quelle
SVG_RAW='<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><circle cx="12" cy="12" r="10" fill="#E53935"/><path d="M7 12h10" stroke="#fff" stroke-width="3" stroke-linecap="round"/></svg>'

trap sm_echo_on EXIT
sm_echo_off
if ! sm_detect 2; then
    echo "L'application TuxedoSSH ne répond pas : cette démo a besoin de son onglet « Interprété »."
    exit 1
fi

# ------------------------------------------------------------------ pages

menu() {
    sm_screen menu "TuxedoSSH : démonstration complète ($LANG_NAME)" \
        "$(sm_text 'Chaque bouton ouvre une carte qui illustre une partie du protocole.' muted)" \
        "$(sm_kv 'Protocole=1' "Langage=$LANG_NAME" 'Spécification=PROTOCOL.md')" \
        "$(sm_divider)" \
        "$(sm_button 'Éléments' widgets secondary)" \
        "$(sm_button 'Formulaire' form secondary)" \
        "$(sm_button "Modes d'écran" log secondary)" \
        "$(sm_button 'Progression' progress secondary)" \
        "$(sm_button 'Cas limites' limits secondary)" \
        "$(sm_button 'Icônes PNG / SVG' icons secondary)" \
        "$(sm_button 'Protocole v1 (layout, tuxjson)' v1 secondary)" \
        "$(sm_button 'Boutons send' send outline)" \
        "$(sm_button 'Quitter la session (exit)' exit_session outline 'Fermer la session depuis le serveur ?')" \
        "$(sm_button "Quitter l'application (exit app)" exit_app outline "Fermer toute l'application depuis le serveur ?")" \
        "$(sm_button 'Quitter' quit danger 'Quitter la démonstration ?')"
}

page_widgets() {
    sm_screen widgets "Tous les éléments" \
        "$(sm_text 'text : normal' normal)" \
        "$(sm_text 'text : title' title)" \
        "$(sm_text 'text : subtitle' subtitle)" \
        "$(sm_text 'text : muted' muted)" \
        "$(sm_text 'text : error' error)" \
        "$(sm_text 'text : success' success)" \
        "$(sm_text 'text : warning' warning)" \
        "$(sm_text 'text : code (ls -l /etc | head)' code)" \
        '{"type":"text","text":"text : champ inconnu ignoré","style":"muted","futur":true}' \
        "$(sm_divider)" \
        "$(sm_table 'Disque|Taille|Utilisé' 'sda|1T|40' 'sdb|500G|' 'sdc|2.5|7')" \
        "$(sm_table '' 'table sans colonnes|ok' 'autre ligne|ok')" \
        '{"type":"table","columns":["JSON écrit à la main","Valeur"],"rows":[["nombre",2.5],["null",null]]}' \
        "$(sm_kv 'Noyau=6.18' 'Charge=0.4')" \
        '{"type":"kv","items":[["Forme liste","paires [k,v]"],{"k":"Forme objet","v":"{k,v}"}]}' \
        "$(sm_progress 'progress : value 0..1' 0.4 '40 %')" \
        "$(sm_progress_percent 'progress : percent' 75 '75 %')" \
        "$(sm_progress 'progress : indéterminé' '')" \
        '{"type":"hologramme","note":"élément inconnu : affiché en gris, sans erreur"}' \
        "$(sm_button 'primary' b_primary primary)" \
        "$(sm_button 'secondary' b_secondary secondary)" \
        "$(sm_button 'outline' b_outline outline)" \
        "$(sm_button 'danger' b_danger danger)" \
        '{"type":"button","id":"b_nolabel"}' \
        "$(sm_button 'Fermer' close:widgets outline)"
}

page_form() {
    sm_screen form "Formulaire" \
        "$(sm_input name 'Nom de la tâche' sauvegarde 'ex. sauvegarde')" \
        "$(sm_input secret 'Mot de passe (secret)' '' '' 1 0)" \
        "$(sm_input port 'Port (clavier numérique)' 22 '' 0 1)" \
        "$(sm_select mode 'Mode (libellé=valeur)' fast 'Rapide=fast' 'Complet=full')" \
        "$(sm_select proto 'Protocole (options simples)' '' ssh sftp rsync)" \
        "$(sm_checkbox dry 'Simulation uniquement' true)" \
        "$(sm_checkbox verbose 'Verbeux' false)" \
        "$(sm_button 'Valider' submit)" \
        "$(sm_button 'Réinitialiser' reset_form secondary)" \
        "$(sm_button 'Supprimer (confirmation par défaut)' delete_default danger true)" \
        "$(sm_button 'Supprimer (message)' delete_msg danger 'Supprimer définitivement ?')" \
        "$(sm_button 'Fermer' close:form outline)"
}

page_log() {
    sm_screen log "Journal" \
        "$(sm_text "$1" muted)" \
        "$(sm_button 'Ajouter une ligne (append)' log_add)" \
        "$(sm_button 'Retirer le titre (title: null)' log_untitle secondary)" \
        "$(sm_button 'Tout remplacer (replace)' log_replace secondary)" \
        "$(sm_button 'Fermer (clear)' close:log outline)"
}

page_progress() {
    local i v
    for i in 0 1 2 3 4 5 6 7 8 9 10; do
        v=$(printf '%d.%d' $((i / 10)) $((i % 10)))
        sm_screen progress "Progression" "$(sm_progress 'Traitement' "$v" "$((i * 10)) %")"
        sleep "$SM_DELAY"
    done
    sm_screen progress "Progression" "$(sm_progress 'Finalisation' '' 'en cours...')"
    sleep "$SM_DELAY"
    sm_screen progress "Progression" \
        "$(sm_text 'Terminé' success)" \
        "$(sm_button 'Fermer' close:progress outline)"
}

page_limits() {
    sm_screen limits "Cas limites" \
        "$(sm_text "Chaque bouton illustre un cas particulier ; les résultats s'ajoutent sous les boutons." muted)" \
        "$(sm_button 'Texte brut coloré' raw_text secondary)" \
        "$(sm_button 'JSON invalide' bad_json secondary)" \
        "$(sm_button 'Terminateur ST' st_block secondary)" \
        "$(sm_button 'Bloc sans widgets[]' bare secondary)" \
        "$(sm_button 'Écran sans id' no_id secondary)" \
        "$(sm_button 'Bloc de 1,1 Mo' oversize secondary)" \
        "$(sm_button 'Caractères spéciaux' unicode secondary)" \
        "$(sm_button 'Ping' ping secondary)" \
        "$(sm_button 'Fermer' close:limits outline)"
}

page_icons() {
    SM_ICON=$(sm_icon_file "$ICONS/bell.svg") sm_screen icons "Icônes" \
        "$(sm_text 'Icônes PNG et SVG sur les boutons, dans la confirmation et sur le titre de la carte.' muted)" \
        "$(sm_button 'SVG (fichier)' b_icon_svg primary '' "$(sm_icon_file "$ICONS/star.svg")")" \
        "$(sm_button 'SVG brut' b_icon_raw secondary '' "$SVG_RAW")" \
        "$(sm_button 'PNG (fichier)' b_icon_png outline '' "$(sm_icon_file "$ICONS/check.png")")" \
        "$(sm_button 'Avec confirmation' b_icon_confirm danger "L'icône est aussi dans cette fenêtre." "$SVG_RAW")" \
        "$(sm_button 'Icône invalide (ignorée)' b_icon_bad secondary '' "ceci n'est pas une image")" \
        "$(sm_button "Retirer l'icône de la carte" icon_remove outline)" \
        "$(sm_button 'Fermer' close:icons outline)"
}

page_send() {
    sm_screen shell "Boutons « send »" \
        "$(sm_text "Ces boutons envoient du texte au shell, comme si vous le tapiez. Le script se termine donc ici : c'est le shell qui les reçoit." muted)" \
        "$(sm_send 'uptime' uptime secondary)" \
        "$(sm_send 'echo (sans Entrée)' 'echo bonjour' outline 0)" \
        "$(sm_send 'Relancer la démo' 'bash demo_complete.sh' primary)"
}

# Protocole v1 : les nouveautés (layout/theme/state/on/scripts, interpolation, tuxjson, mode update).
# Le SVG est encodé dans une URI data: image/svg+xml;base64 (couverture du widget image).
page_v1() {
    local img="data:image/svg+xml;base64,$(printf '%s' "$SVG_RAW" | base64 | tr -d '\n\r')"
    sm_emit "{\"v\":1,\"id\":\"v1\",\"title\":\"Protocole v1\",\"mode\":\"replace\",\"layout\":{\"type\":\"grid\",\"columns\":{\"xs\":1,\"md\":2}},\"theme\":{\"accent\":\"#E53935\"},\"state\":{\"n\":0},\"scripts\":{\"tuxjson\":{\"inc\":{\"state\":{\"n\":\"{{state.n + 1}}\"},\"setWidget\":{\"counter\":{\"text\":\"Compteur : {{state.n}}\"}}}}},\"on\":{\"click\":[{\"match\":\"#v1_inc\",\"lang\":\"tuxjson\",\"code\":{\"call\":\"inc\"}},{\"match\":\"#v1_patch\",\"lang\":\"tuxjson\",\"code\":{\"update\":{\"v1\":{\"mode\":\"update\",\"widgets\":[{\"id\":\"counter\",\"text\":\"Patch appliqué. Compteur : {{state.n}}\"}]}}}}]},\"widgets\":[\
{\"type\":\"text\",\"id\":\"counter\",\"text\":\"Compteur : {{state.n}}\",\"span\":2,\"order\":1},\
{\"type\":\"image\",\"src\":\"$(sm_esc "$img")\",\"width\":32,\"alt\":\"Pastèque\"},\
{\"type\":\"table\",\"columns\":[\"Table dense\"],\"rows\":[[\"oui\"]],\"dense\":true,\"class\":\"compact\"},\
{\"type\":\"input\",\"id\":\"who\",\"kind\":\"text\",\"label\":\"Nom\",\"default\":\"Tux\",\"show\":\"xs\"},\
{\"type\":\"row\",\"children\":[{\"type\":\"text\",\"text\":\"rangée\"}]},\
{\"type\":\"column\",\"children\":[{\"type\":\"text\",\"text\":\"colonne\"}]},\
{\"type\":\"grid\",\"columns\":2,\"children\":[{\"type\":\"text\",\"text\":\"case\"}]},\
{\"type\":\"tabs\",\"children\":[{\"type\":\"text\",\"text\":\"onglet\",\"label\":\"Un\"}]},\
$(sm_button 'Incrémenter (tuxjson)' v1_inc primary),\
$(sm_button 'Mettre à jour (tuxjson)' v1_patch secondary),\
$(sm_button 'Fermer' close:v1 outline)]}"
}

# ------------------------------------------------------------------ actions

show_result() { # titre, éléments...
    local t=$1
    shift
    sm_screen result "$t" "$@" "$(sm_button 'Fermer' close:result outline)"
}

on_submit() {
    local secret
    secret=$(sm_value secret)
    show_result "Valeurs reçues" \
        "$(sm_kv "name=$(sm_value name)" "secret=(${#secret} caractères)" "port=$(sm_value port)" \
                 "mode=$(sm_value mode)" "proto=$(sm_value proto)" "dry=$(sm_value dry)" "verbose=$(sm_value verbose)")"
}

on_limits() {
    local note
    case $1 in
        raw_text)
            printf '\033[1;32mTexte vert gras\033[0m, \033[31mrouge\033[0m, \033[38;5;208morange 256 couleurs\033[0m\n'
            note="Texte ANSI envoyé : voir l'onglet Brut." ;;
        bad_json)
            # Aucun bloc valide ne doit suivre : il effacerait aussitôt la carte d'erreur.
            sm_emit '{"v":1,"id":"x","widgets":['
            echo "JSON invalide envoyé : la carte d'erreur reste affichée jusqu'au prochain bloc valide."
            return ;;
        st_block)
            sm_emit_st '{"v":1,"id":"limits","mode":"append","widgets":[{"type":"text","style":"success","text":"Bloc terminé par ESC \\ (ST) reçu."}]}'
            return ;;
        bare)
            sm_bare "$(sm_text "Bloc sans « widgets » : l'élément est le bloc lui-même (carte « main »)." success)"
            note="Élément seul envoyé (carte « main »)." ;;
        no_id)
            # Un bloc sans « id » s'adresse à la carte « main ».
            sm_emit "{\"v\":1,\"title\":\"Écran sans id\",\"widgets\":[$(sm_text "Bloc avec widgets mais sans id : la carte s'appelle « main »."),$(sm_button 'Fermer' close:main outline)]}"
            note="Écran sans id envoyé (carte « main »)." ;;
        oversize)
            # Dépasse la limite de 1 Mo : ignoré par l'application. (Hors bloc : on écrit l'enveloppe à la main.)
            printf '\033]7770;'; head -c 1100000 /dev/zero | tr '\0' x; printf '\007'
            note="Bloc de 1,1 Mo envoyé : ignoré par l'application, signalé dans l'onglet Brut." ;;
        unicode)
            note='Accents é à ç, « guillemets », "droits", antislash \, japonais 日本語, émoji 😀'
            sm_screen unicode "Caractères spéciaux" \
                "$(sm_text $'Ligne 1\nLigne 2 : '"$note" normal)" \
                "$(sm_button 'Fermer' close:unicode outline)"
            note="Texte avec caractères spéciaux affiché dans la carte « unicode »." ;;
        ping)
            sm_emit '{"v":1,"ping":true}'
            if sm_read_event 2 && [[ $(sm_get event) == hello ]]; then
                note="hello reçu : $(sm_get app), protocole $(sm_get protocol)"
            else
                note="aucune réponse au ping"
            fi ;;
    esac
    sm_append limits "$(sm_text "$note" muted)"
}

# ------------------------------------------------------------------ boucle principale

menu
while sm_read_event; do
    [[ $(sm_get event) == click ]] || continue
    b=$(sm_get button)
    case $b in
        widgets)        page_widgets ;;
        form)           page_form ;;
        log)            LOG_COUNT=0; page_log "Journal vide." ;;
        progress)       page_progress ;;
        limits)         page_limits ;;
        v1)             page_v1 ;;
        v1_inc|v1_patch) # handlers tuxjson côté client : le serveur ne reçoit aucun click pour ces boutons
                        : ;;
        icons)          page_icons ;;
        icon_remove)    # « icon »:null retire l'icône de la carte ; comme pour title, le bloc doit comporter « widgets »
                        sm_emit "{\"v\":1,\"id\":\"icons\",\"icon\":null,\"mode\":\"append\",\"widgets\":[$(sm_text "Icône de la carte retirée (icon: null)." muted)]}" ;;
        b_icon*)        sm_append icons "$(sm_text "Clic reçu : $b" muted)" ;;
        send)           page_send; exit 0 ;;
        b_*)            sm_append widgets "$(sm_text "Clic reçu : $b" muted)" ;;
        submit)         on_submit ;;
        reset_form)     SM_RESET=1 page_form ;;
        delete_default) show_result "Suppression" "$(sm_text 'Suppression confirmée (confirmation par défaut).' warning)" ;;
        delete_msg)     show_result "Suppression" "$(sm_text 'Suppression confirmée (message personnalisé).' warning)" ;;
        log_add)        LOG_COUNT=$((LOG_COUNT + 1)); sm_append log "$(sm_text "Ligne $LOG_COUNT ajoutée" code)" ;;
        log_untitle)    # « title »: null retire le titre ; le bloc doit comporter « widgets » (ici : un message ajouté)
                        sm_emit '{"v":1,"id":"log","title":null,"mode":"append","widgets":[{"type":"text","style":"muted","text":"Titre retiré (title: null)."}]}' ;;
        log_replace)    LOG_COUNT=0; page_log "Contenu remplacé (le journal repart de zéro)." ;;
        raw_text|bad_json|st_block|bare|no_id|oversize|unicode|ping) on_limits "$b" ;;
        close:*)        sm_clear "${b#close:}" ;;
        exit_session)   sm_exit session; exit 0 ;;   # le serveur ordonne la sortie : retour à la liste des connexions
        exit_app)       sm_exit app; exit 0 ;;       # idem, et l'application se ferme
        quit)
            for id in menu widgets form result log progress limits v1 unicode icons main shell; do sm_clear "$id"; done
            echo "Au revoir."
            exit 0 ;;
    esac
done
