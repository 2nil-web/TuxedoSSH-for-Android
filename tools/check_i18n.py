#!/usr/bin/env python3
"""check_i18n.py : contrôle l'internationalisation de l'application Android (sans compiler).
1. values (en), values-fr et values-es ont exactement les mêmes clés ;
2. chaque texte garde les mêmes paramètres (%1$s, %2$d…) dans les trois langues ;
3. chaque R.string.xxx utilisé dans le code existe ; chaque clé est utilisée ;
4. aucun texte « en dur » ne reste dans Text("…") / label / title… de l'interface."""
import re, glob, sys
RES = "app/src/main/res"
def load(d):
    s = open(f"{RES}/{d}/strings.xml", encoding="utf-8").read()
    return {m.group(1): m.group(2) for m in re.finditer(r'<string name="([\w]+)"[^>]*>(.*?)</string>', s, re.S)}
L = {k: load(d) for k, d in (("en", "values"), ("fr", "values-fr"), ("es", "values-es"))}
bad = 0
def err(m):
    global bad; bad += 1; print("ERREUR :", m)
keys = set(L["en"])
for lang in ("fr", "es"):
    for k in keys - set(L[lang]): err(f"{lang}: clé manquante {k}")
    for k in set(L[lang]) - keys: err(f"{lang}: clé en trop {k}")
ph = lambda t: sorted(re.findall(r"%\d\$[sd]", t))
for k in keys:
    for lang in ("fr", "es"):
        if k in L[lang] and ph(L["en"][k]) != ph(L[lang][k]):
            err(f"paramètres différents pour {k} ({lang})")
for k, v in L["en"].items():
    for lang in ("fr", "es"):
        if v == L[lang].get(k) and len(v) > 25: err(f"{k}: {lang} identique à l'anglais (non traduit ?)")
used = set()
for f in glob.glob("app/src/main/kotlin/**/*.kt", recursive=True):
    src = open(f, encoding="utf-8").read()
    used |= set(re.findall(r"R\.string\.(\w+)", src))
    if "/ui/" in f or f.endswith("MainActivity.kt"):
        body = re.sub(r"//.*", "", re.sub(r"/\*.*?\*/", "", src, flags=re.S))
        for m in re.finditer(r'(?:Text\(|label = \{ Text\(|title = \{ Text\()\s*"([^"$]*[A-Za-zÀ-ÿ]{3,}[^"]*)"', body):
            if m.group(1) not in ("Ctrl+C", "Ctrl+D", "Ctrl+L", "Tab"): err(f"{f}: texte en dur « {m.group(1)[:50]} »")
for k in used - keys - {"app_name"}: err(f"R.string.{k} utilisé mais absent")
for k in keys - used: print("note : clé inutilisée", k)
print("langues :", ", ".join(L), "|", len(keys), "textes | anomalies :", bad)
sys.exit(1 if bad else 0)
