#!/usr/bin/env python3
"""monitor.py : moniteur système en temps réel, en Python (Linux).
Illustre la boucle « événements + minuterie » : la carte se met à jour toute seule (même id = mise à jour sur
place, sans déplacer la vue) pendant que les boutons restent réactifs.

    python3 monitor.py [intervalle_secondes]        (2 par défaut)
"""
import os
import socket
import sys
import time

import tuxssh as sm

INTERVAL = float(sys.argv[1]) if len(sys.argv) > 1 else 2.0
paused = False
events = 0
_prev = None


def cpu_use():
    """Utilisation du CPU depuis le dernier appel (0..1), d'après /proc/stat."""
    global _prev
    with open("/proc/stat") as f:
        v = [int(x) for x in f.readline().split()[1:9]]
    idle, total = v[3] + v[4], sum(v)
    use = 0.0
    if _prev and total > _prev[1]:
        use = ((total - _prev[1]) - (idle - _prev[0])) / (total - _prev[1])
    _prev = (idle, total)
    return use


def meminfo():
    d = {}
    with open("/proc/meminfo") as f:
        for line in f:
            k, v = line.split(":")
            d[k] = int(v.split()[0])
    return (d["MemTotal"] - d["MemAvailable"]) / d["MemTotal"]


def draw():
    st = os.statvfs("/")
    disk = 1 - st.f_bavail / st.f_blocks
    cpu, mem = cpu_use(), meminfo()
    with open("/proc/loadavg") as f:
        load = " ".join(f.read().split()[:3])
    sm.screen("monitor", [
        sm.kv({"Noyau": os.uname().release, "Charge": load,
               "Mise à jour": time.strftime("%H:%M:%S") + (" (en pause)" if paused else "")}),
        sm.progress("CPU", value=round(cpu, 2), text="%d %%" % (cpu * 100)),
        sm.progress("Mémoire", value=round(mem, 2), text="%d %%" % (mem * 100)),
        sm.progress("Disque /", value=round(disk, 2), text="%d %%" % round(disk * 100)),
        sm.button("Rafraîchir", id="refresh"),
        sm.button("Reprendre" if paused else "Pause", id="toggle", style="secondary"),
        sm.button("Arrêter", id="stop", style="danger", confirm="Arrêter le moniteur ?"),
    ], title="Moniteur : " + socket.gethostname())


def note(message):
    """Ajoute une ligne au journal (carte « journal », mode append)."""
    global events
    events += 1
    line = sm.text("%s : %s" % (time.strftime("%H:%M:%S"), message), "code")
    if events == 1:
        sm.screen("journal", [line], title="Journal")
    else:
        sm.append("journal", [line])


def main():
    global paused
    with sm.NoEcho():
        if not sm.detect():
            print("L'application TuxedoSSH ne répond pas : ce moniteur a besoin de son onglet « Interprété ».", flush=True)
            return 1
        draw()
        while True:
            ev = sm.read_event(INTERVAL)
            if ev is None:
                if sm.eof():
                    return 0
                if not paused:       # délai écoulé : mise à jour automatique
                    draw()
                continue
            if ev.get("event") != "click":
                continue
            b = ev.get("button")
            if b == "refresh":
                draw()
                note("rafraîchi")
            elif b == "toggle":
                paused = not paused
                draw()
                note("pause" if paused else "reprise")
            elif b == "stop":
                sm.clear("monitor")
                sm.clear("journal")
                print("Moniteur arrêté.", flush=True)
                return 0


if __name__ == "__main__":
    sys.exit(main())
