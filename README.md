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

## Pantry inventory starter (MMF 1)

- Add and edit items with quantity, unit, category, and storage location.
- Search by name, category, or location.
- Consume a positive custom quantity, including decimals, up to the amount in stock.
- Restore one unit; edit for other inventory adjustments.
- Remove items with confirmation and review the activity history.
- Consume and Restore are paused for an item while its edit form is open, so saving
  the edit cannot overwrite a stock change made in the meantime.
- Keep inventory and history across reloads using browser local storage.

## Expiry triage (MMF 2, in progress)

- Record an optional best-by date when adding or editing an item.
- Each dated item shows a status from today's local date: Expired (date has passed),
  Use now (today through 2 days out), Use soon (3 to 7 days out), or Stable (later).
  The thresholds live in one swappable expiry policy (`defaultExpiryPolicy` in `src/pantry.ts`).
- Pantries saved before best-by dates existed load unchanged; an impossible saved date
  (for example 2026-02-30) is treated as invalid saved data.
- The action queue (consume, snooze, discard) is the next step.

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
validation, decimal remainders, failed storage writes, invalid saved data, and
expiry statuses (using a fixed browser clock).
Vitest unit tests in `src/*.test.ts` cover the pure logic in `src/pantry.ts`
(quantity rounding, saved-data validation, ID generation, consume-amount
checks, and expiry date math and triage); `npm run test:coverage` reports V8 coverage for that module.
