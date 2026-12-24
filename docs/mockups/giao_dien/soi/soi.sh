#!/usr/bin/env bash
# Draws every page, dialog and menu of the extension outside Burp (made-up data) and lists layout defects.
#   docs/mockups/giao_dien/soi/soi.sh <out dir>            all of it, split in parts that run at the same time (under a minute)
#   JOPT="-Dlaf=com.formdev.flatlaf.FlatDarkLaf" ...       dark theme
#   JOPT="-Dsun.java2d.uiScale=2" ...                      a screen that Windows shows at 200%
#   JOPT="-Dw=1100 -Dh=700" ...  JOPT="-Dempty=true" ...   small window / empty workspace
# Needs: ./gradlew testClasses run once, Xvfb. Writes only to <out dir> and a temporary folder.
# The pictures of D60 and D63 show the default server settings: never commit them.
set -u
cd "$(git rev-parse --show-toplevel)"; OUT=$(mkdir -p "$1" && cd "$1" && pwd); T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
jar() { find "${GRADLE_USER_HOME:-$HOME/.gradle}/caches" -name "$1" ! -name '*sources*' 2>/dev/null | sort | tail -1; }
CP=build/classes/java/main:build/resources/main:build/classes/java/test:$(jar 'flatlaf-[0-9]*.jar'):$(jar 'montoya-api-*.jar'):$(jar 'junit-jupiter-api-*.jar')
export LC_ALL=C.UTF-8
javac -encoding UTF-8 -nowarn -d "$T/c" -cp "$CP" docs/mockups/giao_dien/soi/*.java || exit 1
i=0
for g in 01,02,03 04,05,06 07,08,09,M D0,D1,D2 D3,D4 D5,D6,D7; do
  i=$((i + 1)); mkdir -p "$T/h$i"
  timeout 150 xvfb-run -a -s '-screen 0 3840x2400x24' java -Dfile.encoding=UTF-8 -Duser.home="$T/h$i" ${JOPT:-} \
    -cp "$T/c:$CP" themythofcrawl.ui.Audit "$OUT/$i" "$g" > "$OUT/$i.log" 2>&1 &
done
wait
cat "$OUT"/?/_issues.tsv | cut -f2 | sort | uniq -c
echo "$(ls "$OUT"/?/*.png | wc -l) pictures"
