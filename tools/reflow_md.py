#!/usr/bin/env python3
"""reflow_md.py : supprime les retours à la ligne inutiles des fichiers Markdown (un paragraphe = une seule ligne).
Laisse intacts : blocs de code, tableaux, titres, séparateurs, HTML. Les lignes de continuation d'un élément de liste
sont rattachées à cet élément. Idempotent. Usage : python3 tools/reflow_md.py fichier.md ..."""
import re, sys
LIST = re.compile(r"^\s*([-*+]|\d+[.)])\s+")
def special(l):
    s = l.lstrip()
    return (s.startswith(("#", "|", ">", "<", "```", "~~~")) or re.fullmatch(r"\s*([-*_])(\s*\1){2,}\s*", l) is not None)
def reflow(text):
    out, fence, prev_join = [], False, False
    for line in text.split("\n"):
        if line.lstrip().startswith(("```", "~~~")):
            fence = not fence; out.append(line); prev_join = False; continue
        if fence or not line.strip() or special(line) or LIST.match(line):
            out.append(line)
            prev_join = bool(line.strip()) and not fence and not special(line)   # paragraphe ou élément de liste ouvert
            continue
        if prev_join and out:
            if out[-1].endswith("  "):       # saut de ligne dur explicite : on le respecte
                out.append(line.strip()); continue
            out[-1] = out[-1].rstrip() + " " + line.strip()
        else:
            out.append(line); prev_join = True
    return "\n".join(out)
for f in sys.argv[1:]:
    s = open(f, encoding="utf-8", newline="").read()
    n = reflow(s)
    if n != s:
        open(f, "w", encoding="utf-8", newline="").write(n)
    print(f, "reflowed" if n != s else "unchanged")
