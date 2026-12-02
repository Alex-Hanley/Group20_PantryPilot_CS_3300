# App Engine CI/CD

This follows the deployment pattern in [LocalLens](https://github.com/Alex-Hanley/Group20_LocalLens_CS_3300/blob/e588a027a500dc6997c5c37186d97115631fdc71/.github/workflows/ci.yml): test pull requests and main, retain test reports, then build an executable JAR and deploy main through the self-hosted runner's existing gcloud login. This is the App Engine alternative to the separate Cloud Run proposal.

Necessary PantryPilot differences:

- Keep the existing hosted `frontend` and `backend` checks; only deployment uses `self-hosted`. Deployment waits for both checks and never runs for pull requests.
- Use Java 21 and Node 22. The frontend is built and copied into the Spring JAR so the browser and API share one origin.
- Use `actions/upload-artifact@v4`; LocalLens's v3 is retired on GitHub.com.
- Use PostgreSQL through the Cloud SQL Java connector. PantryPilot's migrations cannot use LocalLens's temporary H2 database.
- Default to service `pantrypilot`, avoiding LocalLens's `default` service. The GCP project must be specified explicitly.
- Generate a temporary config with safely quoted secrets and remove it even when deployment fails.

## One-time setup

1. Create or select an App Engine application in the intended GCP project. A project's `default` service must already be deployed before deploying an additional service; an existing LocalLens project meets that condition. Do not change the target to `default` unless replacing that service is intended.
2. Enable App Engine, Cloud Build, and Cloud SQL Admin APIs. Provision a PostgreSQL Cloud SQL instance with public IP, a `pantrypilot` database, and its database user/password. Keep it in the application region where practical. The Java connector authenticates and encrypts the connection; no broad authorized-network entry is needed. This template uses public connector connectivity. Private-only instances need a VPC path and a corresponding connector configuration change.
3. Use an App Engine runtime service account with `roles/cloudsql.client` on the database project. The database user/password still control database access. The runtime identity is separate from the deployer's gcloud identity.
4. Register an online self-hosted GitHub Actions runner **for PantryPilot**. A repository-scoped LocalLens runner does not automatically serve this repository. Install the Google Cloud CLI; the workflow also recognizes LocalLens's `$HOME/Downloads/google-cloud-sdk/bin` location. Authenticate the runner's gcloud account and grant deployment/build permissions plus Service Account User on the runtime account. See Google's [deployment permissions](https://docs.cloud.google.com/appengine/docs/standard/roles) for the applicable roles and Cloud Build identity requirements.
5. Set the Actions variables and secrets below in PantryPilot. Keep passwords out of variable values and the repository. This matches LocalLens's generated environment-variable deployment pattern; anyone permitted to inspect App Engine version configuration may be able to read those deployed values.

| Kind | Name | Value |
| --- | --- | --- |
| Variable | `GCP_PROJECT_ID` | Explicit deployment project ID |
| Variable | `GAE_SERVICE` | Optional; defaults to `pantrypilot` |
| Variable | `GAE_SERVICE_ACCOUNT` | Runtime service account email |
| Variable | `CLOUD_SQL_INSTANCE` | `project:region:instance` connection name |
| Variable | `DATABASE_NAME` | Existing database, usually `pantrypilot` |
| Variable | `DATABASE_USERNAME` | Existing PostgreSQL user |
| Secret | `DATABASE_PASSWORD` | PostgreSQL user's password |
| Secret | `OPENAI_API_KEY` | Optional; existing meal-planning provider credential |

Missing required configuration fails before the deploy command. There is no fallback to the runner's current gcloud project or to a temporary database. `app.yaml` is the non-secret runtime template; use the renderer instead of deploying it by itself.

## What runs

PRs run the existing build/unit/browser checks plus deployment-config tests, and Maven verification with PostgreSQL Testcontainers. Reports remain available in Actions after a failure. A successful push to main then runs the deployment job on the self-hosted runner. It rebuilds the frontend and JAR, checks that the JAR contains the frontend index, and calls `gcloud app deploy` with the generated configuration and explicit project. Versions are named from the workflow run and attempt. Deployment promotes the new version, matching LocalLens's behavior. Deployments are serialized without cancellation in the middle of a rollout.

The disk-space health check targets `/tmp`, App Engine Standard’s writable filesystem; checking the read-only application directory otherwise reports DOWN even when the database is healthy.

After deployment, open the service URL shown by gcloud and confirm `/api/health` reports UP. Register, create a household, add and consume an item, reload, and sign out. Verify an item persists through a new deployment. Inventory is in Cloud SQL; sessions are currently in process memory, so restarts and deployments can require signing in again. The one-instance setting does not provide durable sessions. Flyway runs at startup; back up data and review migration compatibility before deploying or rolling back.

To roll back application code, route traffic to a previous App Engine version in the console. Database migrations are not automatically reversed. Stop unused versions when finished to avoid unnecessary charges.

## Local checks

```sh
node --test scripts/*.test.mjs
npm ci
npm run build
npm run test:unit
npx playwright install chromium
npm test
cd backend && bash ./mvnw -B verify
```

For a manual deployment, build the frontend, copy `dist/.` into `backend/src/main/resources/static/`, package the backend, and run the same renderer/deploy commands as the workflow with the documented environment values. Never commit or upload the generated secret-bearing config as a report.

References: [App Engine Java runtime](https://docs.cloud.google.com/appengine/docs/standard/java-gen2/runtime), [Cloud SQL from App Engine](https://docs.cloud.google.com/sql/docs/postgres/connect-app-engine-standard), [Cloud SQL JDBC connector](https://github.com/GoogleCloudPlatform/cloud-sql-jdbc-socket-factory/blob/main/docs/jdbc.md), [artifact v3 retirement](https://github.blog/changelog/2024-04-16-deprecation-notice-v3-of-the-artifact-actions/).
