# API contract

Import [openapi.json](openapi.json) into an OpenAPI 3.0-compatible viewer or API client. It documents the 15 operations implemented by backend PR #16, including Actuator health and Spring Security logout. This is a checked-in contract, not a generated Swagger endpoint; update it whenever controllers, request records, or security configuration change.

## Authentication and browser use

Use the same origin for the frontend and API (the Vite development proxy forwards `/api` to port 8080). Call `GET /api/auth/csrf`, keep the `XSRF-TOKEN` cookie, and send its decoded value as `X-XSRF-TOKEN` on POST, PUT, and DELETE, including registration, login, and logout. The `JSESSIONID` cookie is HttpOnly and managed by the browser. Get a fresh CSRF cookie after authentication/logout; clients may fetch it before each mutation. Swagger viewers may not support setting browser cookies for cross-origin try-it-out requests; importing the specification alone does not establish a session.

Register with email, password, and displayName. Registration logs the user in. `/api/auth/me` has `household: null` until the user creates a household. Creating a household makes the caller its OWNER; an existing membership produces 409. There are no join, invitation, member removal, or role-update endpoints yet. The API derives household identity from the session; clients never supply a household ID to inventory endpoints.

## Request examples

Registration body:

```json
{"email":"member@example.com","password":"replace-this-password","displayName":"Member"}
```

Create a household with `POST /api/households`:

```json
{"name":"Home"}
```

Add an item with `POST /api/items`:

```json
{"name":"Rice","quantity":2.5,"unit":"kg","category":"Grains","location":"Shelf"}
```

Use the returned item's UUID in `POST /api/items/{id}/consume`:

```json
{"amount":0.5}
```

The returned quantity should be 2. A request for more than the remaining stock returns 400 and does not change stock. Restore uses the same amount body at `/restore`. Values allow at most 12 whole and 6 decimal digits. Both consumption and restoration require a positive amount; stored quantity can be zero.

An edit uses `PUT /api/items/{id}` with the version returned when editing began:

```json
{"item":{"name":"Brown rice","quantity":2,"unit":"kg","category":"Grains","location":"Shelf"},"version":1}
```

The example version is illustrative; use the actual server response. A 409 means another update won. Preserve the user's draft, GET the inventory again, and let the user reconcile. Do not automatically overwrite with a refreshed version. All successful stock operations also record activity transactionally. `GET /api/activity` defaults to the latest 50 events; `limit` is clamped to 1–200. Removing an item returns 204, so do not attempt to parse JSON from that response.

## Errors and limits

Controller validation errors use RFC 9457 problem details with `detail` and, for field validation, an `errors` map. Authentication/CSRF failures may have an empty or framework-generated body: check the status first. 401 means sign in again; 403 can mean missing CSRF or no household; 404 hides items from other households; 409 indicates a conflict. There is no inventory pagination or automatic live update stream. Activity is bounded by the limit parameter.

Expiry dates, expiry actions, discard costs, waste summaries/goals, invitations, and role administration are not part of this backend contract. Do not send those frontend-only properties expecting persistence.

## Validate

```sh
uvx --from openapi-spec-validator openapi-spec-validator docs/openapi.json
```

Also compare paths and fields against `backend/src/main/java/edu/gatech/cs3300/pantrypilot/` and run `cd backend && ./mvnw verify` with Java 21 and Docker available. Schema validation checks document structure, not whether a running server implements it.
