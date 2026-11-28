#!/usr/bin/env python3
"""
tuxssh.py : bibliothèque Python du protocole TuxedoSSH (voir PROTOCOL.md).
Python 3.6+, bibliothèque standard uniquement.

Un « élément » est un dict produit par text(), button()... (ou écrit à la main : tout dict JSON valide convient).
screen() assemble des éléments en une carte et l'envoie à l'application. Un bloc est un objet JSON encadré
par ESC ] 7770 ; <json> BEL ; tout ce qui est écrit hors blocs reste du texte de terminal (onglet « Brut »).
"""
import base64
import json
import os
import select as _select  # (le nom « select » est pris par l'élément de formulaire select())
import sys
import termios
import time

OSC = "\x1b]7770;"
BEL = "\x07"
ST = "\x1b\\"

DELAY = float(os.environ.get("SM_DELAY", "0.3"))  # pause (secondes) utilisée par les démos pour les animations


# ---------------------------------------------------------------- envoi de blocs

def emit(obj, st=False):
    """Envoie un bloc JSON (terminateur BEL, ou ST = ESC \\ avec st=True ; équivalents pour l'application).
    json.dumps échappe tous les caractères de contrôle : ni BEL ni ESC ne peuvent apparaître dans le bloc."""
    sys.stdout.write(OSC + json.dumps(obj, ensure_ascii=False, separators=(",", ":")) + (ST if st else BEL))
    sys.stdout.flush()


def emit_raw(payload):
    """Envoie une chaîne telle quelle comme contenu de bloc (pour tester un JSON invalide)."""
    sys.stdout.write(OSC + payload + BEL)
    sys.stdout.flush()


# ---------------------------------------------------------------- éléments

def text(t, style="normal"):
    """style : normal title subtitle muted error success warning code"""
    return {"type": "text", "text": t, "style": style}


def divider():
    return {"type": "divider"}


def table(columns, rows):
    """Les cellules peuvent être des chaînes, des nombres ou None (affiché vide).
    columns=None (ou liste vide) : tableau sans ligne d'en-tête (la clé « columns » est omise)."""
    t = {"type": "table"}
    if columns:
        t["columns"] = columns
    t["rows"] = rows
    return t


def kv(items):
    """items : dict {clé: valeur}, ou liste de [clé, valeur] / {"k":..., "v":...}."""
    return {"type": "kv", "items": items}


def icon_file(path):
    """Icône lue dans un fichier .png ou .svg, au format attendu par le champ « icon » (URI data: en base64).
    Un SVG écrit dans une chaîne (« <svg ...> ») peut aussi être passé tel quel à icon=. Gardez les icônes petites
    (quelques Ko) : elles voyagent dans le bloc JSON (1 Mo au plus pour tout le bloc, 200 000 caractères par icône)."""
    mime = {".png": "image/png", ".svg": "image/svg+xml"}.get(os.path.splitext(path)[1].lower())
    if mime is None:
        raise ValueError("icône : seuls .png et .svg sont pris en charge")
    with open(path, "rb") as f:
        return "data:%s;base64,%s" % (mime, base64.b64encode(f.read()).decode("ascii"))


def button(label, id=None, send=None, newline=True, style="primary", confirm=None, icon=None):
    """Bouton. style : primary secondary outline danger.
    - sans send : renvoie un événement « click » (à lire avec read_event) ;
    - avec send : envoie ce texte (+ Entrée si newline) au shell, sans événement. À utiliser quand le script a
      rendu la main au shell : tant qu'il tourne, c'est lui qui reçoit ce texte sur son entrée.
    confirm : True (message par défaut) ou un message, demandé avant l'action.
    icon : image affichée avant le libellé (et dans la confirmation) : icon_file("x.png"), icon_file("x.svg") ou du SVG brut."""
    b = {"type": "button", "label": label, "style": style}
    if id is not None:
        b["id"] = id
    if send is not None:
        b["send"] = send
        b["newline"] = newline
    if confirm:
        b["confirm"] = confirm
    if icon:
        b["icon"] = icon
    return b


def input_(id, label="", default="", placeholder="", secret=False, numeric=False):
    return {"type": "input", "id": id, "label": label, "default": default,
            "placeholder": placeholder, "secret": secret, "numeric": numeric}


def select(id, options, label="", default=""):
    """options : liste de chaînes ou de {"label":..., "value":...} (ou de couples (libellé, valeur))."""
    opts = [{"label": o[0], "value": o[1]} if isinstance(o, tuple) else o for o in options]
    return {"type": "select", "id": id, "label": label, "options": opts, "default": default}


def checkbox(id, label, default=False):
    return {"type": "checkbox", "id": id, "label": label, "default": default}


def progress(label="", value=None, text="", percent=None):
    """value de 0.0 à 1.0, ou percent de 0 à 100 ; sans l'un ni l'autre : barre indéterminée."""
    p = {"type": "progress", "label": label, "text": text}
    if value is not None:
        p["value"] = value
    if percent is not None:
        p["percent"] = percent
    return p


# ---------------------------------------------------------------- cartes (écrans)

def screen(id, widgets, title=None, mode="replace", reset=False, icon=None):
    """Affiche (ou remplace) la carte `id`. mode : replace | append | clear ; reset=True oublie les valeurs saisies.
    icon : image affichée à gauche du titre de la carte (voir icon_file). Pour la retirer plus tard :
    emit({"v": 1, "id": id, "icon": None, "mode": "append", "widgets": [...]})."""
    b = {"v": 1, "id": id, "mode": mode, "widgets": widgets}
    if title is not None:
        b["title"] = title
    if icon is not None:
        b["icon"] = icon
    if reset:
        b["reset"] = True
    emit(b)


def append(id, widgets):
    """Ajoute des éléments à la suite de la carte `id` (son titre est conservé)."""
    emit({"v": 1, "id": id, "mode": "append", "widgets": widgets})


def exit_client(target="session"):
    """Ordonne à l'application de sortir : "session" (ferme la session et revient à la liste des connexions) ou
    "app" (ferme aussi l'application). À émettre en dernier : le script peut ensuite se terminer."""
    if target not in ("session", "app"):
        raise ValueError('exit_client : target doit valoir "session" ou "app"')
    emit({"v": 1, "exit": target})


def clear(id):
    """Supprime la carte `id` (et oublie ses valeurs saisies)."""
    emit({"v": 1, "id": id, "mode": "clear"})


def bare(widget):
    """Bloc réduit à un seul élément (sans « widgets »), affiché dans la carte « main ».
    Réservé aux éléments sans « id » (text, divider, table, kv, progress)."""
    emit(widget)


# ---------------------------------------------------------------- entrées

def read_event(timeout=None):
    """Lit une ligne JSON envoyée par l'application. Renvoie un dict, ou None si le délai expire ou si le flux
    est fermé (distinguez-les avec eof()). Les lignes qui ne sont pas du JSON (tapées au clavier dans l'onglet
    Brut) sont ignorées."""
    global _eof
    while True:
        if timeout is not None:
            r, _, _ = _select.select([sys.stdin], [], [], timeout)
            if not r:
                return None
        line = sys.stdin.readline()
        if line == "":
            _eof = True
            return None
        line = line.strip()
        if not line.startswith("{"):
            continue
        try:
            return json.loads(line)
        except ValueError:
            continue


_eof = False


def eof():
    """Vrai si l'application a fermé la session (fin du flux d'entrée)."""
    return _eof


def detect(timeout=2.0):
    """Vrai si l'application TuxedoSSH répond à un « ping » (hello) dans le délai."""
    emit({"v": 1, "ping": True})
    while True:
        ev = read_event(timeout)
        if ev is None:
            return False
        if ev.get("event") == "hello":
            return True


def sleep(seconds=None):
    time.sleep(DELAY if seconds is None else seconds)


class NoEcho:
    """Désactive l'écho du terminal pendant le dialogue (sinon les réponses JSON de l'application s'affichent
    dans l'onglet Brut). À utiliser avec « with »."""

    def __enter__(self):
        self.fd = sys.stdin.fileno()
        try:
            self.old = termios.tcgetattr(self.fd)
            new = termios.tcgetattr(self.fd)
            new[3] &= ~termios.ECHO
            termios.tcsetattr(self.fd, termios.TCSADRAIN, new)
        except termios.error:
            self.old = None
        return self

    def __exit__(self, *a):
        if self.old is not None:
            termios.tcsetattr(self.fd, termios.TCSADRAIN, self.old)
