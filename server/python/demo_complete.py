#!/usr/bin/env python3
"""demo_complete.py : démonstration de TOUS les cas du protocole TuxedoSSH, en Python.
À lancer dans une session ouverte depuis l'application TuxedoSSH :   python3 demo_complete.py
(ou comme « Commande à lancer » de la connexion : python3 ~/tuxssh/demo_complete.py)

Pages :  Éléments · Formulaire · Modes d'écran · Progression · Cas limites · Protocole v1 · Icônes · Boutons « send »
"""
import os
import sys

import tuxssh as sm

LANG_NAME = "python"
log_count = 0
ICONS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "icons")
# SVG écrit directement dans le script : une chaîne « <svg ...> » est acceptée telle quelle
SVG_RAW = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><circle cx="12" cy="12" r="10" fill="#E53935"/><path d="M7 12h10" stroke="#fff" stroke-width="3" stroke-linecap="round"/></svg>'


# ---------------------------------------------------------------- pages

def menu():
    sm.screen("menu", [
        sm.text("Chaque bouton ouvre une carte qui illustre une partie du protocole.", "muted"),
        sm.kv({"Protocole": "1", "Langage": LANG_NAME, "Spécification": "PROTOCOL.md"}),
        sm.divider(),
        sm.button("Éléments", id="widgets", style="secondary"),
        sm.button("Formulaire", id="form", style="secondary"),
        sm.button("Modes d'écran", id="log", style="secondary"),
        sm.button("Progression", id="progress", style="secondary"),
        sm.button("Cas limites", id="limits", style="secondary"),
        sm.button("Protocole v1 (layout, tuxjson)", id="v1", style="secondary"),
        sm.button("Icônes PNG / SVG", id="icons", style="secondary"),
        sm.button("Boutons send", id="send", style="outline"),
        sm.button("Quitter la session (exit)", id="exit_session", style="outline", confirm="Fermer la session depuis le serveur ?"),
        sm.button("Quitter l'application (exit app)", id="exit_app", style="outline", confirm="Fermer toute l'application depuis le serveur ?"),
        sm.button("Quitter", id="quit", style="danger", confirm="Quitter la démonstration ?"),
    ], title="TuxedoSSH : démonstration complète (%s)" % LANG_NAME)


def page_widgets():
    sm.screen("widgets", [
        sm.text("text : normal", "normal"),
        sm.text("text : title", "title"),
        sm.text("text : subtitle", "subtitle"),
        sm.text("text : muted", "muted"),
        sm.text("text : error", "error"),
        sm.text("text : success", "success"),
        sm.text("text : warning", "warning"),
        sm.text("text : code (ls -l /etc | head)", "code"),
        {"type": "text", "text": "text : champ inconnu ignoré", "style": "muted", "futur": True},
        sm.divider(),
        sm.table(["Disque", "Taille", "Utilisé"], [["sda", "1T", 40], ["sdb", "500G", None], ["sdc", 2.5, 7]]),
        sm.table(None, [["table sans colonnes", "ok"], ["autre ligne", "ok"]]),
        sm.kv({"Noyau": "6.18", "Charge": 0.4}),
        sm.kv([["Forme liste", "paires [k,v]"], {"k": "Forme objet", "v": "{k,v}"}]),
        sm.progress("progress : value 0..1", value=0.4, text="40 %"),
        sm.progress("progress : percent", percent=75, text="75 %"),
        sm.progress("progress : indéterminé"),
        {"type": "hologramme", "note": "élément inconnu : affiché en gris, sans erreur"},
        sm.button("primary", id="b_primary", style="primary"),
        sm.button("secondary", id="b_secondary", style="secondary"),
        sm.button("outline", id="b_outline", style="outline"),
        sm.button("danger", id="b_danger", style="danger"),
        {"type": "button", "id": "b_nolabel"},  # sans label : le libellé est l'id
        sm.button("Fermer", id="close:widgets", style="outline"),
    ], title="Tous les éléments")


def page_form(reset=False):
    sm.screen("form", [
        sm.input_("name", "Nom de la tâche", default="sauvegarde", placeholder="ex. sauvegarde"),
        sm.input_("secret", "Mot de passe (secret)", secret=True),
        sm.input_("port", "Port (clavier numérique)", default="22", numeric=True),
        sm.select("mode", [("Rapide", "fast"), ("Complet", "full")], label="Mode (libellé=valeur)", default="fast"),
        sm.select("proto", ["ssh", "sftp", "rsync"], label="Protocole (options simples)"),
        sm.checkbox("dry", "Simulation uniquement", default=True),
        sm.checkbox("verbose", "Verbeux", default=False),
        sm.button("Valider", id="submit"),
        sm.button("Réinitialiser", id="reset_form", style="secondary"),
        sm.button("Supprimer (confirmation par défaut)", id="delete_default", style="danger", confirm=True),
        sm.button("Supprimer (message)", id="delete_msg", style="danger", confirm="Supprimer définitivement ?"),
        sm.button("Fermer", id="close:form", style="outline"),
    ], title="Formulaire", reset=reset)


def page_log(note):
    sm.screen("log", [
        sm.text(note, "muted"),
        sm.button("Ajouter une ligne (append)", id="log_add"),
        sm.button("Retirer le titre (title: null)", id="log_untitle", style="secondary"),
        sm.button("Tout remplacer (replace)", id="log_replace", style="secondary"),
        sm.button("Fermer (clear)", id="close:log", style="outline"),
    ], title="Journal")


def page_progress():
    for i in range(11):
        sm.screen("progress", [sm.progress("Traitement", value=i / 10, text="%d %%" % (i * 10))], title="Progression")
        sm.sleep()
    sm.screen("progress", [sm.progress("Finalisation", text="en cours...")], title="Progression")
    sm.sleep()
    sm.screen("progress", [
        sm.text("Terminé", "success"),
        sm.button("Fermer", id="close:progress", style="outline"),
    ], title="Progression")


def page_limits():
    sm.screen("limits", [
        sm.text("Chaque bouton illustre un cas particulier ; les résultats s'ajoutent sous les boutons.", "muted"),
        sm.button("Texte brut coloré", id="raw_text", style="secondary"),
        sm.button("JSON invalide", id="bad_json", style="secondary"),
        sm.button("Terminateur ST", id="st_block", style="secondary"),
        sm.button("Bloc sans widgets[]", id="bare", style="secondary"),
        sm.button("Écran sans id", id="no_id", style="secondary"),
        sm.button("Bloc de 1,1 Mo", id="oversize", style="secondary"),
        sm.button("Caractères spéciaux", id="unicode", style="secondary"),
        sm.button("Ping", id="ping", style="secondary"),
        sm.button("Fermer", id="close:limits", style="outline"),
    ], title="Cas limites")


def page_v1():
    """Protocole v1 : layout/theme/state/on/scripts, interpolation, tuxjson, mode update."""
    img = sm.icon_file(os.path.join(ICONS, "bell.svg"))
    sm.emit({
        "v": 1, "id": "v1", "title": "Protocole v1", "mode": "replace",
        "layout": {"type": "grid", "columns": {"xs": 1, "md": 2}}, "theme": {"accent": "#E53935"},
        "state": {"n": 0},
        "scripts": {"tuxjson": {"inc": {
            "state": {"n": "{{state.n + 1}}"},
            "setWidget": {"counter": {"text": "Compteur : {{state.n}}"}},
        }}},
        "on": {"click": [
            {"match": "#v1_inc", "lang": "tuxjson", "code": {"call": "inc"}},
            {"match": "#v1_patch", "lang": "tuxjson", "code": {"update": {
                "v1": {"mode": "update", "widgets": [
                    {"id": "counter", "text": "Patch appliqué. Compteur : {{state.n}}"},
                ]},
            }}},
        ]},
        "widgets": [
            {"type": "text", "id": "counter", "text": "Compteur : {{state.n}}", "span": 2, "order": 1},
            {"type": "image", "src": img, "width": 32, "alt": "Pastèque"},
            sm.table(["Table dense"], [["oui"]]) | {"dense": True, "class": "compact"},
            {"type": "input", "id": "who", "kind": "text", "label": "Nom", "default": "Tux", "show": "xs"},
            {"type": "row", "children": [sm.text("rangée")]},
            {"type": "column", "children": [sm.text("colonne")]},
            {"type": "grid", "columns": 2, "children": [sm.text("case")]},
            {"type": "tabs", "children": [{**sm.text("onglet"), "label": "Un"}]},
            sm.button("Incrémenter (tuxjson)", id="v1_inc"),
            sm.button("Mettre à jour (tuxjson)", id="v1_patch", style="secondary"),
            sm.button("Fermer", id="close:v1", style="outline"),
        ],
    })


def page_icons():
    sm.screen("icons", [
        sm.text("Icônes PNG et SVG sur les boutons, dans la confirmation et sur le titre de la carte.", "muted"),
        sm.button("SVG (fichier)", id="b_icon_svg", icon=sm.icon_file(os.path.join(ICONS, "star.svg"))),
        sm.button("SVG brut", id="b_icon_raw", style="secondary", icon=SVG_RAW),
        sm.button("PNG (fichier)", id="b_icon_png", style="outline", icon=sm.icon_file(os.path.join(ICONS, "check.png"))),
        sm.button("Avec confirmation", id="b_icon_confirm", style="danger", confirm="L'icône est aussi dans cette fenêtre.", icon=SVG_RAW),
        sm.button("Icône invalide (ignorée)", id="b_icon_bad", style="secondary", icon="ceci n'est pas une image"),
        sm.button("Retirer l'icône de la carte", id="icon_remove", style="outline"),
        sm.button("Fermer", id="close:icons", style="outline"),
    ], title="Icônes", icon=sm.icon_file(os.path.join(ICONS, "bell.svg")))


def page_send():
    sm.screen("shell", [
        sm.text("Ces boutons envoient du texte au shell, comme si vous le tapiez. "
                "Le script se termine donc ici : c'est le shell qui les reçoit.", "muted"),
        sm.button("uptime", send="uptime", style="secondary"),
        sm.button("echo (sans Entrée)", send="echo bonjour", newline=False, style="outline"),
        sm.button("Relancer la démo", send="python3 demo_complete.py", style="primary"),
    ], title="Boutons « send »")


# ---------------------------------------------------------------- actions

def show_result(title, *widgets):
    sm.screen("result", list(widgets) + [sm.button("Fermer", id="close:result", style="outline")], title=title)


def on_submit(values):
    show_result("Valeurs reçues", sm.kv({
        "name": values.get("name"),
        "secret": "(%d caractères)" % len(values.get("secret", "")),
        "port": values.get("port"),
        "mode": values.get("mode"),
        "proto": values.get("proto"),
        "dry": values.get("dry"),
        "verbose": values.get("verbose"),
    }))


def on_limits(button):
    if button == "raw_text":
        sys.stdout.write("\x1b[1;32mTexte vert gras\x1b[0m, \x1b[31mrouge\x1b[0m, \x1b[38;5;208morange 256 couleurs\x1b[0m\n")
        sys.stdout.flush()
        note = "Texte ANSI envoyé : voir l'onglet Brut."
    elif button == "bad_json":
        # Aucun bloc valide ne doit suivre : il effacerait aussitôt la carte d'erreur.
        sm.emit_raw('{"v":1,"id":"x","widgets":[')
        print("JSON invalide envoyé : la carte d'erreur reste affichée jusqu'au prochain bloc valide.", flush=True)
        return
    elif button == "st_block":
        sm.emit({"v": 1, "id": "limits", "mode": "append",
                 "widgets": [sm.text("Bloc terminé par ESC \\ (ST) reçu.", "success")]}, st=True)
        return
    elif button == "bare":
        sm.bare(sm.text("Bloc sans « widgets » : l'élément est le bloc lui-même (carte « main »).", "success"))
        note = "Élément seul envoyé (carte « main »)."
    elif button == "no_id":
        # Un bloc sans « id » s'adresse à la carte « main ».
        sm.emit({"v": 1, "title": "Écran sans id",
                 "widgets": [sm.text("Bloc avec widgets mais sans id : la carte s'appelle « main »."),
                             sm.button("Fermer", id="close:main", style="outline")]})
        note = "Écran sans id envoyé (carte « main »)."
    elif button == "oversize":
        sm.emit_raw("x" * 1_100_000)  # dépasse la limite de 1 Mo : ignoré par l'application
        note = "Bloc de 1,1 Mo envoyé : ignoré par l'application, signalé dans l'onglet Brut."
    elif button == "unicode":
        special = 'Accents é à ç, « guillemets », "droits", antislash \\, japonais 日本語, émoji 😀'
        sm.screen("unicode", [sm.text("Ligne 1\nLigne 2 : " + special),
                              sm.button("Fermer", id="close:unicode", style="outline")], title="Caractères spéciaux")
        note = "Texte avec caractères spéciaux affiché dans la carte « unicode »."
    else:  # ping
        sm.emit({"v": 1, "ping": True})
        ev = sm.read_event(2)
        if ev and ev.get("event") == "hello":
            note = "hello reçu : %s, protocole %s" % (ev.get("app"), ev.get("protocol"))
        else:
            note = "aucune réponse au ping"
    sm.append("limits", [sm.text(note, "muted")])


# ---------------------------------------------------------------- boucle principale

def main():
    global log_count
    with sm.NoEcho():
        if not sm.detect():
            print("L'application TuxedoSSH ne répond pas : cette démo a besoin de son onglet « Interprété ».", flush=True)
            return 1
        menu()
        while True:
            ev = sm.read_event()
            if ev is None:
                return 0
            if ev.get("event") != "click":
                continue
            b = ev.get("button", "")
            if b == "widgets":
                page_widgets()
            elif b == "form":
                page_form()
            elif b == "log":
                log_count = 0
                page_log("Journal vide.")
            elif b == "progress":
                page_progress()
            elif b == "limits":
                page_limits()
            elif b == "v1":
                page_v1()
            elif b in ("v1_inc", "v1_patch"):
                pass  # handlers tuxjson côté client : aucun click n'est envoyé au serveur
            elif b == "icons":
                page_icons()
            elif b == "icon_remove":
                # « icon »: null retire l'icône de la carte ; comme pour title, le bloc doit comporter « widgets »
                sm.emit({"v": 1, "id": "icons", "icon": None, "mode": "append",
                         "widgets": [sm.text("Icône de la carte retirée (icon: null).", "muted")]})
            elif b.startswith("b_icon"):
                sm.append("icons", [sm.text("Clic reçu : " + b, "muted")])
            elif b == "send":
                page_send()
                return 0
            elif b.startswith("b_"):
                sm.append("widgets", [sm.text("Clic reçu : " + b, "muted")])
            elif b == "submit":
                on_submit(ev.get("values", {}))
            elif b == "reset_form":
                page_form(reset=True)
            elif b == "delete_default":
                show_result("Suppression", sm.text("Suppression confirmée (confirmation par défaut).", "warning"))
            elif b == "delete_msg":
                show_result("Suppression", sm.text("Suppression confirmée (message personnalisé).", "warning"))
            elif b == "log_add":
                log_count += 1
                sm.append("log", [sm.text("Ligne %d ajoutée" % log_count, "code")])
            elif b == "log_untitle":
                # « title »: null retire le titre ; le bloc doit comporter « widgets » (ici : un message ajouté).
                sm.emit({"v": 1, "id": "log", "title": None, "mode": "append",
                         "widgets": [sm.text("Titre retiré (title: null).", "muted")]})
            elif b == "log_replace":
                log_count = 0
                page_log("Contenu remplacé (le journal repart de zéro).")
            elif b in ("raw_text", "bad_json", "st_block", "bare", "no_id", "oversize", "unicode", "ping"):
                on_limits(b)
            elif b.startswith("close:"):
                sm.clear(b.split(":", 1)[1])
            elif b in ("exit_session", "exit_app"):
                # le serveur ordonne la sortie : « session » revient à la liste des connexions, « app » quitte l'application
                sm.exit_client("app" if b == "exit_app" else "session")
                return 0
            elif b == "quit":
                for i in ("menu", "widgets", "form", "result", "log", "progress", "limits", "v1", "unicode", "icons", "main", "shell"):
                    sm.clear(i)
                print("Au revoir.", flush=True)
                return 0


if __name__ == "__main__":
    sys.exit(main())
