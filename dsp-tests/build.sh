#!/bin/sh
# Builds the C++ tests and a desktop copy of the library, which the Kotlin tests load.
set -e
cd "$(dirname "$0")/.."
SRC=app/src/main/cpp
JDK="${JAVA_HOME:-$HOME/Android/jdk-17}"
[ -x "$(command -v cygpath)" ] && JDK=$(cygpath -u "$JDK")
mkdir -p dsp-tests/build
g++ -std=c++17 -O2 -Wno-mismatched-new-delete -static -I$SRC/dsp dsp-tests/dsp_tests.cpp $SRC/dsp/*.cpp -o dsp-tests/build/dsp_tests.exe &
g++ -std=c++17 -O2 -shared -static "-I$JDK/include" "-I$JDK/include/win32" -I$SRC/dsp $SRC/jni/eq_jni.cpp $SRC/dsp/*.cpp -o dsp-tests/build/playereq.dll &
wait
