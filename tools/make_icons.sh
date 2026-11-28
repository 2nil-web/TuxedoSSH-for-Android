#!/usr/bin/env bash
# Régénère toutes les icônes Android et SmartTuxSSH.png à partir de SmartTuxSSH.svg (à la racine du projet).
# Prérequis : rsvg-convert (librsvg) et ImageMagick (magick ou convert). Lancer depuis la racine :  bash tools/make_icons.sh
# Les fichiers produits sont déjà dans le projet : ce script ne sert que si vous modifiez le SVG.
set -euo pipefail
cd "$(dirname "$0")/.."
SVG=SmartTuxSSH.svg
RES=app/src/main/res
BG='#FFCCFF'          # couleur de fond de l'icône adaptative (doit correspondre à ic_launcher_background dans colors.xml)
TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT

IM=${IM:-magick}
if ! command -v "$IM" >/dev/null 2>&1; then
  if command -v convert >/dev/null 2>&1; then IM=convert
  else echo "ImageMagick introuvable (magick ou convert)." >&2; exit 1; fi
fi

render() { rsvg-convert -w "$1" -h "$1" "$SVG" -o "$2"; }

# 1) Icône adaptative (Android 8+) : calque de premier plan 432x432 px (108 dp à xxxhdpi).
#    Le logo occupe 290 px au centre : sa silhouette reste dans la zone de sécurité de 66 dp
#    tout en apparaissant nettement plus grande dans la pastille ronde que les 232 px précédents.
mkdir -p "$RES/drawable-nodpi"
render 290 "$TMP/art290.png"
"$IM" -size 432x432 xc:none "$TMP/art290.png" -gravity center -composite "$RES/drawable-nodpi/ic_launcher_foreground.png"

# 2) Icônes classiques (Android 7) : carrée = image entière ; ronde = disque de fond + image à 80 %.
declare -A SIZE=( [mdpi]=48 [hdpi]=72 [xhdpi]=96 [xxhdpi]=144 [xxxhdpi]=192 )
for d in "${!SIZE[@]}"; do
  s=${SIZE[$d]}; h=$((s / 2)); a=$((s * 80 / 100))
  mkdir -p "$RES/mipmap-$d"
  render "$s" "$RES/mipmap-$d/ic_launcher.png"
  render "$a" "$TMP/a$s.png"
  "$IM" -size ${s}x${s} xc:none -fill "$BG" -draw "circle $h,$h $h,0" "$TMP/disc$s.png"
  "$IM" "$TMP/disc$s.png" "$TMP/a$s.png" -gravity center -composite "$RES/mipmap-$d/ic_launcher_round.png"
done

# 3) Icône 680x680 (taille native du SVG) pour la fiche d'une boutique d'applications / le README.
render 680 SmartTuxSSH.png
echo "Icônes régénérées."
