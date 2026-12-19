#!/bin/bash

# stop script if cmd fails or an undefined variable is used
set -eu

BACKEND_DIR="/app"
BACKEND_JAR="$BACKEND_DIR/pixel-hub.jar"

# check if executable JAR exists
if [ ! -f "$BACKEND_JAR" ]; then
	echo "[ERROR] >> Backend executable JAR not found." >&2
	exit 1
fi

# replace bash with JVM and run backend in foreground
exec java -jar "$BACKEND_JAR"
