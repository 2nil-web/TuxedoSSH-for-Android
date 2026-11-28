#!/usr/bin/env bash
# run_demos.sh : joue les scénarios de conformité sur les exemples bash, Python et Node.js, capture leur sortie
# brute et vérifie (coverage.py) qu'ils illustrent tous les cas du protocole.
#
# Prérequis : kotlinc ou, à défaut, le compilateur embarqué dans une distribution Gradle (variable KOTLIN_CP,
# voir ci-dessous), java, python3, node. Lancer depuis la racine du projet :  bash tools/run_demos.sh
#
#   KOTLIN_CP="chemin/kotlin-compiler-embeddable.jar:chemin/kotlin-stdlib.jar:..." bash tools/run_demos.sh
#   STDLIB=chemin/kotlin-stdlib.jar   (jar d'exécution, si kotlinc n'est pas dans le PATH)
set -uo pipefail
cd "$(dirname "$0")/.."
OUT=${OUT:-build-tests}
mkdir -p "$OUT/raw"

if command -v kotlinc >/dev/null 2>&1; then
  kotlinc -nowarn app/src/main/kotlin/org/sshmask/core/*.kt tools/Conformance.kt -d "$OUT/conf" 2>&1 | grep -v '^warning' || true
  RUN=(kotlin -cp "$OUT/conf" ConformanceKt)
else
  : "${KOTLIN_CP:?kotlinc introuvable : définissez KOTLIN_CP (voir en-tête du script)}"
  : "${STDLIB:?définissez STDLIB (chemin de kotlin-stdlib.jar)}"
  mkdir -p "$OUT/conf"
  java -cp "$KOTLIN_CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -cp "$STDLIB" \
       -d "$OUT/conf" app/src/main/kotlin/org/sshmask/core/*.kt tools/Conformance.kt 2>&1 | grep -v '^warning' || true
  RUN=(java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$OUT/conf:$STDLIB" ConformanceKt)
fi

fail=0
declare -A CMD=( [bash]="bash server/bash/%s.sh" [python]="python3 server/python/%s.py" [node]="node server/node/%s.js" )
for lang in bash python node; do
  for sc in demo_complete monitor send salut exit_session exit_app; do
    prog=$sc; case "$sc" in send|exit_*) prog=demo_complete ;; esac
    # « tee » capture la sortie brute du script, sans toucher à son entrée standard.
    # shellcheck disable=SC2059
    RAW="$OUT/raw/$lang-$sc.bin" "${RUN[@]}" "tools/scenarios/$sc.steps" \
        bash -c '"$@" | tee "$RAW"' _ $(printf "${CMD[$lang]}" "$prog") > "$OUT/raw/$lang-$sc.txt" 2>&1
    rc=$?
    printf '%-7s %-14s %s\n' "$lang" "$sc" "$(grep -E '^=== (OK|[0-9]+ ÉCHEC)' "$OUT/raw/$lang-$sc.txt" | tail -1)"
    [ $rc -eq 0 ] || fail=1
  done
  # la page « Boutons send » et les ordres de sortie sont joués par leurs propres scénarios : on additionne les sorties
  cat "$OUT/raw/$lang-demo_complete.bin" "$OUT/raw/$lang-send.bin" "$OUT/raw/$lang-exit_session.bin" "$OUT/raw/$lang-exit_app.bin" > "$OUT/raw/$lang.bin"
done

echo "--- couverture du protocole (demo_complete)"
python3 tools/coverage.py "$OUT/raw/bash.bin" "$OUT/raw/python.bin" "$OUT/raw/node.bin" || fail=1
exit $fail
