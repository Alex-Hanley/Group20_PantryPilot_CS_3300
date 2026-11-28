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

## Expiry triage and action queue (MMF 2)

- Record an optional best-by date when adding or editing an item.
- Each dated item shows a status from today's local date: Expired (date has passed),
  Use now (today through 2 days out), Use soon (3 to 7 days out), or Stable (later).
  The thresholds live in one swappable expiry policy (`defaultExpiryPolicy` in `src/pantry.ts`).
- Pantries saved before best-by dates existed load unchanged; an impossible saved date
  (for example 2026-02-30) is treated as invalid saved data.
- The action queue lists in-stock items that are Expired, Use now, or Use soon, most
  urgent first. Stable and undated items are only counted. Each item appears at most once.
- From the queue, consume an amount, snooze the item for 1 day, or discard an amount
  with a reason (Expired, Spoiled, Uneaten leftovers, Other).
- Snoozing hides the item until tomorrow; the queue re-checks the date every minute, so
  snoozes and statuses roll over at midnight without a reload. Changing an item's
  best-by date clears its snooze; other edits keep it.
- Each discard is saved as a structured event (item, amount, unit, category, reason,
  time) as well as an activity entry, for the waste analytics in MMF 5. Pantries saved
  before discard events existed still load.
- Queue actions are paused while that item's edit form is open.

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
validation, decimal remainders, failed storage writes, invalid saved data,
expiry statuses, and the action queue (using a fixed or simulated browser clock).
Vitest unit tests in `src/*.test.ts` cover the pure logic in `src/pantry.ts`
(quantity rounding, saved-data validation, ID generation, consume-amount
checks, expiry date math and triage, snoozing, discard validation, and queue grouping); `npm run test:coverage` reports V8 coverage for that module.
