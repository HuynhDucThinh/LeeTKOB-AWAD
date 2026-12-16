#!/usr/bin/env bash
set -euo pipefail

# One-command rollback for LeeTKOB
# Usage: ./scripts/rollback.sh [PREVIOUS_IMAGE_TAG] [RELEASE_TAG]

COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.prod.yml}"
ENV_FILE="${ENV_FILE:-.env}"

if [ ! -f "$ENV_FILE" ]; then
  echo "[rollback] Error: $ENV_FILE not found in $(pwd)" >&2
  exit 1
fi

TARGET_TAG="${1:-}"
if [ -z "$TARGET_TAG" ] && [ -f .prev_image_tag ]; then
  TARGET_TAG=$(tr -d '\r\n' < .prev_image_tag)
fi

if [ -z "$TARGET_TAG" ]; then
  echo "[rollback] Usage: $0 <IMAGE_TAG> [RELEASE_TAG]" >&2
  exit 1
fi

RELEASE_TAG="${2:-$(grep -E '^LEETKOB_VERSION_TAG=' "$ENV_FILE" | cut -d'=' -f2- | tr -d '\r' || echo 'rollback')}"
SHORT_SHA=$(printf '%s' "$TARGET_TAG" | cut -c1-7)
DEPLOY_TIME=$(date -u +"%Y-%m-%dT%H:%M:%S.000Z")

sed -i '/^IMAGE_TAG=/d; /^LEETKOB_VERSION_COMMIT=/d; /^LEETKOB_VERSION_TAG=/d; /^LEETKOB_VERSION_DEPLOYED_AT=/d' "$ENV_FILE"
{
  echo "IMAGE_TAG=${TARGET_TAG}"
  echo "LEETKOB_VERSION_COMMIT=${SHORT_SHA}"
  echo "LEETKOB_VERSION_TAG=${RELEASE_TAG}"
  echo "LEETKOB_VERSION_DEPLOYED_AT=${DEPLOY_TIME}"
} >> "$ENV_FILE"

IMAGE_REGISTRY=$(grep -E '^IMAGE_REGISTRY=' "$ENV_FILE" | cut -d'=' -f2- | tr -d '\r')
echo "[rollback] Pulling images for tag=${TARGET_TAG}..."
docker compose -f "$COMPOSE_FILE" pull
docker pull "${IMAGE_REGISTRY}/leetkob-sandbox:${TARGET_TAG}"

echo "[rollback] Recreating stack..."
docker compose -f "$COMPOSE_FILE" up -d --remove-orphans

echo "[rollback] Verifying /v1/version..."
CADDY_DOMAIN=$(grep -E '^CADDY_DOMAIN=' "$ENV_FILE" | cut -d'=' -f2- | tr -d '\r' || true)
CADDY_HOST=$(printf '%s' "$CADDY_DOMAIN" | sed 's|^https\?://||; s|/.*||')

for _ in $(seq 1 20); do
  if [ -z "$CADDY_HOST" ] || [ "$CADDY_HOST" = ":80" ]; then
    if curl -fsS http://127.0.0.1/v1/version; then
      echo ""
      echo "[rollback] Rollback to ${TARGET_TAG} verified."
      exit 0
    fi
  else
    if curl -fsSLk --resolve "${CADDY_HOST}:443:127.0.0.1" "https://${CADDY_HOST}/v1/version"; then
      echo ""
      echo "[rollback] Rollback to ${TARGET_TAG} verified over HTTPS."
      exit 0
    fi
  fi
  sleep 3
done

echo "[rollback] Error: health probe failed after rollback." >&2
docker compose -f "$COMPOSE_FILE" logs --tail=60 leetkob-gateway leetkob-api
exit 1
