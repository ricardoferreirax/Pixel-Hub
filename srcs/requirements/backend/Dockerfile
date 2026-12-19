FROM debian:trixie

RUN apt-get update && apt-get install -y openjdk-21-jdk-headless make && rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY ./Makefile .
COPY ./src ./src

RUN make

CMD ["java", "-jar", "pixel-hub.jar"]
