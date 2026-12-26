#!/bin/bash

# stop script if cmd fails or an undefined variable is used
set -eu

BACKEND_DIR="/app"
BACKEND_JAR="$BACKEND_DIR/pixel-hub.jar"
JDBC_JAR="/usr/share/java/postgresql.jar"
MAIN_CLASS="com.pixelhub.Main"

# check if executable JAR exists
if [ ! -f "$BACKEND_JAR" ]; then
	echo "[ERROR] >> Backend executable JAR not found." >&2
	exit 1
fi

# check if PostgreSQL JDBC driver is available
if [ ! -r "$JDBC_JAR" ]; then
	echo "[ERROR] >> PostgreSQL JDBC driver not found." >&2
	exit 1
fi

# replace bash with JVM and run backend with JDBC driver in foreground
exec java -cp "$BACKEND_JAR:$JDBC_JAR" "$MAIN_CLASS"
