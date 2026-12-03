# PantryPilot

PantryPilot helps students, roommates, and small households manage a shared kitchen. Household members can track pantry quantities, act on approaching best-by dates, record food waste, set monthly waste-cost goals, and generate and approve five-day meal plans. The application uses React and TypeScript, a Java 21 Spring Boot API, and PostgreSQL. Shopping-list reconciliation and some collaboration controls remain partial; the release notes identify those limits.

- **Live application:** https://pantry-pilot-516323.uc.r.appspot.com/
- **Project 2 Report (GitHub Pages):** https://alex-hanley.github.io/Group20_PantryPilot_CS_3300/
- **Release:** [v2.0](https://github.com/Alex-Hanley/Group20_PantryPilot_CS_3300/releases/tag/v2.0)
- **[Release Notes](docs/RELEASE_NOTES.md)** — every MMF's status, fixes, and known defects.
- **[Install Guide](docs/INSTALL_GUIDE.md)** — prerequisites, configuration, build, run, and troubleshooting.

## Access the live application

Open the live URL and create an account. Create a household, or use an existing household owner's invitation code to join one. No shared customer password is required. Use **Pantry** for inventory, expiry, and waste features, and **Meal plans** for planning. Owners manage invitations and members in the household controls.

The live site tracks successful deployments from `main`; the `v2.0` tag is the fixed source snapshot for the implementation interview. Later deployments can differ from that snapshot.

## Run locally with Docker

Install Git and Docker Desktop with Compose v2, then:

```sh
git clone https://github.com/Alex-Hanley/Group20_PantryPilot_CS_3300.git
cd Group20_PantryPilot_CS_3300
git checkout v2.0
cp .env.example .env
```

Edit `.env`: choose a local database password and set **both** `POSTGRES_PASSWORD` and `DATABASE_PASSWORD` to that same value. To generate meal plans, also set `OPENAI_API_KEY`; other workflows work without it. Then:

```sh
docker compose up --build -d
docker compose ps
```

Open http://localhost:8080. Check http://localhost:8080/api/health for `UP`. The first build downloads dependencies and can take several minutes. `docker compose down` stops the app while preserving the database volume. See the [Install Guide](docs/INSTALL_GUIDE.md) for native development and recovery steps.

## Release scope

| MMF | v2.0 status |
| --- | --- |
| 1 — Trusted pantry inventory | Complete |
| 2 — Expiry triage and action queue | Complete |
| 3 — Constraint-safe weekly meal plan | Complete for the implemented five-day scope |
| 4 — Shopping-list reconciliation | Partial |
| 5 — Waste analytics and monthly goals | Complete |
| 6 — Shared household collaboration | Partial |

These statuses describe the implemented workflows, not a claim that every proposed feature or every possible input has been verified. Details and missing functionality are in the [Release Notes](docs/RELEASE_NOTES.md).

## Development and verification

The full account application uses the backend and PostgreSQL. Browser-local storage is limited to the optional development demo and its tests; it is not the production persistence mechanism.

```sh
npm ci
npm run build
npm run test:unit
npx playwright install chromium
npm test
cd backend
./mvnw -B verify
```

Backend tests require Java 21 and a running Docker engine for PostgreSQL Testcontainers. Native UI development also requires Node.js 22.12+ within the Node 22 release line; follow the [Install Guide](docs/INSTALL_GUIDE.md) to start the API and Vite together.

## Deployment and supporting documents

- [App Engine CI/CD](docs/APP_ENGINE.md): the active GCP deployment. Tests run on GitHub; successful main pushes deploy through the laptop runner.
- [Docker guide](docs/docker.md): image stages, Compose services, and persistent local storage.
- [Cloud Run alternative](deploy/README.md): a separate manual deployment option, not the current live service.
- [Meal-plan contract](docs/meal-plan-contract.md): planning model and intended shopping integration.
- [Testing report](docs/Group_20_Project2_Testing.pdf): historical milestone evidence, not the current release inventory.
- [Team presentation](docs/Presentation_Project2_Team20.pdf): supplied slides; current implementation status is documented in the release notes and web report.

Secrets belong in local ignored environment files, GitHub Actions secrets, or protected deployment configuration. Never commit real API keys, database passwords, or service-account credentials. See the Install Guide for the exact variables.
