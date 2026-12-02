#!/usr/bin/env bash
set -Eeuo pipefail

if [[ "${EUID}" -ne 0 ]]; then
  if command -v sudo >/dev/null 2>&1; then
    exec sudo -E bash "$(readlink -f -- "${BASH_SOURCE[0]}")" "$@"
  fi
  echo "Run yak-ops-update as root or install sudo." >&2
  exit 1
fi

SCRIPT_PATH="$(readlink -f -- "${BASH_SOURCE[0]}")"
DEPLOY_DIR="$(cd -- "$(dirname -- "${SCRIPT_PATH}")" && pwd)"
ROOT_DIR="$(cd -- "${DEPLOY_DIR}/../.." && pwd)"
ENV_FILE="${DEPLOY_DIR}/.env"
COMPOSE_FILE="${DEPLOY_DIR}/compose.yaml"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "Missing ${ENV_FILE}. Run deploy/standalone/install.sh first." >&2
  exit 1
fi

if ! git -C "${ROOT_DIR}" diff --quiet || ! git -C "${ROOT_DIR}" diff --cached --quiet; then
  echo "The repository contains local tracked changes. Commit or revert them before updating." >&2
  exit 1
fi

OLD_COMMIT="$(git -C "${ROOT_DIR}" rev-parse --short HEAD)"
echo "[1/4] Fetching the latest yak-ops main branch..."
git -C "${ROOT_DIR}" fetch --prune origin main
git -C "${ROOT_DIR}" checkout main
git -C "${ROOT_DIR}" pull --ff-only origin main
NEW_COMMIT="$(git -C "${ROOT_DIR}" rev-parse --short=12 HEAD)"
export YAK_OPS_IMAGE_TAG="${NEW_COMMIT}"

compose() {
  docker compose \
    --project-directory "${DEPLOY_DIR}" \
    --env-file "${ENV_FILE}" \
    -f "${COMPOSE_FILE}" "$@"
}

if ! docker compose version >/dev/null 2>&1; then
  echo "Docker Compose plugin is required." >&2
  exit 1
fi

compose config --quiet

PREVIOUS_TAG=""
PREVIOUS_CONTAINER="$(compose ps -q yak-ops 2>/dev/null || true)"
if [[ -n "${PREVIOUS_CONTAINER}" ]]; then
  PREVIOUS_IMAGE="$(docker inspect --format '{{.Config.Image}}' "${PREVIOUS_CONTAINER}" 2>/dev/null || true)"
  if [[ "${PREVIOUS_IMAGE}" == yak-ops-standalone:* ]]; then
    PREVIOUS_TAG="${PREVIOUS_IMAGE#yak-ops-standalone:}"
  fi
fi

echo "[2/4] Building image yak-ops-standalone:${NEW_COMMIT} (reuse locally cached base images)..."
if ! compose build yak-ops; then
  echo "Docker image build failed. The currently running container was not replaced." >&2
  exit 1
fi

echo "[3/4] Recreating the application container (database and data volumes are retained)..."
compose up -d --no-build --remove-orphans

wait_for_healthy() {
  local timeout_seconds="${YAK_OPS_HEALTH_TIMEOUT:-300}"
  local elapsed=0
  local container_id=""
  local health=""

  while (( elapsed < timeout_seconds )); do
    container_id="$(compose ps -q yak-ops 2>/dev/null || true)"
    if [[ -n "${container_id}" ]]; then
      health="$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "${container_id}" 2>/dev/null || true)"
      case "${health}" in
        healthy) return 0 ;;
        unhealthy|exited|dead)
          echo "Application container entered state: ${health}" >&2
          return 1
          ;;
      esac
    fi
    sleep 5
    elapsed=$((elapsed + 5))
  done

  echo "Application did not become healthy within ${timeout_seconds}s." >&2
  return 1
}

echo "[4/4] Waiting for the application health check..."
if ! wait_for_healthy; then
  compose logs --tail=120 yak-ops >&2 || true
  if [[ -n "${PREVIOUS_TAG}" && "${PREVIOUS_TAG}" != "${NEW_COMMIT}" ]] \
      && docker image inspect "yak-ops-standalone:${PREVIOUS_TAG}" >/dev/null 2>&1; then
    echo "Rolling back the application image to ${PREVIOUS_TAG}..."
    export YAK_OPS_IMAGE_TAG="${PREVIOUS_TAG}"
    compose up -d --no-build --force-recreate yak-ops
  else
    echo "No previous application image is available for automatic rollback." >&2
  fi
  exit 1
fi

echo
echo "Yak Ops updated successfully."
echo "  Previous commit: ${OLD_COMMIT}"
echo "  Current commit:  ${NEW_COMMIT}"
echo "  Image:           yak-ops-standalone:${NEW_COMMIT}"
echo "  URL:             http://SERVER_IP:${SERVER_PORT:-12345}/yak-ops/login"
echo
compose ps
