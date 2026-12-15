#!/usr/bin/env bash
# Extract the vanilla 1.21.1 assets the viewer needs (block models, fence blockstates, plank/fence/hay/grass
# textures) from the local client jar into ./vanilla/. ./vanilla/ is gitignored: Mojang assets are never committed.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
jar="${MC_CLIENT_JAR:-$HOME/.gradle/caches/neoformruntime/artifacts/minecraft_1.21.1_client.jar}"
[ -f "$jar" ] || { echo "client jar not found: $jar (set MC_CLIENT_JAR, or run ./gradlew build once)" >&2; exit 1; }
rm -rf "$here/vanilla"
mkdir -p "$here/vanilla"
unzip -q -o "$jar" -d "$here/vanilla" \
  'assets/minecraft/models/block/*' \
  'assets/minecraft/blockstates/*_fence.json' \
  'assets/minecraft/textures/block/*_planks.png' \
  'assets/minecraft/textures/block/*fence*.png' \
  'assets/minecraft/textures/block/hay_block_*.png' \
  'assets/minecraft/textures/block/grass_block_top.png'
echo "extracted $(find "$here/vanilla" -type f | wc -l | tr -d ' ') files into $here/vanilla"
