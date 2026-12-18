FROM debian:trixie

RUN apt-get update && apt-get install -y postgresql-common && \
    echo "create_main_cluster = false" >> /etc/postgresql-common/createcluster.conf && \
    apt-get install -y postgresql && rm -rf /var/lib/apt/lists/*

COPY ./tools/init_postgresql.sh /usr/local/bin/init_postgresql.sh

RUN chmod +x /usr/local/bin/init_postgresql.sh

ENTRYPOINT ["init_postgresql.sh"]
