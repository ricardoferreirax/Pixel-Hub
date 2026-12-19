#!/bin/bash

# stop script if cmd fails or an undefined variable is used
set -eu

BACKEND_DIR="/app"
BACKEND_JAR="$BACKEND_DIR/pixel-hub.jar"

echo "[BACKEND] >> Checking if executable JAR exists..."
if [ ! -f "$BACKEND_JAR" ]; then
    echo "[ERROR] >> Backend executable JAR not found."
    exit 1
fi

echo "[BACKEND] >> Checking Java runtime version..."
java --version

echo "[BACKEND] >> Starting Pixel Hub backend..."

# replace bash with JVM and run backend in foreground
exec java -jar "$BACKEND_JAR"
