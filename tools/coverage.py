#!/usr/bin/env python3
"""
coverage.py : vérifie que les exemples serveur illustrent TOUS les cas du protocole TuxedoSSH.

Il lit la sortie brute d'une démo (capturée pendant un scénario de conformité), en extrait les blocs
ESC ] 7770 ; <json> BEL|ST, puis contrôle une liste de cas tirée de PROTOCOL.md. Code de sortie 1 si
un cas n'est illustré par aucun bloc.

    python3 tools/coverage.py sortie_brute.bin [autre.bin ...]

Capture de la sortie brute : voir tools/run_demos.sh.
"""
import json
import re
import sys

BLOCK = re.compile(rb"\x1b\]7770;(.*?)(\x07|\x1b\\)", re.S)
MAX_BLOCK = 1 << 20


def load(path):
    raw = open(path, "rb").read()
    blocks, invalid, st, bel, oversize = [], 0, 0, 0, 0
    for m in BLOCK.finditer(raw):
        body = m.group(1)
        if m.group(2) == b"\x07":
            bel += 1
        else:
            st += 1
        if len(body) > MAX_BLOCK:
            oversize += 1
            continue
        try:
            blocks.append(json.loads(body.decode("utf-8")))
        except ValueError:
            invalid += 1
    rest = BLOCK.sub(b"", raw)
    return {"blocks": blocks, "invalid": invalid, "st": st, "bel": bel, "oversize": oversize, "rest": rest}


def widgets(d):
    """Tous les éléments, y compris un bloc qui est lui-même un élément (type sans widgets)."""
    for b in d["blocks"]:
        if not isinstance(b, dict):
            continue
        if isinstance(b.get("widgets"), list):
            for w in b["widgets"]:
                if isinstance(w, dict):
                    yield w
        elif "type" in b:
            yield b


def of_type(d, t):
    return [w for w in widgets(d) if w.get("type") == t]


def checks(d):
    B = [b for b in d["blocks"] if isinstance(b, dict)]
    W = list(widgets(d))
    out = {}

    def add(name, cond):
        out[name] = bool(cond)

    # ---- blocs
    add("bloc : terminé par BEL", d["bel"] > 0)
    add("bloc : terminé par ESC \\ (ST)", d["st"] > 0)
    add("bloc : JSON invalide (carte d'erreur)", d["invalid"] > 0)
    add("bloc : trop volumineux (> 1 Mo, ignoré)", d["oversize"] > 0)
    add("écran : id absent (défaut « main »)", any("widgets" in b and "id" not in b for b in B))
    add("écran : title", any("title" in b for b in B))
    add("écran : title null (retire le titre)", any("title" in b and b["title"] is None for b in B))
    add("écran : mode replace (explicite ou par défaut)", any("widgets" in b and b.get("mode", "replace") == "replace" for b in B))
    add("écran : mode append", any(b.get("mode") == "append" for b in B))
    add("écran : mode clear", any(b.get("mode") == "clear" for b in B))
    add("écran : reset true", any(b.get("reset") is True for b in B))
    add("écran : bloc sans widgets (élément seul)", any("type" in b and "widgets" not in b for b in B))
    add("ping (réponse hello)", any(b.get("ping") is True for b in B))
    add("exit : \"session\" (retour à la liste des connexions)", any(b.get("exit") == "session" for b in B))
    add("exit : \"app\" (quitte l'application)", any(b.get("exit") == "app" for b in B))
    add("texte hors bloc (onglet Brut, couleurs ANSI)", b"\x1b[" in d["rest"])

    # ---- éléments
    for s in ("normal", "title", "subtitle", "muted", "error", "success", "warning", "code"):
        add(f"text : style {s}", any(w.get("type") == "text" and w.get("style", "normal") == s for w in W))
    add("divider", of_type(d, "divider"))
    t = of_type(d, "table")
    add("table : avec colonnes", any(w.get("columns") for w in t))
    add("table : cellule nombre", any(isinstance(c, (int, float)) and not isinstance(c, bool) for w in t for r in w.get("rows", []) for c in r))
    add("table : cellule null", any(c is None for w in t for r in w.get("rows", []) for c in r))
    add("table : sans colonnes", any(not w.get("columns") for w in t))
    k = of_type(d, "kv")
    add("kv : forme objet", any(isinstance(w.get("items"), dict) for w in k))
    add("kv : liste de paires [clé, valeur]", any(isinstance(w.get("items"), list) and any(isinstance(e, list) for e in w["items"]) for w in k))
    add("kv : liste d'objets {k, v}", any(isinstance(w.get("items"), list) and any(isinstance(e, dict) for e in w["items"]) for w in k))

    bt = of_type(d, "button")
    for s in ("primary", "secondary", "outline", "danger"):
        add(f"button : style {s}", any(w.get("style", "primary") == s for w in bt))
    add("button : id explicite", any("id" in w for w in bt))
    add("button : sans id (id = libellé)", any("id" not in w for w in bt))
    ic = [w.get("icon") for w in bt if isinstance(w.get("icon"), str)]
    add("button : icon PNG (data:image/png;base64)", any(i.startswith("data:image/png;base64,") for i in ic))
    add("button : icon SVG en base64 (data:image/svg+xml;base64)", any(i.startswith("data:image/svg+xml;base64,") for i in ic))
    add("button : icon SVG brut (<svg ...>)", any(i.lstrip().startswith("<svg") for i in ic))
    add("button : icon invalide (le bouton reste affiché)", any(not i.startswith(("data:image/png;base64,", "data:image/svg+xml;base64,", "<svg")) for i in ic))
    add("button : icon avec confirm", any(isinstance(w.get("icon"), str) and w.get("confirm") for w in bt))
    add("écran : icon", any(isinstance(b.get("icon"), str) for b in B))
    add("écran : icon null (retire l'icône)", any("icon" in b and b["icon"] is None for b in B))
    add("button : sans label (libellé = id)", any("label" not in w and "id" in w for w in bt))
    add("button : send (+ Entrée)", any("send" in w and w.get("newline", True) for w in bt))
    add("button : send sans Entrée (newline false)", any("send" in w and w.get("newline") is False for w in bt))
    add("button : confirm true (message par défaut)", any(w.get("confirm") is True for w in bt))
    add("button : confirm avec message", any(isinstance(w.get("confirm"), str) for w in bt))

    ip = of_type(d, "input")
    add("input : default", any(w.get("default") for w in ip))
    add("input : placeholder", any(w.get("placeholder") for w in ip))
    add("input : secret", any(w.get("secret") is True for w in ip))
    add("input : numeric", any(w.get("numeric") is True for w in ip))
    sl = of_type(d, "select")
    add("select : options en chaînes", any(any(isinstance(o, str) for o in w.get("options", [])) for w in sl))
    add("select : options {label, value}", any(any(isinstance(o, dict) for o in w.get("options", [])) for w in sl))
    add("select : default explicite", any(w.get("default") for w in sl))
    add("select : sans default (première option)", any(not w.get("default") for w in sl))
    cb = of_type(d, "checkbox")
    add("checkbox : default true", any(w.get("default") is True for w in cb))
    add("checkbox : default false ou absent", any(not w.get("default") for w in cb))
    pg = of_type(d, "progress")
    add("progress : value (0 à 1)", any("value" in w for w in pg))
    add("progress : percent (0 à 100)", any("percent" in w for w in pg))
    add("progress : indéterminée", any("value" not in w and "percent" not in w for w in pg))
    add("progress : texte", any(w.get("text") for w in pg))
    # ---- protocole v1 : identifiant de spec, réponses, layout, état, handlers, images, conteneurs
    add("hello : spec tuxedo-ui/1", any(b.get("spec") == "tuxedo-ui/1" for b in B))
    add("ping (hello complet)", any(b.get("ping") is True for b in B))
    add("écran : layout", any(isinstance(b.get("layout"), dict) for b in B))
    add("écran : layout.columns par breakpoint", any(isinstance((b.get("layout") or {}).get("columns"), dict) for b in B))
    add("écran : theme", any(isinstance(b.get("theme"), dict) for b in B))
    add("écran : state", any(isinstance(b.get("state"), dict) for b in B))
    add("écran : on (handlers)", any(isinstance(b.get("on"), dict) for b in B))
    add("écran : scripts", any(isinstance(b.get("scripts"), dict) for b in B))
    add("handler : langage tuxjson", any(
        h.get("lang") == "tuxjson"
        for b in B for hs in (b.get("on") or {}).values() for h in (hs if isinstance(hs, list) else [hs])
        if isinstance(h, dict)
    ))
    add("mode update", any(b.get("mode") == "update" for b in B))
    add("widget : image", of_type(d, "image"))
    add("widget : image data URI", any(str(w.get("src", "")).startswith("data:image/") for w in of_type(d, "image")))
    for kind in ("row", "column", "grid", "tabs"):
        add(f"conteneur : {kind}", of_type(d, kind))
    add("input : kind explicite", any(w.get("kind") in {"text", "password", "number", "email", "search"} for w in ip))
    add("table : dense", any(w.get("dense") is True for w in t))
    add("champs communs : span/order/show/hide/grow/class", any(
        any(k in w for k in ("span", "order", "show", "hide", "grow", "class")) for w in W
    ))

    known = {"text", "divider", "table", "kv", "button", "input", "select", "checkbox", "progress", "image",
             "row", "column", "grid", "tabs"}
    add("élément inconnu (affiché en gris)", any(w.get("type") not in known for w in W))
    common = {"type", "id", "style", "span", "order", "show", "hide", "grow", "class", "on", "icon"}
    fields = {
        "text": {"text"}, "divider": set(), "table": {"columns", "rows", "dense"},
        "kv": {"items"},
        "button": {"label", "send", "newline", "confirm"},
        "input": {"label", "default", "placeholder", "secret", "numeric", "kind"},
        "select": {"label", "options", "default"},
        "checkbox": {"label", "default"},
        "progress": {"label", "value", "percent", "text"},
        "image": {"src", "width", "alt"},
        "row": {"children"}, "column": {"children"}, "grid": {"children", "columns"}, "tabs": {"children"},
    }
    fields = {k: v | common for k, v in fields.items()}
    add("champ inconnu ignoré (dans un élément connu)",
        any(w.get("type") in fields and set(w) - fields[w["type"]] for w in W))
    add("texte hors BMP (émoji) dans un bloc", any(ord(c) > 0xFFFF for b in B for c in json.dumps(b, ensure_ascii=False)))
    return out


def main(paths):
    code = 0
    names = None
    for p in paths:
        res = checks(load(p))
        names = names or list(res)
        missing = [n for n, ok in res.items() if not ok]
        print(f"{p} : {len(res) - len(missing)}/{len(res)} cas illustrés")
        for n in missing:
            print(f"   MANQUE : {n}")
        code |= bool(missing)
    sys.exit(code)


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main(sys.argv[1:])
