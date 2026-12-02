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

## Run with Docker

Docker Compose builds the frontend and backend into one application image and
starts PostgreSQL with a persistent local volume:

```sh
cp .env.example .env
docker compose up --build
```

Open `http://localhost:8080`. See [the Docker guide](docs/docker.md) for
configuration, health checks, troubleshooting, and the containerization design.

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
| `POST /api/households/join` | Redeem a valid invite code and join its household as a member |
| `DELETE /api/households/current/members/{userId}` | Owner removes another member |
| `POST /api/households/current/members/transfer-ownership` | Owner transfers ownership to an existing member |
| `GET /api/comments?resourceType=MEAL_PLAN&resourceId={uuid}` · `POST /api/comments` | List or add household comments for a meal plan or shopping list resource |
| `DELETE /api/comments/{id}` | Comment author removes their own comment |
| `GET /api/shopping-items` · `POST /api/shopping-items` | List or add household shopping items |
| `PUT /api/shopping-items/{id}/assignment` | Assign to a household member, or send `{"userId": null}` to unassign |

The frontend exposes `ShoppingAssignment` for shopping-list rows. It renders the
current household members, supports explicit unassignment, disables itself while
the request is pending, restores the previous value on failure, and reports the
server validation message.

The frontend exposes the reusable `CommentThread` component for persisted meal-plan
and shopping-list resource IDs. It loads comments household-scoped, trims and
validates new comments, shows the author and timestamp, and only renders the remove
control for the current author. Meal-plan and shopping-list screens can mount it
once their resource views provide their stable UUIDs.
| `POST /api/households/current/invites` · `GET /api/households/current/invites` | Owners create one-time-display, time-limited invite codes and view active invite metadata |
| `DELETE /api/households/current/invites/{id}` | Owner revokes an active invite code |
| `GET /api/items?query=` | The household's items, optionally filtered by name, category, or location |
| `POST /api/items` | Add an item; `bestBy` is an optional `YYYY-MM-DD` date |
| `PUT /api/items/{id}` | Edit an item; send `{"item": {...}, "version": n}` with the version you loaded |
| `POST /api/items/{id}/consume` · `/restore` | Change stock by `{"amount": n}` |
| `POST /api/items/{id}/discard` | Throw food away: `{"amount": n, "reason": "expired", "cost": 2.5}`; reason is `expired`, `spoiled`, `leftovers`, or `other`, and `cost` (dollars) is optional |
| `POST /api/items/{id}/snooze` | Hide a dated item from the action queue until `{"until": "YYYY-MM-DD"}` |
| `DELETE /api/items/{id}` | Remove an item |
| `GET /api/activity?limit=50` | Household history, newest first |
| `GET /api/waste/goal?zone=` | The monthly waste goal and this month's progress (`null` when there is no goal) |
| `PUT /api/waste/goal?zone=` · `DELETE /api/waste/goal` | Set or change the goal with `{"monthlyLimit": 25}` (dollars) · remove it |
| `GET /api/waste/summary?from=&to=&category=&reason=&zone=` | Waste totals, breakdowns by month, category, and reason, and the matching discards; dates are inclusive `YYYY-MM-DD` in the IANA time zone `zone` (default UTC) |

How it fits together:

- **Login** uses a server-side session (an HttpOnly `JSESSIONID` cookie). Every
  `POST`, `PUT`, and `DELETE` must send the `XSRF-TOKEN` cookie's value in an
  `X-XSRF-TOKEN` header, or it is rejected with 403.
- **Household scoping:** every inventory request acts on the caller's own
  household, looked up from their membership. Another household's item ids
  return 404.
- **Concurrent edits:** items carry a `version`. An edit based on an older
  version returns 409 instead of overwriting someone else's change.
- **Invite codes:** owner-created household invites expire after 72 hours by
  default (up to 168 hours), can be revoked, and are stored as SHA-256 digests.
  The raw code is returned only in the creation response; it is not included in
  the active-invite list and cannot be recovered from the database.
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

## Waste analytics and goals (MMF 5)

- Discard any in-stock item from the inventory list as well as from the action queue,
  with an amount, a reason, and an optional estimated cost in dollars (rounded to the cent).
  A blank cost is saved as "not recorded" rather than $0.
- The Waste section totals the estimated cost and number of discards, and breaks them
  down by month, category, and reason, with a list of the matching discards.
- Filter by date range (inclusive, in local dates), category, and reason.
- Everything is calculated from the stored discard events (`src/waste.ts`); no totals are
  stored separately. Discards saved before costs existed still load.
- Set a monthly limit on the estimated cost of discarded food (zero means a zero-waste
  month). The goal shows this month's total against the limit, the days left, last
  month's total, and a status: On track, Close to the limit (from 80% of the limit),
  or Over the goal. Discards without a cost estimate are not counted and are noted.
  The goal always covers the whole current month; the filters do not change it.
- Export CSV downloads the filtered summary on screen (filter, totals, and the month,
  category, and reason breakdowns). Text a spreadsheet would treat as a formula is
  prefixed with an apostrophe.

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
expiry statuses, the action queue, waste recording and filtering, and the monthly goal
and CSV export (using a fixed or
simulated browser clock).
Vitest unit tests in `src/*.test.ts` cover the pure logic in `src/pantry.ts` and `src/waste.ts`
(quantity rounding, saved-data validation, ID generation, consume-amount
checks, expiry date math and triage, snoozing, discard and cost validation, queue grouping, waste filtering and totals, goal progress,
and CSV export); `npm run test:coverage` reports V8 coverage for those modules.

## Accounts

The normal app connects to the session-cookie API from backend PR #16. Run that
backend on port 8080 and Vite on port 5173; `/api` is proxied to the backend.
Register or sign in, then create a household if you do not have one. Signing out
unmounts the pantry. Cookies are sent only to the same origin, and mutations
obtain a fresh CSRF cookie before sending the matching header.

This change adds the account gate; inventory storage is connected separately.
For existing browser-local feature tests, the development-only
`VITE_LOCAL_DEMO=true` mode bypasses the gate. It is disabled in production builds.
Account browser tests use `?mode=account` and mock the API contract; they do not
replace backend integration tests.

### Shared inventory

The account view loads inventory and recent activity from the backend, and sends add/edit/consume/restore/remove operations to `/api/items`. Edits include the server version. A conflict preserves the draft and requires canceling and reopening the refreshed item; it never overwrites another member's changes automatically. Refresh inventory retrieves changes from other sessions. A 401 returns the user to sign-in. There is no automatic import of browser-local records.

Every feature of the local demo (expiry triage, the action queue, discards, waste analytics, the monthly goal, and CSV export) is now also available in the account pantry, backed by the API. The local demo remains for the browser-only feature tests. Browser integration tests mock the API contract; test against the running backend before releasing.

## Shopping lists (MMF 4)

A household shopping list is stored in PostgreSQL (`shopping_lists` and `shopping_lines`,
migration `V5`). Each line has an ingredient name, an exact quantity, and a unit. Lines
copied from a meal plan use the units in
[the meal-plan contract](docs/meal-plan-contract.md). A line the household adds by hand
may use any unit. The contract is accepted: reconciliation will copy
`MealPlan.ingredients()` onto the list, and a pantry unit it cannot convert is stored on
the line as `conversion_issue` rather than guessed. Creating a list from a plan, the
shopping screen, and applying a purchase are separate follow-up changes. There is no
shopping HTTP route yet.
### Shared expiry triage

Best-by dates and snoozes are stored on each item (`best_by` and `snoozed_until`,
migration `V6`), so the whole household sees the same action queue. Statuses are
still worked out in the browser from the viewer's local date with the same expiry
policy as the local demo (`triage` and `buildQueue` in `src/pantry.ts`); the server
only stores calendar dates, with no time zone. Snooze sends tomorrow's local date,
because only the browser knows the user's time zone. Changing an item's best-by
date clears its snooze; other edits keep it. Snoozing is recorded in the activity
history and, like any change, bumps the item's version.

### Shared discards

Discarding from the queue or the inventory sends the amount, a reason, and an
optional estimated cost to `POST /api/items/{id}/discard`. In one transaction the
server takes the amount out of stock (with the same rules and messages as consume),
adds an activity entry such as "Discarded 1 gal of Milk (Spoiled)", and stores a
structured row in `discard_events` (migration `V3`) with the item's name, unit, and
category copied as they were, so the record survives later edits or removal of the
item. A blank cost is stored as null ("not recorded"), not $0; costs are rounded to
the cent. The structured row is written by `DiscardRecorder`, which listens for the
inventory's `ItemDiscardedEvent` (the same Observer pattern as the activity log), so
the inventory code does not depend on the waste code.

### Shared waste analytics

The account pantry's Waste section shows the summary from `GET /api/waste/summary`,
so every household member sees the same totals. The server calculates it from the
discard records only (`WasteSummary`, with the same rules as `summarizeWaste` in
`src/waste.ts`): filters by an inclusive date range, category, and reason; totals the
estimated cost and counts discards without one; and breaks the results down by month,
category, and reason, most costly first. The browser sends its time zone, so a discard
made at 11 p.m. on Nov 30 in New York counts on Nov 30 even though it is Dec 1 in UTC.
The filters, totals, and tables are the same `WasteReport` component the local demo
uses. The summary reloads after every inventory change.

### Shared waste goal and CSV export

The monthly goal is stored per household (`waste_goals`, migration `V4`), so every
member sees the same goal. `GET /api/waste/goal` returns it with this month's
progress, calculated on the server from the discard records (`goalProgress` in
`WasteSummary`, with the same rules as `goalProgress` in `src/waste.ts`): the month
is the one containing today in the viewer's time zone, the status turns "close to
the limit" at 80% and "over" above it, and filters never apply. Setting, changing,
and removing the goal are recorded in the activity history ("Set the monthly waste
goal to $25.00"). A limit of $0 is a real goal: a zero-waste month. Export CSV
downloads the summary currently on screen, which comes from the server, using the
same `wasteCsv` format as the local demo.

### App Engine CI/CD

The workflow follows LocalLens's App Engine deployment approach: frontend and backend checks run first, then successful pushes to `main` deploy the combined application through a self-hosted runner's gcloud login. See [App Engine setup](docs/APP_ENGINE.md) for the required runner, GCP variables, database credentials, and verification steps. The default service name is `pantrypilot`; the project must be configured explicitly.

[Cloud Run deployment](deploy/README.md) is a separate manual path. CI does not run it.

## Meal planning UI (MMF 3)

The signed-in app now includes a Meal plans section. Users can enter five-day planning constraints, review generated proposals and validation failures, save valid proposals as household drafts, approve a draft explicitly, discard drafts with confirmation, and reload saved plans. Only approved plans are described as ready for shopping reconciliation.
