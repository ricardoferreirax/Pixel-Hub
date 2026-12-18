#!/bin/bash

# stop script if cmd fails or an undefined variable is used
set -eu

POSTGRES_DATA_DIR="/var/lib/postgresql/data"
POSTGRES_RUN_DIR="/var/run/postgresql"
POSTGRES_BIN_DIR="/usr/lib/postgresql/17/bin"
POSTGRES_CONFIG_FILE="/etc/postgresql/postgresql.conf"
POSTGRES_HBA_FILE="/etc/postgresql/pg_hba.conf"
POSTGRES_INIT_FILE="$POSTGRES_DATA_DIR/.postgresql_ready"

echo "[POSTGRESQL] >> Checking if database secret exists..."
if [ -s /run/secrets/db_pass ]; then
    DB_PASSWORD=$(cat /run/secrets/db_pass)
else
    echo "[ERROR] >> Required database secret not found or empty."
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

echo "[POSTGRESQL] >> Checking if database is already initialized..."
if [ ! -f "$POSTGRES_INIT_FILE" ]; then
    echo "[POSTGRESQL] >> No initialization file found. Initializing database..."
	echo "[POSTGRESQL] >> Create initial database cluster as postgres system user..."
	runuser -u postgres -- "$POSTGRES_BIN_DIR/initdb" -D "$POSTGRES_DATA_DIR" --encoding=UTF8 \
    	--auth-local=peer --auth-host=scram-sha-256

    echo "[POSTGRESQL] >> Starting temp PostgreSQL server..."
	echo "[POSTGRESQL] >> Wait until temp server is ready to accept local connections..."
    runuser -u postgres -- "$POSTGRES_BIN_DIR/pg_ctl" -D "$POSTGRES_DATA_DIR" \
        -o "-c config_file=$POSTGRES_CONFIG_FILE -c listen_addresses=" start
    echo "[POSTGRESQL] >> Temp server is ready!"

    echo "[POSTGRESQL] >> Creating database $DATABASE and user $DB_USER..."
	echo "[POSTGRESQL] >> Execute SQL cmds to create database and user with password..."
    DB_PASSWORD="$DB_PASSWORD" runuser -u postgres -- "$POSTGRES_BIN_DIR/psql" -h "$POSTGRES_RUN_DIR" \
		-p "$DB_PORT" -d postgres -v ON_ERROR_STOP=1 -v db_user="$DB_USER" -v db_name="$DATABASE" <<'SQL'
-- read database pass from environment
\getenv db_password DB_PASSWORD

-- create application user with login privileges
CREATE ROLE :"db_user" LOGIN PASSWORD :'db_password';

-- create database and assign ownership to application user
CREATE DATABASE :"db_name" OWNER :"db_user";

-- remove default database privileges from other users
REVOKE ALL ON DATABASE :"db_name" FROM PUBLIC;

SQL
    echo "[POSTGRESQL] >> Database and user configuration created!"

    echo "[POSTGRESQL] >> Stopping temp PostgreSQL server..."
    runuser -u postgres -- "$POSTGRES_BIN_DIR/pg_ctl" -D "$POSTGRES_DATA_DIR" stop

    echo "[POSTGRESQL] >> Creating initialization marker..."
    touch "$POSTGRES_INIT_FILE"
    chown postgres:postgres "$POSTGRES_INIT_FILE"
else
    echo "[POSTGRESQL] >> Database already initialized. Skip initialization."
fi

# replace bash with PostgreSQL and run server as postgres user
echo "[POSTGRESQL] >> Starting PostgreSQL server in foreground on port $DB_PORT..."
exec setpriv --reuid=postgres --regid=postgres --init-groups -- "$POSTGRES_BIN_DIR/postgres" \
	-D "$POSTGRES_DATA_DIR" -c "config_file=$POSTGRES_CONFIG_FILE"
