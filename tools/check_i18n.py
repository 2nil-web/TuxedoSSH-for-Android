#!/usr/bin/env python3
"""check_i18n.py : contrôle l'internationalisation de l'application Android (sans compiler).
1. Les huit langues (en, fr, es, de, it, pt, ar, zh-CN) ont exactement les mêmes clés ;
2. chaque texte garde les mêmes paramètres (%1$s, %2$d…) dans toutes les langues ;
3. le slogan reste IDENTIQUE dans toutes les langues (translatable="false") ;
4. chaque R.string.xxx utilisé dans le code existe ; chaque clé est utilisée ;
5. aucun texte « en dur » ne reste dans Text("…") / label / title… de l'interface ;
6. les apostrophes des ressources Android sont échappées (sinon aapt2 refuse la chaîne)."""
import glob
import html
import re
import sys

RES = "app/src/main/res"
LOCALES = {
    "en": "values",
    "fr": "values-fr",
    "es": "values-es",
    "de": "values-de",
    "it": "values-it",
    "pt": "values-pt",
    "ar": "values-ar",
    "zh": "values-zh-rCN",
}
SLOGAN = "Give your SSH session a smart and fancy look !"


def load(directory):
    text = open(f"{RES}/{directory}/strings.xml", encoding="utf-8").read()
    out = {}
    for m in re.finditer(r'<string name="([\w]+)"([^>]*)>(.*?)</string>', text, re.S):
        out[m.group(1)] = (m.group(2), html.unescape(m.group(3)))
    return out


L = {lang: load(folder) for lang, folder in LOCALES.items()}
bad = 0


def err(message):
    global bad
    bad += 1
    print("ERREUR :", message)


keys = set(L["en"])
for lang in ("fr", "es", "de", "it", "pt", "ar", "zh"):
    for k in keys - set(L[lang]):
        err(f"{lang}: clé manquante {k}")
    for k in set(L[lang]) - keys:
        err(f"{lang}: clé en trop {k}")

ph = lambda t: sorted(re.findall(r"%\d\$[sd]", t))
for k in keys:
    for lang in LOCALES:
        if k in L[lang] and ph(L["en"][k][1]) != ph(L[lang][k][1]):
            err(f"paramètres différents pour {k} ({lang})")

# Les textes marqués translatable="false" (app_name, slogan) sont volontairement identiques partout.
for k, (attrs, value) in L["en"].items():
    untranslatable = 'translatable="false"' in attrs
    for lang in LOCALES:
        if lang == "en" or k not in L[lang]:
            continue
        other_attrs, other = L[lang][k]
        if untranslatable != ('translatable="false"' in other_attrs):
            err(f"{k}: attribut translatable différent en {lang}")
        if not untranslatable and value == other and len(value) > 25:
            err(f"{k}: {lang} identique à l'anglais (non traduit ?)")

for lang in LOCALES:
    attrs, value = L[lang].get("slogan", ("", ""))
    if value != SLOGAN:
        err(f"slogan altéré en {lang} : {value!r}")

# Une apostrophe non échappée dans une ressource Android fait échouer aapt2/AGP ("Invalid unicode escape sequence").
for lang, folder in LOCALES.items():
    raw = open(f"{RES}/{folder}/strings.xml", encoding="utf-8").read()
    for m in re.finditer(r'<string name="([\w]+)"[^>]*>(.*?)</string>', raw, re.S):
        if re.search(r"(?<!\\)'", m.group(2)):
            err(f"{lang}: apostrophe non échappée dans {m.group(1)}")

used = set()
for f in glob.glob("app/src/main/kotlin/**/*.kt", recursive=True):
    src = open(f, encoding="utf-8").read()
    used |= set(re.findall(r"R\.string\.(\w+)", src))
    if "/ui/" in f or f.endswith("MainActivity.kt"):
        body = re.sub(r"//.*", "", re.sub(r"/\*.*?\*/", "", src, flags=re.S))
        for m in re.finditer(r'(?:Text\(|label = \{ Text\(|title = \{ Text\()\s*"([^"$]*[A-Za-zÀ-ÿ]{3,}[^"]*)"', body):
            if m.group(1) not in ("Ctrl+C", "Ctrl+D", "Ctrl+L", "Tab"):
                err(f"{f}: texte en dur « {m.group(1)[:50]} »")

for k in used - keys - {"app_name"}:
    err(f"R.string.{k} utilisé mais absent")
for k in keys - used:
    print("note : clé inutilisée", k)
print("langues :", ", ".join(L), "|", len(keys), "textes | anomalies :", bad)
sys.exit(1 if bad else 0)
