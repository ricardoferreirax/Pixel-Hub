FROM debian:trixie

RUN apt-get update && apt-get install -y openjdk-21-jdk-headless make && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# copy Java Makefile and source files
COPY ./Makefile .
COPY ./src ./src

# compile Java source files and generate executable JAR
RUN make

# execute compiled Java application
CMD ["java", "-jar", "pixel-hub.jar"]
