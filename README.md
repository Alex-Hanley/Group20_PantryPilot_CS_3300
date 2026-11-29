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

The Spring Boot API lives in `backend/`. It does not serve app data yet: the
frontend still saves to browser storage. Running it needs Java 21+ and Docker.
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
