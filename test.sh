#!/bin/sh
# Builds the program and runs the tests. Needs a JDK 17 or newer.
set -e
cd "$(dirname "$0")"
sh build.sh
mkdir -p build/test
javac --release 17 -encoding UTF-8 -cp build/classes -d build/test test/lpd2mp4/SelfTest.java
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) sep=";" ;; *) sep=":" ;; esac
java -cp "build/classes${sep}build/test" lpd2mp4.SelfTest
