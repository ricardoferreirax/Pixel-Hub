FROM debian:trixie

RUN apt-get update && apt-get install -y nginx openssl netcat-openbsd && rm -rf /var/lib/apt/lists/*

COPY ./init_nginx.sh /usr/local/bin/init_nginx.sh

RUN chmod +x /usr/local/bin/init_nginx.sh

ENTRYPOINT ["init_nginx.sh"]
