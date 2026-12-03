# PantryPilot v2.0 Install Guide

## Access without installation

Open https://pantry-pilot-516323.uc.r.appspot.com/ in a current browser. Register an account and create a household, or join using an owner's invitation code. There are no shared demo credentials. Pantry and Meal plans are the released application sections; see [Release Notes](RELEASE_NOTES.md) for partial features.

## Prerequisites

- A current Chrome, Edge, Firefox, or Safari browser, internet access, and Git.
- Recommended development machine: 8 GB RAM and 10 GB free disk space. This is a practical recommendation, not a measured minimum; no GPU is needed.
- **Docker path:** Docker Desktop (macOS/Windows) or Docker Engine (Linux), with Compose v2. Allocate at least 4 GB RAM to Docker. Node, Java, Maven, and PostgreSQL are built/run inside containers.
- **Native development path:** Node.js 22.12+ in the Node 22 line, its bundled npm, JDK 21, and PostgreSQL 17. The Maven wrapper downloads Maven. Docker is needed for backend Testcontainers tests even when developing natively.
- Free ports: 8080 (application/API), 5432 (database), and 5173 (Vite, native development only). Docker host ports can be overridden as described below.

## Dependencies and services

The frontend uses React, TypeScript and Vite. The backend uses Spring Boot/Security/Data JPA, PostgreSQL JDBC, Flyway migrations, and the Cloud SQL connector. `npm ci` and the Maven wrapper resolve libraries from the checked-in manifests; do not install those libraries manually. Tests use Playwright/Chromium, Vitest, JUnit, and PostgreSQL Testcontainers.

Meal generation uses an OpenAI-compatible API and requires a valid provider key and quota. No key is required for inventory, expiry, household membership, or waste workflows. GCP hosting requires App Engine, Cloud SQL, Cloud Build, Artifact Registry, IAM permissions, billing, and an authenticated deployment runner.

## Download the delivered version

```sh
git clone https://github.com/Alex-Hanley/Group20_PantryPilot_CS_3300.git
cd Group20_PantryPilot_CS_3300
git checkout v2.0
```

Alternatively, download the source archive from the [v2.0 GitHub release](https://github.com/Alex-Hanley/Group20_PantryPilot_CS_3300/releases/tag/v2.0) and extract it. Run subsequent commands from the extracted repository root. Use the tag for the interview; `main` can change.

## Configure secrets

Copy `.env.example` to `.env` for Docker Compose. `.env` is ignored by Git. Replace the local password placeholders; set `POSTGRES_PASSWORD` and `DATABASE_PASSWORD` to the same value before first startup.

| Variable | Purpose |
| --- | --- |
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | Initialize the Compose PostgreSQL database/user. Defaults are local examples only. |
| `DATABASE_URL` | JDBC URL. Compose: `jdbc:postgresql://db:5432/pantrypilot`; native: `jdbc:postgresql://localhost:5432/pantrypilot`. |
| `DATABASE_USERNAME`, `DATABASE_PASSWORD` | Application's database login; must match the initialized database. |
| `SESSION_COOKIE_SECURE` | `false` for local HTTP; `true` for deployed HTTPS. |
| `OPENAI_API_KEY` | Optional for the rest of the app; required to generate new meal proposals. Keep it server-side. |
| `OPENAI_MODEL`, `OPENAI_BASE_URL`, `OPENAI_TIMEOUT` | Optional provider model, endpoint, and request timeout; defaults are in `.env.example`. |
| `APP_PORT`, `POSTGRES_PORT` | Optional Compose host ports, default 8080 and 5432. Internal container ports do not change. |

Never commit real API keys, database passwords, `.env`, certificates, service-account JSON, or local gcloud credentials. No secrets belong in frontend variables or the Dockerfile. Production uses GitHub Actions secrets and protected App Engine runtime environment configuration; this is not a claim that the active App Engine deployment uses Secret Manager. Access to deployment configuration must be restricted.

## Build and run with Docker (recommended)

```sh
cp .env.example .env
# Edit .env before the first startup.
docker compose up --build -d
docker compose ps
docker compose logs -f app
```

Open http://localhost:8080. The Dockerfile compiles the frontend, embeds it in the backend JAR, and runs it as a non-root user. Compose waits for PostgreSQL before starting the app. Flyway creates the application tables automatically; no manual SQL schema import is needed.

Check http://localhost:8080/api/health for `UP`. The first build/startup can take several minutes. Register, create a household, add an item, and reload to verify persistence.

```sh
docker compose down       # stop; preserve the database volume
```

Start again with `docker compose up -d`. Do not add `-v` unless intentionally deleting all local database data. The local volume is independent of the production Cloud SQL database.

## Build and run natively

The backend's development Compose file uses the local-only user/password `pantrypilot`. Use the separate Compose project below to keep its volume separate from the root stack. Do not run both stacks on the same host port 5432.

```sh
docker compose -p pantrypilot-native -f backend/compose.yaml up -d
```

In Terminal 1, set any optional provider variables in the shell, then run:

```sh
cd backend
./mvnw spring-boot:run
```

Defaults connect to `localhost:5432/pantrypilot` using the development credentials above. If you use a different PostgreSQL installation, set `DATABASE_URL`, `DATABASE_USERNAME`, and `DATABASE_PASSWORD` in this terminal first. A root `.env` is not automatically loaded by Maven or Java. In particular, the Compose hostname `db` is not the native hostname.

In Terminal 2, from the repository root:

```sh
npm ci
npm run dev
```

Open http://localhost:5173. Vite forwards `/api` to port 8080. Starting Vite alone does not start the API or database.

For a combined production JAR (POSIX shell on macOS/Linux, or Git Bash on Windows):

```sh
npm ci
npm run build
mkdir -p backend/src/main/resources/static
cp -R dist/. backend/src/main/resources/static/
cd backend
./mvnw -B -DskipTests clean package
java -jar target/pantrypilot-0.0.1-SNAPSHOT.jar
```

The JAR filename follows the Maven artifact version and remains `0.0.1-SNAPSHOT`; `v2.0` is the Git release tag. The database must already be running. On Windows, use `mvnw.cmd` for Maven commands if not using a POSIX shell. Generated `dist/`, `target/`, and copied static assets are build output, not source changes to commit.

## Verification

```sh
npm run build
npm run test:unit
npx playwright install chromium
npm test
cd backend
./mvnw -B verify
```

Keep Docker running for backend tests. Playwright starts its own Vite server on 5173; stop a manually started server on that port before running it. The browser suite includes a development-only local demo and mocked API tests. These are not all live-backend tests. The recorded local-demo expected failure D-4 is described in the release notes.

## GCP deployment

The live service is App Engine Standard in project `pantry-pilot-516323`, service `default`, backed by PostgreSQL 17 Cloud SQL instance `pantrypilot-db` in `us-central1`. See [App Engine setup](APP_ENGINE.md) for another deployment's prerequisites, roles, variables, and secrets.

The repository workflow tests pull requests and main. A successful push/merge to `main` builds and deploys through the registered self-hosted laptop runner, using its gcloud login. The laptop must be awake, logged in, and online for deployment; the deployed website itself does not depend on the laptop staying on. Creating a Git tag alone does not trigger deployment. The release tag identifies fixed source, while the live URL follows subsequent main deployments.

GitHub variables are `GCP_PROJECT_ID`, `GAE_SERVICE`, `GAE_SERVICE_ACCOUNT`, `CLOUD_SQL_INSTANCE`, `DATABASE_NAME`, and `DATABASE_USERNAME`. GitHub secrets are `DATABASE_PASSWORD` and the optional provider `OPENAI_API_KEY`. A temporary runtime config is generated and deleted after deployment. The active service uses `GAE_SERVICE=default`, overriding the template's `pantrypilot` fallback. App Engine's disk-space health check uses writable `/tmp`.

The [Cloud Run guide](../deploy/README.md) is an alternative manual path; it is not how the published application is deployed.

## Troubleshooting

| Symptom | Action |
| --- | --- |
| Sign-in page cannot reach the API | Start both PostgreSQL and Spring Boot. In native development, use Vite on 5173 and the API on 8080. |
| Node/Vite engine error | Use Node 22.12 or newer within Node 22; rerun `npm ci`. |
| Port already in use | Stop the competing local service or set `APP_PORT`/`POSTGRES_PORT` in `.env`. Do not change Compose's internal `db:5432` address to the host port. |
| Database password authentication fails | Match app credentials to the existing database. Changing `.env` does not change a password in an already-initialized volume. Restore the original credentials or change the database user's password deliberately. Delete a disposable volume only if you accept losing its data. |
| Backend tests cannot find Docker | Start Docker Desktop/Engine and verify `docker info`. |
| Meal provider is not configured / request times out | Set the server-side provider key; check its quota, model availability and outbound network access. Restart/redeploy after changing runtime configuration. |
| 403 on a mutation | Allow cookies and use the same-origin app. The client must obtain `/api/auth/csrf` and send the cookie value as `X-XSRF-TOKEN`. |
| 409 when editing | Another edit won. Preserve the draft, refresh and reconcile against the current item/plan version. |
| Sign-in is lost after restart/deploy | Sessions are in memory. Sign in again; inventory remains in PostgreSQL. |
| Flyway migration/checksum error | Confirm the correct release and database backup. Do not delete migration history or edit applied SQL to force startup. Restore a compatible schema or investigate the mismatch. |
| GCP deployment stays queued | Check the self-hosted runner is online and the laptop is awake. |
| Health is 503 with only diskSpace DOWN on App Engine | Confirm `MANAGEMENT_HEALTH_DISKSPACE_PATH=/tmp` is in runtime configuration. |
| Shopping/comments/assignment controls cannot be found | These workflows remain partial; see Release Notes. They are not installation failures. |
