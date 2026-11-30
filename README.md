# PantryPilot

CS 3300 Project 2 - Team 20.

A shared pantry and meal-planning application for tracking inventory, reducing
food waste, and coordinating household shopping.

## Run locally

Use Node.js 22.12+ and npm.

```sh
npm ci
npm run dev
```

Open the local URL printed by Vite.

## Backend (in progress)

The Spring Boot API lives in `backend/`. It has accounts, households, and the
shared inventory, but the frontend does not use it yet: the app still saves to
browser storage until the frontend switch-over. Running it needs Java 21+ and Docker.
Maven is not needed, because the included wrapper (`./mvnw`) downloads it.

```sh
cd backend
docker compose up -d     # local PostgreSQL 17 on port 5432
./mvnw spring-boot:run   # API on http://localhost:8080
```

Check `http://localhost:8080/api/health`: it reports `UP` for the app and the
database. While `npm run dev` is running, the Vite dev server forwards `/api`
requests to the backend, so `http://localhost:5173/api/health` works too.

`./mvnw spring-boot:test-run` starts the API against a temporary database
instead, with no `docker compose` needed.

Backend tests (`./mvnw verify`) start their own PostgreSQL with
Testcontainers, so Docker must be running.

Architecture: a layered Spring Boot monolith (controller → service → repository
→ PostgreSQL, with Flyway migrations in `backend/src/main/resources/db/migration`).

### API

All endpoints are under `/api` and use JSON. Errors are problem-details objects
whose `detail` is a message to show the user; invalid fields are listed in `errors`.

| Method and path | What it does |
|---|---|
| `GET /api/auth/csrf` | Sets the `XSRF-TOKEN` cookie (call once at startup) |
| `POST /api/auth/register` | Create an account and log in |
| `POST /api/auth/login` · `POST /api/auth/logout` | Log in or out |
| `GET /api/auth/me` | The logged-in user and their household (or `null`) |
| `POST /api/households` · `GET /api/households/current` | Create a household (you become its owner) · see it and its members |
| `GET /api/items?query=` | The household's items, optionally filtered by name, category, or location |
| `POST /api/items` | Add an item |
| `PUT /api/items/{id}` | Edit an item; send `{"item": {...}, "version": n}` with the version you loaded |
| `POST /api/items/{id}/consume` · `/restore` | Change stock by `{"amount": n}` |
| `DELETE /api/items/{id}` | Remove an item |
| `GET /api/activity?limit=50` | Household history, newest first |

How it fits together:

- **Login** uses a server-side session (an HttpOnly `JSESSIONID` cookie). Every
  `POST`, `PUT`, and `DELETE` must send the `XSRF-TOKEN` cookie's value in an
  `X-XSRF-TOKEN` header, or it is rejected with 403.
- **Household scoping:** every inventory request acts on the caller's own
  household, looked up from their membership. Another household's item ids
  return 404.
- **Concurrent edits:** items carry a `version`. An edit based on an older
  version returns 409 instead of overwriting someone else's change.
- **Quantities** are exact decimals (up to 6 decimal places), so the frontend's
  floating-point rounding issue (D-4) does not occur on the server.
- **Activity history (Observer pattern):** the inventory service publishes an
  `InventoryChangedEvent` for every change, and `ActivityLogListener` records it
  in the same database transaction. The inventory code does not depend on the
  activity code, so future listeners (for example waste analytics) can subscribe
  without changing it.

## Pantry inventory starter (MMF 1)

- Add and edit items with quantity, unit, category, and storage location.
- Search by name, category, or location.
- Consume a positive custom quantity, including decimals, up to the amount in stock.
- Restore one unit; edit for other inventory adjustments.
- Remove items with confirmation and review the activity history.
- Consume and Restore are paused for an item while its edit form is open, so saving
  the edit cannot overwrite a stock change made in the meantime.
- Keep inventory and history across reloads using browser local storage.

Consumption rejects blank, nonnumeric, non-finite, zero, negative, and over-stock amounts.
Successful consumption records the amount and unit in activity history. Decimal
results are normalized to 15 significant digits for ordinary pantry quantities;
this prototype is not intended for arbitrary-precision measurement.
Quantities cannot be negative. Items begin empty; no sample data is inserted.
This is a single-browser prototype, not the complete shared-household MMF.
Data is not synchronized between tabs, devices, or users. Clearing browser
storage deletes it. Java 21, Spring Boot, PostgreSQL, authentication, and
shared-household persistence are planned follow-up work.

## Verification

```sh
npm run build
npx playwright install chromium
npm test
npm run test:unit
npm run test:coverage
```

The build type-checks TypeScript and creates the production bundle in `dist/`.
Browser tests cover the inventory workflow, reload persistence, quantity
validation, decimal remainders, failed storage writes, and invalid saved data.
Vitest unit tests in `src/*.test.ts` cover the pure logic in `src/pantry.ts`
(quantity rounding, saved-data validation, ID generation, and consume-amount
checks); `npm run test:coverage` reports V8 coverage for that module.

### API contract

See [API usage and examples](docs/API.md) and the importable [OpenAPI contract](docs/openapi.json) for implemented routes, cookie/CSRF authentication, quantity rules, conflict handling, and explicitly unsupported features.
### CI reports

CI builds the frontend, runs unit coverage and Chromium browser tests, and runs Maven verification with Testcontainers on Ubuntu. Pull-request runs cancel superseded runs for the same ref and time out after 20 minutes per job. Workflow permissions are read-only.

Download `frontend-reports` from the Actions run for HTML/LCOV unit coverage, the Playwright HTML report, and failure traces/screenshots. Download `backend-reports` for Surefire/Failsafe results. Reports are retained for seven days, including failed runs when reports were generated. A setup failure can occur before any report exists. No coverage threshold is enforced yet; a passing run is not proof of complete coverage. Set branch protection separately to require the `frontend` and `backend` jobs and review approval.
