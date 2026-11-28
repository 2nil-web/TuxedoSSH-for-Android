#!/usr/bin/env bash
# Régénère toutes les icônes Android et SshMask.png à partir de SshMask.svg (à la racine du projet).
# Prérequis : rsvg-convert (librsvg) et ImageMagick (convert). Lancer depuis la racine :  bash tools/make_icons.sh
# Les fichiers produits sont déjà dans le projet : ce script ne sert que si vous modifiez le SVG.
set -euo pipefail
cd "$(dirname "$0")/.."
SVG=SshMask.svg
RES=app/src/main/res
BG='#FFCCFF'          # couleur de fond de l'icône adaptative (doit correspondre à ic_launcher_background dans colors.xml)
TMP=$(mktemp -d); trap 'rm -rf "$TMP"' EXIT

render() { rsvg-convert -w "$1" -h "$1" "$SVG" -o "$2"; }

# 1) Icône adaptative (Android 8+) : calque de premier plan 432x432 px (108 dp à xxxhdpi).
#    L'image est réduite à 58 dp au centre : la zone visible (masque rond, carré arrondi...) en rogne les bords.
mkdir -p "$RES/drawable-nodpi"
render 232 "$TMP/art232.png"
magick -size 432x432 xc:none "$TMP/art232.png" -gravity center -composite "$RES/drawable-nodpi/ic_launcher_foreground.png"

# 2) Icônes classiques (Android 7) : carrée = image entière ; ronde = disque de fond + image à 80 %.
declare -A SIZE=( [mdpi]=48 [hdpi]=72 [xhdpi]=96 [xxhdpi]=144 [xxxhdpi]=192 )
for d in "${!SIZE[@]}"; do
  s=${SIZE[$d]}; h=$((s / 2)); a=$((s * 80 / 100))
  mkdir -p "$RES/mipmap-$d"
  render "$s" "$RES/mipmap-$d/ic_launcher.png"
  render "$a" "$TMP/a$s.png"
  magick -size ${s}x${s} xc:none -fill "$BG" -draw "circle $h,$h $h,0" "$TMP/disc$s.png"
  magick "$TMP/disc$s.png" "$TMP/a$s.png" -gravity center -composite "$RES/mipmap-$d/ic_launcher_round.png"
done

# 3) Icône 512x512 pour la fiche d'une boutique d'applications / le README.
render 512 SshMask.png
echo "Icônes régénérées."
