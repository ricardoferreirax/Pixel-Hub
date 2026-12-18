FROM debian:trixie

RUN apt-get update && apt-get install -y curl ca-certificates tar && rm -rf /var/lib/apt/lists/*

RUN curl -fsSL https://github.com/portainer/portainer/releases/download/2.45.6/portainer-2.45.6-linux-amd64.tar.gz \
    -o /tmp/portainer.tar.gz && tar -xzf /tmp/portainer.tar.gz -C /opt && rm /tmp/portainer.tar.gz

COPY ./init_portainer.sh /usr/local/bin/init_portainer.sh

RUN chmod +x /usr/local/bin/init_portainer.sh

ENTRYPOINT ["init_portainer.sh"]
