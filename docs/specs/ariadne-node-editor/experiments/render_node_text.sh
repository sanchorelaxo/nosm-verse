#!/usr/bin/env bash
# Prototype v2: node narrative -> square pages with a page counter -> looping GIF.
# usage: render_v2.sh TEXTFILE OUTDIR [POINTSIZE] [CANVAS] [MARGIN] [SECONDS] [FONT] [TITLE]
set -euo pipefail

text=$1
out=$2
pt=${3:-40}
canvas=${4:-1024}
margin=${5:-64}
secs=${6:-6}
font=${7:-DejaVu-Sans-Bold}
title=${8:-}

mkdir -p "$out"
rm -f "$out"/page_*.png "$out"/pages.gif "$out"/block.png

body=$(awk 'BEGIN{RS="";ORS="\n"} {gsub(/\n/," "); gsub(/[ \t]+/," "); print}' "$text")
wrap=$(( canvas - 2*margin ))

lineh=$(magick -define pango:markup=false -background none -fill white -font "$font" -pointsize "$pt" \
        -size ${wrap}x pango:"Ag" -format "%h" info:)
lines=$(( (canvas - 2*margin) / lineh ))
pageh=$(( lines * lineh ))

magick -define pango:markup=false -background none -fill '#f2f5f7' -font "$font" -pointsize "$pt" \
       -size ${wrap}x pango:"$body" "$out/block.png"

total=$(magick identify -format "%h" "$out/block.png")

# Balance the pages: split the line count evenly instead of filling each page
# to the brim and leaving a nearly empty last one.
total_lines=$(( (total + lineh - 1) / lineh ))
pages_wanted=$(( (total_lines + lines - 1) / lines ))
if [ "$pages_wanted" -gt 1 ]; then
  per_page=$(( (total_lines + pages_wanted - 1) / pages_wanted ))
  pageh=$(( per_page * lineh ))
fi
i=0
y=0
while [ "$y" -lt "$total" ]; do
  h=$pageh
  if [ $(( y + h )) -gt "$total" ]; then h=$(( total - y )); fi
  magick -size ${canvas}x${canvas} xc:'#0f1419' \
         \( "$out/block.png" -crop ${wrap}x${h}+0+${y} +repage \) \
         -geometry +${margin}+${margin} -composite \
         "$(printf '%s/page_%02d.png' "$out" $((i+1)))"
  y=$(( y + pageh ))
  i=$(( i + 1 ))
done
rm -f "$out/block.png"

# Footer: page N of M, small and muted, plus optional node title on page 1.
small=$(( pt * 3 / 4 ))
for f in "$out"/page_*.png; do
  n=$(basename "$f" .png | sed 's/page_0*//')
  magick "$f" -font "$font" -pointsize $small -fill '#6d7f8f' \
         -gravity SouthEast -annotate +${margin}+$(( margin / 2 )) "${n}/${i}" "$f"
  if [ -n "$title" ] && [ "$n" = "1" ]; then
    magick "$f" -font "$font" -pointsize $small -fill '#6d7f8f' \
           -gravity NorthWest -annotate +${margin}+$(( margin / 2 )) "$title" "$f"
  fi
done

magick -delay $(( secs * 100 )) -loop 0 "$out"/page_*.png "$out/pages.gif"

echo "pt=$pt font=$font canvas=$canvas lines_per_page=$lines pages=$i gif_bytes=$(stat -c%s "$out/pages.gif")"
