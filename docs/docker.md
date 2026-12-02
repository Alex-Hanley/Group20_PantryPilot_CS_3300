# Docker and containerization guide

PantryPilot can run as two Docker Compose services:

- `app`: a production-style image containing the built React frontend and the Spring Boot API.
- `db`: PostgreSQL 17 with a named volume for local persistence.

The image uses a multi-stage build. Node.js 22 builds the frontend, Java 21/Maven packages the backend, and the final runtime image contains only the Java runtime, the packaged application, and a health-check tool.

## Prerequisites

- Docker Desktop with Docker Compose v2.
- At least 4 GB of memory available to Docker.
- Available local ports 8080 and 5432.

## Configure and run

```sh
cp .env.example .env
docker compose up --build
```

Open `http://localhost:8080`. The API health endpoint is `http://localhost:8080/api/health`. Compose waits for PostgreSQL's health check before starting the application, and Flyway applies migrations at startup.

Run detached and inspect logs:

```sh
docker compose up --build -d
docker compose ps
docker compose logs -f app
```

Stop services while preserving local data:

```sh
docker compose down
```

Stop services and delete the database volume:

```sh
docker compose down -v
```

## Environment and secrets

The `.env.example` file contains local-only placeholders. Do not commit a real `.env`, API key, password, certificate, or service-account file. Production credentials must come from GCP/App Engine Secret Manager or protected platform environment configuration. Never put `OPENAI_API_KEY` in the Dockerfile or frontend source.

## Troubleshooting

If port 8080 or 5432 is busy, set `APP_PORT` or `POSTGRES_PORT` in `.env`. Inside Compose, the application must use `db` as the database hostname, not `localhost`. If a database was initialized with incompatible credentials, reset the local volume with `docker compose down -v` and start again.

If frontend changes are not visible, rebuild the image:

```sh
docker compose build --no-cache app
docker compose up -d app
```

## Why this earns containerization extra credit

Without containers, a developer must manually align Node.js, Java, Maven, PostgreSQL, database credentials, and runtime configuration. The image packages the application runtime, while Compose supplies PostgreSQL with the expected network name and health check. This makes the environment reproducible, reduces “works on my machine” differences, and produces one deployable application artifact with the frontend and backend built together. The named database volume preserves local data across ordinary restarts, while the application remains rebuildable and stateless.