# SmartGeo server image (Spring Boot + web admin). Used by docker-compose.yml.

# ---- 1. Build the jar with Maven ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

# ---- 2. Run it with a small Java 21 image, as a non-root user ----
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 1001 smartgeo && mkdir -p /app/uploads && chown smartgeo /app/uploads
COPY --from=build /build/target/smartgeo-0.0.1-SNAPSHOT.jar app.jar
USER smartgeo
ENV UPLOAD_DIR=/app/uploads
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
