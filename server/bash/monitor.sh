#!/usr/bin/env bash
# monitor.sh : moniteur système en temps réel, en bash pur (Linux).
# Illustre la boucle « événements + minuterie » : la carte se met à jour toute seule (même id = mise à jour
# sur place, sans déplacer la vue) pendant que les boutons restent réactifs.
#
#   bash monitor.sh [intervalle_secondes]        (2 par défaut)
cd "$(dirname "$0")" || exit 1
# shellcheck source=tuxssh.sh
source ./tuxssh.sh

INTERVAL=${1:-2}
PAUSED=0
EVENTS=0

trap sm_echo_on EXIT
sm_echo_off
if ! sm_detect 2; then
    echo "L'application TuxedoSSH ne répond pas : ce moniteur a besoin de son onglet « Interprété »."
    exit 1
fi

read_cpu() { # utilisation CPU depuis le dernier appel (0..1) dans CPU_USE
    local _ user nice system idle iowait irq softirq steal total idle_all
    read -r _ user nice system idle iowait irq softirq steal _ < /proc/stat
    idle_all=$((idle + iowait))
    total=$((user + nice + system + idle + iowait + irq + softirq + steal))
    if [[ -n ${PREV_TOTAL:-} ]] && ((total > PREV_TOTAL)); then
        CPU_USE=$(awk -v t=$((total - PREV_TOTAL)) -v i=$((idle_all - PREV_IDLE)) 'BEGIN { printf "%.2f", (t - i) / t }')
    else
        CPU_USE=0
    fi
    PREV_TOTAL=$total
    PREV_IDLE=$idle_all
}

draw() {
    local mem_total mem_avail mem_use disk_use disk_line
    read_cpu
    mem_total=$(awk '/^MemTotal:/ {print $2}' /proc/meminfo)
    mem_avail=$(awk '/^MemAvailable:/ {print $2}' /proc/meminfo)
    mem_use=$(awk -v t="$mem_total" -v a="$mem_avail" 'BEGIN { printf "%.2f", (t - a) / t }')
    disk_line=$(df -P / | awk 'NR == 2 { print $5 }')           # ex. « 37% »
    disk_use=$(awk -v p="${disk_line%\%}" 'BEGIN { printf "%.2f", p / 100 }')
    sm_screen monitor "Moniteur : $(hostname)" \
        "$(sm_kv "Noyau=$(uname -r)" "Charge=$(cut -d' ' -f1-3 /proc/loadavg)" "Uptime=$(uptime -p 2>/dev/null)" \
                 "Mise à jour=$(date +%T)$([[ $PAUSED == 1 ]] && echo ' (en pause)')")" \
        "$(sm_progress 'CPU' "$CPU_USE" "$(awk -v v="$CPU_USE" 'BEGIN { printf "%d %%", v * 100 }')")" \
        "$(sm_progress 'Mémoire' "$mem_use" "$(awk -v v="$mem_use" 'BEGIN { printf "%d %%", v * 100 }')")" \
        "$(sm_progress 'Disque /' "$disk_use" "$disk_line")" \
        "$(sm_button 'Rafraîchir' refresh)" \
        "$(sm_button "$([[ $PAUSED == 1 ]] && echo Reprendre || echo Pause)" toggle secondary)" \
        "$(sm_button 'Arrêter' stop danger 'Arrêter le moniteur ?')"
}

note() { # ajoute une ligne au journal (carte « journal », mode append)
    EVENTS=$((EVENTS + 1))
    if ((EVENTS == 1)); then
        sm_screen journal "Journal" "$(sm_text "$(date +%T) : $1" code)"
    else
        sm_append journal "$(sm_text "$(date +%T) : $1" code)"
    fi
}

draw
while true; do
    sm_read_event "$INTERVAL"
    rc=$?
    if ((rc == 1)); then break; fi                       # fin de session
    if ((rc == 2)); then                                 # délai écoulé : mise à jour automatique
        ((PAUSED)) || draw
        continue
    fi
    [[ $(sm_get event) == click ]] || continue
    case $(sm_get button) in
        refresh) draw; note "rafraîchi" ;;
        toggle)  PAUSED=$((1 - PAUSED)); draw; note "$([[ $PAUSED == 1 ]] && echo 'pause' || echo 'reprise')" ;;
        stop)    sm_clear monitor; sm_clear journal; echo "Moniteur arrêté."; exit 0 ;;
    esac
done
