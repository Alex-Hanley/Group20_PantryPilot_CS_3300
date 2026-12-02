# PantryPilot production image. The frontend is built first, copied into
# Spring Boot's static resources, and served by the same process as the API.
FROM node:22-bookworm AS frontend-build
WORKDIR /workspace
COPY package.json package-lock.json ./
RUN npm ci
COPY index.html vite.config.ts tsconfig.json vitest.config.ts playwright.config.ts ./
COPY src ./src
COPY tests ./tests
RUN npm run build

FROM maven:3.9.11-eclipse-temurin-21 AS backend-build
WORKDIR /workspace/backend
COPY backend/pom.xml backend/mvnw ./
COPY backend/.mvn ./.mvn
RUN chmod +x ./mvnw && ./mvnw -B dependency:go-offline
COPY backend/src ./src
COPY --from=frontend-build /workspace/dist ./src/main/resources/static
RUN ./mvnw -B -DskipTests clean package

FROM eclipse-temurin:21-jre-jammy AS runtime
WORKDIR /app
RUN apt-get update \
    && apt-get install --no-install-recommends -y curl \
    && rm -rf /var/lib/apt/lists/*
COPY --from=backend-build /workspace/backend/target/pantrypilot-0.0.1-SNAPSHOT.jar /app/pantrypilot.jar
USER 10001:10001
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=45s --retries=5 \
  CMD curl --fail --silent http://localhost:8080/api/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/pantrypilot.jar"]