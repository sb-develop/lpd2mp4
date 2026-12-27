#!/bin/sh
# Compiles into build/lpd2mp4.jar. Needs a JDK 17 or newer.
set -e
cd "$(dirname "$0")"
rm -rf build && mkdir -p build/classes
find vendor -name '*.java' > build/vendor.txt
find src -name '*.java' > build/src.txt
javac --release 17 -nowarn -Xlint:none -encoding ISO-8859-1 -d build/classes @build/vendor.txt 2>&1 | grep -v '^Note:' || true
javac --release 17 -encoding UTF-8 -cp build/classes -d build/classes @build/src.txt
(cd vendor/openlecturnity && find . -name '*.properties') | while read -r f; do mkdir -p "build/classes/$(dirname "$f")"; cp "vendor/openlecturnity/$f" "build/classes/$f"; done
jar --create --file build/lpd2mp4.jar --main-class lpd2mp4.Main -C build/classes .
