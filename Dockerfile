# syntax=docker/dockerfile:1

FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /workspace

# Resolve dependencies in their own layer for faster local rebuilds.
COPY pom.xml .
RUN mvn -B -ntp -DskipTests dependency:go-offline

COPY src ./src
RUN mvn -B -ntp -DskipTests package

FROM eclipse-temurin:17-jre-jammy
WORKDIR /app

# Run as an unprivileged numeric user; logs are writable via a compose volume.
RUN mkdir -p /app/logs && chown 10001:0 /app/logs
COPY --from=build /workspace/target/text-to-sql-analytics-0.1.0-SNAPSHOT.jar /app/app.jar

USER 10001:0
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
