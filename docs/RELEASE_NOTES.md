# PantryPilot v2.0 Release Notes

Release date: December 2, 2026. Scope: the feature implementation on `main` at `92ae95a`, plus the final delivery documentation. The published `v2.0` tag identifies the exact final commit. This is the Project 2 customer delivery; the live application can advance beyond this tag after later merges.

## New features and MMF status

| MMF | Status | Delivered behavior | Remaining scope or limitation |
| --- | --- | --- | --- |
| 1 — Trusted pantry inventory | Complete | Add, edit, search, remove, consume decimal quantities, restore stock, and view activity. PostgreSQL persistence, household isolation, exact server-side decimals, and version-conflict handling. | Shared changes require refresh; no automatic import of old browser-local data. |
| 2 — Expiry triage and action queue | Complete | Best-by dates, Expired/Use now/Use soon/Stable statuses, an urgency queue, consume/snooze/discard actions, and shared persistence. | Dates use the viewer's local calendar; thresholds are fixed by the implemented policy. |
| 3 — Constraint-safe weekly meal plan | Complete for the implemented five-day scope | Enter servings, meal types, preparation limits, exclusions and cuisine preferences; generate proposals; review validator failures; save drafts; explicitly approve/discard; reload saved plans. | Exactly five days, not seven. Generation requires a configured external provider and available quota. Cuisine is a preference, not a hard validator. Approved plans are not automatically reconciled into shopping lists. |
| 4 — Shopping-list reconciliation | Partial | Household-scoped shopping-list/line persistence, validation, a plan ingredient contract, and submission-ID bookkeeping. A separate shopping-item API supports creation and member assignment. | No integrated shopping screen, approved-plan-to-list reconciliation, pantry subtraction/unit conversion workflow, or purchase-to-pantry application. The separate assignment API does not complete reconciliation. |
| 5 — Waste analytics and monthly goals | Complete | Structured discard records with optional costs, date/category/reason filters, breakdowns, monthly goals and progress, and CSV export. Shared PostgreSQL-backed data. | Cost totals are estimates; entries without costs are identified and excluded from monetary totals. |
| 6 — Shared household collaboration | Partial | Accounts, invitation codes, redemption, member removal, ownership transfer, household isolation, shared inventory/activity, comment APIs and assignment APIs. | `CommentThread` and `ShoppingAssignment` exist as reusable controls but are not mounted in the released application screens. End-to-end comments and shopping assignments are therefore not available through the normal UI. |

Additional delivery work includes Docker/Compose packaging, a live App Engine deployment with Cloud SQL, automated CI/CD, and customer installation documentation.

## Fixes since the inventory starter milestone

- Added an ID-generation fallback for browsers without `crypto.randomUUID`.
- Normalized quantities after Restore and prevented stock actions while edits are open.
- Added custom consumption validation for zero, negative, nonnumeric, and over-stock amounts.
- Replaced the account pantry's browser-only persistence with household-scoped APIs and PostgreSQL.
- Preserved edit drafts on version conflicts rather than silently overwriting concurrent changes.
- Corrected App Engine disk-space health monitoring to check writable `/tmp` rather than the read-only application filesystem.
- Renumbered conflicting database migrations as household and meal-plan branches were integrated.
- Added regression coverage for household isolation, authorization, and the meal-plan workflow.

## Known bugs, defects, and missing functionality

1. **Shopping workflow remains incomplete (MMF 4).** Persistence and assignment endpoints do not constitute a customer-accessible shopping/reconciliation workflow. Purchasing does not update the pantry.
2. **Comments and assignments lack screen integration (MMF 6).** Do not use the presentation's comment/assignment demonstration or extra-credit claims as proof of an integrated workflow.
3. **Local-demo decimal defect D-4 remains recorded.** The expected-failure unit test documents `2.3 - 2.2` producing a floating-point tail in `roundQuantity`. The account API uses PostgreSQL/Java exact decimals and is a separate implementation.
4. **Sessions are held in server memory.** Deployments, restarts, or instance replacement may sign users out. This does not delete database inventory. Shared session storage is not implemented.
5. **Updates are not pushed in real time.** Refresh to see another household member's changes. A stale edit can produce a conflict and must be reconciled.
6. **Meal generation depends on the external service.** Missing credentials, quota exhaustion, timeouts, or invalid proposals can prevent generation. The ordinary pantry features remain usable. Automated provider tests do not establish that a particular key has current quota.
7. **The supplied slides and historical testing report describe earlier plans/counts.** This release's code, status table, and current verification evidence take precedence. The presentation is supporting material, not evidence that all extra-credit functionality is complete.

## Verification

See the [Project 2 Report](https://alex-hanley.github.io/Group20_PantryPilot_CS_3300/) for the checked release baseline and test evidence. Build/type checks, browser tests, unit tests, and PostgreSQL-backed backend tests have different scopes: mocked browser responses are not a live provider or GCP test. The expected-failure test above is explicitly retained rather than counted as a fixed defect.

## Upgrade and data

Back up PostgreSQL before updating. Flyway applies migrations on application startup; do not edit already-applied migration files. Rolling back application code does not reverse schema changes. Browser-demo records are not imported into a household automatically. Keep the named Docker volume to preserve local data; `docker compose down -v` deletes it.
