#!/usr/bin/env python3
"""salut.py : un champ « Prénom » et deux boutons (Bonjour / Au revoir).
À lancer dans une session ouverte depuis l'application TuxedoSSH :  python3 salut.py
Arrêt : bouton Ctrl+C de l'application."""
import tuxssh as sm


def show(message=None, style="success"):
    widgets = [
        sm.input_("prenom", "Prénom", placeholder="Votre prénom"),
        sm.button("Bonjour", id="bonjour"),
        sm.button("Au revoir", id="aurevoir", style="secondary"),
    ]
    if message:
        widgets.append(sm.text(message, style))
    sm.screen("salut", widgets, title="Salutations")  # même id : la carte est mise à jour, la saisie est conservée


with sm.NoEcho():
    if not sm.detect():
        print("L'application TuxedoSSH ne répond pas : ce script nécessite son onglet « Interprété ».", flush=True)
        raise SystemExit(1)
    show()
    while True:
        ev = sm.read_event()
        if ev is None:
            break
        if ev.get("event") != "click":
            continue
        prenom = ev.get("values", {}).get("prenom", "").strip()
        if not prenom:
            show("Saisissez d'abord un prénom.", "warning")
        elif ev.get("button") == "bonjour":
            show("Bonjour %s !" % prenom)
        elif ev.get("button") == "aurevoir":
            show("Au revoir %s !" % prenom)
