#!/bin/bash

# stop script if cmd fails or an undefined variable is used
set -eu

NGINX_SSL_DIR="/etc/nginx/ssl"
NGINX_CONFIG_FILE="/etc/nginx/conf.d/default.conf"
NGINX_SSL_CERT="$NGINX_SSL_DIR/pixel-hub.crt"
NGINX_SSL_KEY="$NGINX_SSL_DIR/pixel-hub.key"

echo "[NGINX] >> Creating directory for SSL certificate and private key..."
mkdir -p "$NGINX_SSL_DIR"

echo "[NGINX] >> Checking if SSL certificate and private key exist..."
if [ ! -f "$NGINX_SSL_CERT" ] || [ ! -f "$NGINX_SSL_KEY" ]; then
    echo "[NGINX] >> Generating self-signed SSL certificate..."
    openssl req -x509 -nodes -days 365 -newkey rsa:2048 -keyout "$NGINX_SSL_KEY" \
        -out "$NGINX_SSL_CERT" -subj "/C=PT/ST=Lisbon/L=Lisbon/O=42/OU=Pixel-Hub/CN=${DOMAIN_NAME}" \
        -addext "subjectAltName=DNS:${DOMAIN_NAME},IP:127.0.0.1"
    echo "[NGINX] >> SSL certificate and private key created!"
else
    echo "[NGINX] >> SSL certificate and private key already exist!"
fi

echo "[NGINX] >> Setting SSL certificate and private key permissions..."
chmod 600 "$NGINX_SSL_KEY"
chmod 644 "$NGINX_SSL_CERT"

echo "[NGINX] >> Creating NGINX server config file..."
cat > "$NGINX_CONFIG_FILE" << EOF
# connection header for WebSocket upgrades
map \$http_upgrade \$connection_upgrade
{
    default upgrade;
    ''      close;
}

server
{
	listen 443 ssl;
	listen [::]:443 ssl;
	server_name ${DOMAIN_NAME};
	ssl_certificate ${NGINX_SSL_CERT};
	ssl_certificate_key ${NGINX_SSL_KEY};
	ssl_protocols TLSv1.2 TLSv1.3;

	# redirect homepage to portainer until frontend is implemented
	location = /
	{
		return 302 /portainer/;
	}

	# redirect requests to correct Portainer URL
	location = /portainer
	{
		return 301 /portainer/;
	}

	# forward requests to Portainer container
	location /portainer/
	{
		proxy_pass http://portainer:${PORTAINER_PORT}/;

		proxy_http_version 1.1;

		# preserve info about original client request
		proxy_set_header Host \$host;
		proxy_set_header X-Real-IP \$remote_addr;
		proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
		proxy_set_header X-Forwarded-Proto \$scheme;

		# forward headers required for WebSocket connections
		proxy_set_header Upgrade \$http_upgrade;
		proxy_set_header Connection \$connection_upgrade;
	}

	# forward api requests to java backend
	location /api/ 
	{
		proxy_pass http://backend:${BACKEND_PORT};
		proxy_http_version 1.1;

		# preserve and forward info about original client request
		proxy_set_header Host \$host;
		proxy_set_header X-Real-IP \$remote_addr;
		proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
		proxy_set_header X-Forwarded-Proto \$scheme;

		# close upstream connection after each response
		proxy_set_header Connection "close";

		# configure upstream timeouts
		proxy_connect_timeout 5s;
		proxy_send_timeout 30s;
		proxy_read_timeout 30s;
	}
}
EOF
echo "[NGINX] >> NGINX configuration created successfully."

echo "[NGINX] >> Testing NGINX configuration..."
nginx -t

echo "[NGINX] >> Starting NGINX server in foreground..."

exec nginx -g "daemon off;"
