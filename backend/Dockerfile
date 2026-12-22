# Stage 1: Build Spring Boot executable JAR with Maven
FROM maven:3.9.9-eclipse-temurin-21 AS builder
WORKDIR /build

COPY pom.xml .
RUN mvn dependency:go-offline -B

COPY src ./src
RUN mvn clean package -DskipTests -B

# Stage 2: Lightweight, non-root Java 21 JRE runtime
FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

RUN apk add --no-cache curl \
    && addgroup -S syncora \
    && adduser -S syncora -G syncora

COPY --from=builder --chown=syncora:syncora /build/target/*.jar /app/app.jar

USER syncora:syncora
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=45s --retries=3 \
    CMD curl -fsS http://127.0.0.1:${PORT:-8080}/actuator/health/readiness || exit 1

ENTRYPOINT ["sh", "-c", "exec java -XX:MaxRAMPercentage=75.0 -Djava.security.egd=file:/dev/urandom -jar /app/app.jar"]
