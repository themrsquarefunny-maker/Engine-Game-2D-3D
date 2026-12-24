#!/bin/sh
# Compila y ejecuta las pruebas de los módulos sin Android.
# En Android Studio / CI basta tener javac en el PATH. En este entorno se
# puede indicar otro compilador con JAVAC=... y JAVA=...
set -e
cd "$(dirname "$0")/.."

JAVAC=${JAVAC:-javac}
JAVA=${JAVA:-java}
OUT=build/tests

rm -rf "$OUT"
mkdir -p "$OUT"

$JAVAC -encoding UTF-8 -source 8 -target 8 -d "$OUT" \
  OfflineImport.java \
  Mat4.java \
  MiniJson.java \
  Mesh3D.java \
  ObjParser.java \
  GlbParser.java \
  Camera3D.java \
  Light3D.java \
  Rasterizer3D.java \
  RetroFx.java \
  RetroSettings.java \
  ChunkManager.java \
  ModelCache.java \
  tests/*.java

$JAVA -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$OUT" tests.AllTests
