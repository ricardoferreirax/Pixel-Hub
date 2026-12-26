FROM debian:trixie

# install Java compiler, build tools and PostgreSQL JDBC driver
RUN apt-get update && apt-get install -y openjdk-21-jdk-headless make libpostgresql-jdbc-java \
	&& rm -rf /var/lib/apt/lists/*

# set working directory for backend container
WORKDIR /app

# copy Java makefile and source files
COPY ./Makefile .
COPY ./src ./src

# compile Java source files and generate executable JAR
RUN make

# copy backend initialization script
COPY ./init_backend.sh /usr/local/bin/init_backend.sh

RUN chmod +x /usr/local/bin/init_backend.sh

ENTRYPOINT ["init_backend.sh"]
