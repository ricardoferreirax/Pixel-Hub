#!/bin/bash

# stop script if cmd fails or an undefined variable is used
set -eu

PORTAINER_DATA_DIR="/data"
PORTAINER_BIN="/opt/portainer/portainer"
DOCKER_SOCKET="/var/run/docker.sock"

echo "[PORTAINER] >> Checking if Docker socket exists..."
if [ ! -S "$DOCKER_SOCKET" ]; then
    echo "[ERROR] >> Docker socket not found."
    exit 1
fi

echo "[PORTAINER] >> Creating persistent data directory..."
mkdir -p "$PORTAINER_DATA_DIR"
chmod 700 "$PORTAINER_DATA_DIR"

echo "[PORTAINER] >> Starting Portainer server in foreground..."
echo "[PORTAINER] >> Enabling internal HTTP server on port 9000..."
echo "[PORTAINER] >> Configuring reverse proxy base URL /portainer..."

exec "$PORTAINER_BIN" --data "$PORTAINER_DATA_DIR" --host "unix://$DOCKER_SOCKET" --http-enabled --no-setup-token --base-url "/portainer"
