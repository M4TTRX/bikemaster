#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CACHE_DIR="${XDG_CACHE_HOME:-$HOME/.cache}/velo-tla"
TLA_JAR="${TLA2TOOLS:-$CACHE_DIR/tla2tools.jar}"
TLA_URL="https://github.com/tlaplus/tlaplus/releases/download/v1.8.0/tla2tools.jar"

if [[ ! -f "$TLA_JAR" ]]; then
  mkdir -p "$CACHE_DIR"
  echo "Downloading tla2tools.jar to $TLA_JAR..."
  curl -fsSL -o "$TLA_JAR" "$TLA_URL"
fi

META_DIR="$(mktemp -d)"
trap 'rm -rf "$META_DIR"' EXIT

java -XX:+UseParallelGC -cp "$TLA_JAR" tlc2.TLC \
  -workers 1 \
  -metadir "$META_DIR" \
  -config "$ROOT_DIR/docs/formal/RideLifecycle.cfg" \
  "$ROOT_DIR/docs/formal/RideLifecycle.tla"
