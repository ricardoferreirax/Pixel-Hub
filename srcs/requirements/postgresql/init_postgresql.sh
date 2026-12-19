#!/bin/bash

# stop script if cmd fails or an undefined variable is used
set -eu

POSTGRES_DATA_DIR="/var/lib/postgresql/data"
POSTGRES_RUN_DIR="/var/run/postgresql"
POSTGRES_BIN_DIR="/usr/lib/postgresql/17/bin"
POSTGRES_CONFIG_FILE="/etc/postgresql/postgresql.conf"
POSTGRES_HBA_FILE="/etc/postgresql/pg_hba.conf"
POSTGRES_INIT_FILE="$POSTGRES_DATA_DIR/.postgresql_ready"

echo "[POSTGRESQL] >> Checking if DB secret exists..."
if [ -s /run/secrets/db_pass ]; then
    DB_PASSWORD=$(cat /run/secrets/db_pass)
else
    echo "[ERROR] >> Required DB secret not found or empty."
    exit 1
fi

echo "[POSTGRESQL] >> Creating persistent and runtime directories..."
mkdir -p "$POSTGRES_DATA_DIR" "$POSTGRES_RUN_DIR" /etc/postgresql

echo "[POSTGRESQL] >> Giving postgres ownership of required directories..."
chown postgres:postgres "$POSTGRES_DATA_DIR" "$POSTGRES_RUN_DIR"

echo "[POSTGRESQL] >> Setting directory permissions..."
chmod 700 "$POSTGRES_DATA_DIR"
chmod 750 "$POSTGRES_RUN_DIR"

echo "[POSTGRESQL] >> Creating PostgreSQL config file..."
cat > "$POSTGRES_CONFIG_FILE" << EOF
# listen for connections from other containers in docker network
listen_addresses = '*'
port = ${DB_PORT}

# directory containing Unix socket for local connections
unix_socket_directories = '${POSTGRES_RUN_DIR}'

# path to client authentication configuration file
hba_file = '${POSTGRES_HBA_FILE}'
EOF

echo "[POSTGRESQL] >> Creating PostgreSQL authentication config file..."
cat > "$POSTGRES_HBA_FILE" << EOF
# TYPE  DATABASE     USER       ADDRESS   METHOD
local   all          postgres             peer
host    ${DATABASE}  ${DB_USER}  samenet   scram-sha-256
EOF

echo "[POSTGRESQL] >> Setting config file ownership and permissions..."
chown root:postgres "$POSTGRES_CONFIG_FILE" "$POSTGRES_HBA_FILE"
chmod 640 "$POSTGRES_CONFIG_FILE" "$POSTGRES_HBA_FILE"

echo "[POSTGRESQL] >> Checking if database cluster exists..."
if [ ! -s "$POSTGRES_DATA_DIR/PG_VERSION" ]; then
    echo "[POSTGRESQL] >> Initializing PostgreSQL database cluster..."
    runuser -u postgres -- "$POSTGRES_BIN_DIR/initdb" -D "$POSTGRES_DATA_DIR" --encoding=UTF8 \
		--auth-local=peer --auth-host=scram-sha-256
    echo "[POSTGRESQL] >> DB cluster initialized!"
else
    echo "[POSTGRESQL] >> DB cluster already exists."
fi

echo "[POSTGRESQL] >> Checking if DB config is completed..."
if [ ! -f "$POSTGRES_INIT_FILE" ]; then
    echo "[POSTGRESQL] >> Starting temp PostgreSQL server..."
    runuser -u postgres -- "$POSTGRES_BIN_DIR/pg_ctl" -D "$POSTGRES_DATA_DIR" \
        -o "-c config_file=$POSTGRES_CONFIG_FILE -c listen_addresses=" -w start
    echo "[POSTGRESQL] >> Temp server is ready!"

    echo "[POSTGRESQL] >> Configuring database and application user..."
    DB_PASSWORD="$DB_PASSWORD" runuser -u postgres -- "$POSTGRES_BIN_DIR/psql" \
        -h "$POSTGRES_RUN_DIR" -p "$DB_PORT" -d postgres -v ON_ERROR_STOP=1 -v db_user="$DB_USER" \
		-v db_name="$DATABASE" <<'SQL'

-- read database password from environment
\getenv db_password DB_PASSWORD

-- create application user if it does not exist
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'db_user', :'db_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = :'db_user')
\gexec

-- create database if it does not exist
SELECT format('CREATE DATABASE %I OWNER %I', :'db_name', :'db_user')
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = :'db_name')
\gexec

-- remove default database privileges from other users
REVOKE ALL ON DATABASE :"db_name" FROM PUBLIC;

SQL
    echo "[POSTGRESQL] >> DB config completed."

    echo "[POSTGRESQL] >> Stopping temp PostgreSQL server..."
    runuser -u postgres -- "$POSTGRES_BIN_DIR/pg_ctl" -D "$POSTGRES_DATA_DIR" -w stop

    echo "[POSTGRESQL] >> Creating initialization marker..."
    touch "$POSTGRES_INIT_FILE"
    chown postgres:postgres "$POSTGRES_INIT_FILE"
else
    echo "[POSTGRESQL] >> DB already configured. Skipping initialization."
fi

echo "[POSTGRESQL] >> Starting PostgreSQL server in foreground on port $DB_PORT..."
exec setpriv --reuid=postgres --regid=postgres --init-groups -- "$POSTGRES_BIN_DIR/postgres" \
    -D "$POSTGRES_DATA_DIR" -c "config_file=$POSTGRES_CONFIG_FILE"
