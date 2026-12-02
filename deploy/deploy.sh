#!/usr/bin/env bash
set -euo pipefail
: "${PROJECT_ID:?Set PROJECT_ID}"
: "${REGION:?Set REGION}"
: "${IMAGE:?Set IMAGE to the tested Artifact Registry image digest}"
: "${SERVICE_ACCOUNT:?Set the Cloud Run runtime service account email}"
: "${NETWORK:?Set NETWORK}"
: "${SUBNET:?Set SUBNET in REGION}"
: "${DATABASE_URL:?Set the JDBC URL for the private Cloud SQL IP}"
: "${DATABASE_USERNAME:?Set DATABASE_USERNAME}"
: "${DB_PASSWORD_SECRET:?Set the Secret Manager secret name}"
: "${DB_PASSWORD_VERSION:?Set a numeric secret version}"
: "${OPENAI_KEY_SECRET:?Set the Secret Manager secret name for the OpenAI API key}"
: "${OPENAI_KEY_VERSION:?Set a numeric OpenAI secret version}"
[[ "$IMAGE" == *@sha256:* ]] || { echo 'IMAGE must use an immutable @sha256: digest.' >&2; exit 1; }
[[ "$DB_PASSWORD_VERSION" =~ ^[0-9]+$ ]] || { echo 'Use a numeric secret version.' >&2; exit 1; }
[[ "$OPENAI_KEY_VERSION" =~ ^[0-9]+$ ]] || { echo 'Use a numeric OpenAI secret version.' >&2; exit 1; }
# The alternate delimiter allows JDBC query parameters without shell evaluation.
gcloud run deploy pantrypilot \
  --project="$PROJECT_ID" --region="$REGION" --image="$IMAGE" \
  --service-account="$SERVICE_ACCOUNT" --port=8080 \
  --network="$NETWORK" --subnet="$SUBNET" --vpc-egress=private-ranges-only \
  --cpu=1 --memory=1Gi --concurrency=40 --min-instances=0 --max-instances=1 \
  --session-affinity --allow-unauthenticated \
  --set-env-vars="^|^DATABASE_URL=$DATABASE_URL|DATABASE_USERNAME=$DATABASE_USERNAME|SESSION_COOKIE_SECURE=true|SERVER_FORWARD_HEADERS_STRATEGY=framework" \
  --set-secrets="DATABASE_PASSWORD=$DB_PASSWORD_SECRET:$DB_PASSWORD_VERSION,OPENAI_API_KEY=$OPENAI_KEY_SECRET:$OPENAI_KEY_VERSION"
