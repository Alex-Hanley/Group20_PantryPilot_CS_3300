# Cloud Run deployment

This packages the Vite frontend and Spring backend into one container, so cookies and `/api` requests stay on the same origin. It is a manual alternative to the App Engine deploy that CI runs from `main`. No resources are created by this documentation or by CI.

## Provision once

Use a dedicated GCP project with billing enabled. Enable Cloud Run, Cloud Build, Artifact Registry, Cloud SQL Admin, Compute Engine, Service Networking, and Secret Manager APIs. In the selected region provision:

- An Artifact Registry Docker repository named `pantrypilot`.
- A VPC and subnet for Cloud Run Direct VPC egress, with private services access configured for Cloud SQL.
- A PostgreSQL 17 Cloud SQL instance with private IP on that VPC, a `pantrypilot` database, and a dedicated database user. Enable backups before storing real team data. Flyway manages the application's schema; do not manually create its tables.
- A Secret Manager secret holding only the database password, with a numbered version.
- A Secret Manager secret holding only the OpenAI API key, with a numbered version. Meal planning returns 503 when `OPENAI_API_KEY` is empty.
- A runtime service account granted Secret Manager Secret Accessor on both of those secrets. Configure the Cloud Run service agent's network access for Direct VPC, including Compute Network User on the subnet where required (especially Shared VPC). Permit TCP 5432 from the subnet to Cloud SQL.

The deployer needs Cloud Run deployment permissions and Service Account User on the runtime identity. The Cloud Build identity needs Artifact Registry Writer and Logs Writer; the invoking user needs permission to submit builds. Database authentication here uses the PostgreSQL user/password over private networking, not IAM database authentication or the Cloud SQL Java connector. Use `sslmode=require` in the JDBC URL and configure Cloud SQL to require encrypted connections. This encrypts traffic but does not verify the server identity; use `verify-full` with a trusted CA and matching hostname if that is required by the deployment policy.

## Build and deploy

Run from the repository root after tests pass. Replace project/region values and use a unique tag (for example, the reviewed commit SHA):

```sh
gcloud builds submit --project=YOUR_PROJECT --config=deploy/cloudbuild.yaml \
  --substitutions=_REGION=us-central1,_REPOSITORY=pantrypilot,_TAG=YOUR_COMMIT .
```

Resolve the resulting image tag to its digest in Artifact Registry. Export `PROJECT_ID`, `REGION`, `IMAGE` (the full `.../pantrypilot@sha256:...` reference), `SERVICE_ACCOUNT`, `NETWORK`, `SUBNET`, `DATABASE_USERNAME`, `DB_PASSWORD_SECRET`, `DB_PASSWORD_VERSION`, `OPENAI_KEY_SECRET`, and `OPENAI_KEY_VERSION`. Set `DATABASE_URL` to `jdbc:postgresql://PRIVATE_IP:5432/pantrypilot?sslmode=require`. Do not put the password or the API key in the URL or commit secrets. Then run:

```sh
./deploy/deploy.sh
```

The service is publicly reachable for the browser; the application still requires login for protected API routes. Secure cookies require HTTPS. The container runs as a non-root UID and listens on 8080, matching the explicit Cloud Run port. No local demo environment flag is included in the image.

## Verify and operate

Check `/api/health` returns UP and the root serves the frontend. In a browser register, create a household, add an item, consume a decimal quantity, reload, and sign out. Confirm the cookie is Secure/HttpOnly, mutations reject missing CSRF headers, and another account cannot read the household inventory. Inspect Cloud Run logs for database/migration errors without logging passwords or session tokens.

Sessions currently live in server memory. This demo configuration caps the service at one instance and enables affinity; deployments, scale-to-zero, restarts, and temporary revision overlap can still log users out. It is not a durable multi-instance session solution. Add shared session storage before increasing the instance limit. Database inventory survives restarts. Keep the connection-pool size and any future instance limits within the Cloud SQL connection budget.

For rollback, route traffic to a previously tested Cloud Run revision. Flyway migrations are not rolled back automatically: assess compatibility before switching revisions and restore a database backup only through a separately reviewed recovery procedure. Rotate the password by publishing a new secret version and redeploying with that version. Delete unused services/resources when the class deployment is finished; Cloud SQL continues accruing charges even when Cloud Run scales to zero.

References: [Cloud Run PostgreSQL connections](https://docs.cloud.google.com/sql/docs/postgres/connect-run), [Direct VPC egress](https://docs.cloud.google.com/run/docs/configuring/vpc-direct-vpc), [Cloud Run configuration](https://docs.cloud.google.com/run/docs/configuring).
