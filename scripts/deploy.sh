#!/usr/bin/env bash
set -euo pipefail

# One-command production deploy for LeeTKOB
# Usage: ./scripts/deploy.sh [IMAGE_TAG] [RELEASE_TAG]

COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.prod.yml}"
ENV_FILE="${ENV_FILE:-.env}"

if [ ! -f "$ENV_FILE" ]; then
  echo "[deploy] Error: $ENV_FILE not found in $(pwd)" >&2
  exit 1
fi

CURRENT_TAG=$(grep -E '^IMAGE_TAG=' "$ENV_FILE" | cut -d'=' -f2- | tr -d '\r' || true)
IMAGE_TAG="${1:-${IMAGE_TAG:-${CURRENT_TAG:-latest}}}"
RELEASE_TAG="${2:-${RELEASE_TAG:-pa5}}"
SHORT_SHA=$(printf '%s' "$IMAGE_TAG" | cut -c1-7)
DEPLOY_TIME=$(date -u +"%Y-%m-%dT%H:%M:%S.000Z")

if [ -n "$CURRENT_TAG" ] && [ "$CURRENT_TAG" != "$IMAGE_TAG" ]; then
  printf '%s\n' "$CURRENT_TAG" > .prev_image_tag
fi

sed -i '/^IMAGE_TAG=/d; /^LEETKOB_VERSION_COMMIT=/d; /^LEETKOB_VERSION_TAG=/d; /^LEETKOB_VERSION_DEPLOYED_AT=/d' "$ENV_FILE"
{
  echo "IMAGE_TAG=${IMAGE_TAG}"
  echo "LEETKOB_VERSION_COMMIT=${SHORT_SHA}"
  echo "LEETKOB_VERSION_TAG=${RELEASE_TAG}"
  echo "LEETKOB_VERSION_DEPLOYED_AT=${DEPLOY_TIME}"
} >> "$ENV_FILE"

IMAGE_REGISTRY=$(grep -E '^IMAGE_REGISTRY=' "$ENV_FILE" | cut -d'=' -f2- | tr -d '\r')
echo "[deploy] Pulling images for tag=${IMAGE_TAG}..."
docker compose -f "$COMPOSE_FILE" pull
docker pull "${IMAGE_REGISTRY}/leetkob-sandbox:${IMAGE_TAG}"

echo "[deploy] Starting stack..."
docker compose -f "$COMPOSE_FILE" up -d --remove-orphans

if docker ps --format '{{.Names}}' | grep -qx 'leetkob-gateway'; then
  docker exec leetkob-gateway caddy validate --config /etc/caddy/Caddyfile
  docker exec leetkob-gateway caddy reload --config /etc/caddy/Caddyfile
fi

echo "[deploy] Probing /v1/version..."
CADDY_DOMAIN=$(grep -E '^CADDY_DOMAIN=' "$ENV_FILE" | cut -d'=' -f2- | tr -d '\r' || true)
CADDY_HOST=$(printf '%s' "$CADDY_DOMAIN" | sed 's|^https\?://||; s|/.*||')

for _ in $(seq 1 20); do
  if [ -z "$CADDY_HOST" ] || [ "$CADDY_HOST" = ":80" ]; then
    if curl -fsS http://127.0.0.1/v1/version; then
      echo ""
      echo "[deploy] Health probe PASSED."
      exit 0
    fi
  else
    if curl -fsSLk --resolve "${CADDY_HOST}:443:127.0.0.1" "https://${CADDY_HOST}/v1/version"; then
      echo ""
      echo "[deploy] HTTPS health probe PASSED."
      exit 0
    fi
  fi
  sleep 3
done

echo "[deploy] Error: health probe failed." >&2
docker compose -f "$COMPOSE_FILE" logs --tail=60 leetkob-gateway leetkob-api
exit 1
