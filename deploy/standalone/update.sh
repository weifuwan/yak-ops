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
FRONTEND_COMPOSE_FILE="${DEPLOY_DIR}/compose.frontend.yaml"
WEB_DIR="${DEPLOY_DIR}/data/web"
BACKUP_DIR="${DEPLOY_DIR}/data/frontend-backups"
VERSION_FILE="${DEPLOY_DIR}/data/frontend-version"
VERIFIED_VERSION_FILE="${DEPLOY_DIR}/data/frontend-verified-version"
LOCK_FILE="/run/lock/yak-ops-update.lock"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "Missing ${ENV_FILE}. Run deploy/standalone/install.sh first." >&2
  exit 1
fi

read_env_value() {
  local key="$1"
  local value
  value="$(awk -v key="$key" 'index($0, key "=") == 1 { value = substr($0, length(key) + 2) } END { print value }' "${ENV_FILE}")"
  if [[ ${#value} -ge 2 && "${value:0:1}" == '"' && "${value: -1}" == '"' ]]; then
    value="${value:1:${#value}-2}"
  elif [[ ${#value} -ge 2 && "${value:0:1}" == "'" && "${value: -1}" == "'" ]]; then
    value="${value:1:${#value}-2}"
  fi
  printf '%s' "${value}"
}

SERVER_PORT="$(read_env_value SERVER_PORT)"
SERVER_PORT="${SERVER_PORT:-12345}"
SERVER_BIND_ADDRESS="$(read_env_value SERVER_BIND_ADDRESS)"
SERVER_BIND_ADDRESS="${SERVER_BIND_ADDRESS:-0.0.0.0}"

mkdir -p /run/lock "${WEB_DIR}" "${BACKUP_DIR}"
if ! command -v flock >/dev/null 2>&1; then
  echo "The flock command is required (install util-linux)." >&2
  exit 1
fi
exec 9>"${LOCK_FILE}"
if ! flock -n 9; then
  echo "Another Yak Ops update is already running. Wait for it to finish." >&2
  exit 1
fi

if ! git -C "${ROOT_DIR}" diff --quiet || ! git -C "${ROOT_DIR}" diff --cached --quiet; then
  echo "The repository contains local tracked changes. Commit or revert them before updating." >&2
  exit 1
fi

OLD_COMMIT="$(git -C "${ROOT_DIR}" rev-parse --short HEAD)"
echo "[1/5] Fetching the latest yak-ops main branch..."
git -C "${ROOT_DIR}" fetch --prune origin main
git -C "${ROOT_DIR}" checkout main
git -C "${ROOT_DIR}" pull --ff-only origin main
NEW_COMMIT="$(git -C "${ROOT_DIR}" rev-parse --short=12 HEAD)"
source "${DEPLOY_DIR}/agent-common.sh"
deployment_bootstrap
deployment_tags
export YAK_OPS_IMAGE_TAG="${NEW_COMMIT}"
export YAK_OPS_ASSET_VERSION="${NEW_COMMIT}"

compose() {
  docker compose \
    --project-directory "${DEPLOY_DIR}" \
    --env-file "${ENV_FILE}" \
    -f "${COMPOSE_FILE}" \
    -f "${FRONTEND_COMPOSE_FILE}" "$@"
}

if ! docker compose version >/dev/null 2>&1; then
  echo "Docker Compose plugin is required." >&2
  exit 1
fi
compose config --quiet

PREVIOUS_TAG=""
PREVIOUS_CONTAINER="$(compose ps -a -q yak-ops 2>/dev/null || true)"
if [[ -n "${PREVIOUS_CONTAINER}" ]]; then
  PREVIOUS_IMAGE="$(docker inspect --format '{{.Config.Image}}' "${PREVIOUS_CONTAINER}" 2>/dev/null || true)"
  if [[ "${PREVIOUS_IMAGE}" == yak-ops-standalone:* ]]; then
    PREVIOUS_TAG="${PREVIOUS_IMAGE#yak-ops-standalone:}"
  fi
fi

# Pull and validate the gateway before changing any running services.
if ! docker image inspect nginx:1.28-alpine >/dev/null 2>&1; then
  compose pull gateway
fi
compose run --rm --no-deps gateway nginx -t

if [[ -n "${PREVIOUS_CONTAINER}" && "${PREVIOUS_TAG}" == "${NEW_COMMIT}" ]]; then
  docker image tag "$(docker inspect --format '{{.Image}}' "${PREVIOUS_CONTAINER}")" "yak-ops-standalone:rollback-${NEW_COMMIT}"
  PREVIOUS_TAG="rollback-${NEW_COMMIT}"
fi

echo "[2/5] Building image yak-ops-standalone:${NEW_COMMIT}..."
if ! compose build yak-ops; then
  echo "Docker image build failed. The currently running container was not replaced." >&2
  exit 1
fi

NEW_IMAGE="yak-ops-standalone:${NEW_COMMIT}"
TEMP_DIR="$(mktemp -d /tmp/yak-ops-frontend-deploy.XXXXXX)"
FRONTEND_CONTAINER=""
cleanup() {
  if [[ -n "${FRONTEND_CONTAINER}" ]]; then
    docker rm -f "${FRONTEND_CONTAINER}" >/dev/null 2>&1 || true
  fi
  rm -rf -- "${TEMP_DIR}"
}
trap cleanup EXIT

extract_image_frontend() {
  local image="$1"
  local destination="$2"
  local container_id

  mkdir -p "${destination}"
  container_id="$(docker create "${image}")"
  if ! docker cp "${container_id}:/opt/yak-ops/web/." "${destination}/"; then
    docker rm "${container_id}" >/dev/null 2>&1 || true
    return 1
  fi
  docker rm "${container_id}" >/dev/null
}

if [[ ! -s "${WEB_DIR}/index.html" ]]; then
  SEED_IMAGE="${NEW_IMAGE}"
  if [[ -n "${PREVIOUS_TAG}" ]] \
      && docker image inspect "yak-ops-standalone:${PREVIOUS_TAG}" >/dev/null 2>&1; then
    SEED_IMAGE="yak-ops-standalone:${PREVIOUS_TAG}"
  fi
  echo "[3/5] Initializing the persistent frontend directory from ${SEED_IMAGE}..."
  if ! extract_image_frontend "${SEED_IMAGE}" "${WEB_DIR}"; then
    echo "Unable to initialize ${WEB_DIR} from ${SEED_IMAGE}." >&2
    exit 1
  fi
fi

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

rollback_application() {
  if [[ -n "${PREVIOUS_TAG}" && "${PREVIOUS_TAG}" != "${NEW_COMMIT}" ]] \
      && docker image inspect "yak-ops-standalone:${PREVIOUS_TAG}" >/dev/null 2>&1; then
    echo "Rolling back the application image to ${PREVIOUS_TAG}..."
    export YAK_OPS_IMAGE_TAG="${PREVIOUS_TAG}"
    if ! compose up -d --no-build --no-deps --force-recreate yak-ops \
        || ! compose up -d --no-build --no-deps gateway \
        || ! wait_for_healthy; then
      echo "The previous application image was restored, but its health check did not pass." >&2
      compose logs --tail=120 yak-ops >&2 || true
    fi
  else
    echo "No previous application image is available for automatic rollback." >&2
  fi
}

echo "[4/5] Recreating the application and gateway (persistent data are retained)..."
if ! compose up -d --no-build mysql yak-ops \
    || ! compose up -d --no-build --no-deps --force-recreate gateway \
    || ! wait_for_healthy; then
  compose logs --tail=120 yak-ops gateway >&2 || true
  rollback_application
  exit 1
fi

echo "[5/5] Publishing and verifying the frontend..."
FRONTEND_SOURCE_DIR="${TEMP_DIR}/web"
FRONTEND_CONTAINER="$(docker create "${NEW_IMAGE}")"
mkdir -p "${FRONTEND_SOURCE_DIR}"
if ! docker cp "${FRONTEND_CONTAINER}:/opt/yak-ops/web/." "${FRONTEND_SOURCE_DIR}/"; then
  echo "Unable to extract frontend files from ${NEW_IMAGE}." >&2
  docker rm "${FRONTEND_CONTAINER}" >/dev/null 2>&1 || true
  FRONTEND_CONTAINER=""
  rollback_application
  exit 1
fi
docker rm "${FRONTEND_CONTAINER}" >/dev/null
FRONTEND_CONTAINER=""

if ! bash "${DEPLOY_DIR}/check-frontend.sh" "${SERVER_PORT:-12345}" "${FRONTEND_SOURCE_DIR}" "${NEW_COMMIT}" local "${SERVER_BIND_ADDRESS}"; then
  echo "The new image contains an invalid or incomplete frontend build." >&2
  rollback_application
  exit 1
fi

PREVIOUS_FRONTEND_VERSION="$(cat "${VERSION_FILE}" 2>/dev/null || echo unknown)"
if ! bash "${DEPLOY_DIR}/publish-frontend.sh" \
    "${FRONTEND_SOURCE_DIR}" "${WEB_DIR}" "${BACKUP_DIR}" "${NEW_COMMIT}" publish; then
  echo "Frontend publication failed. Restoring the previous frontend..." >&2
  bash "${DEPLOY_DIR}/publish-frontend.sh" \
    "${FRONTEND_SOURCE_DIR}" "${WEB_DIR}" "${BACKUP_DIR}" "${NEW_COMMIT}" rollback || true
  rollback_application
  exit 1
fi

MANIFEST_FILE="${BACKUP_DIR}/${NEW_COMMIT}/manifest.sha256"
if [[ ! -s "${MANIFEST_FILE}" ]]; then
  echo "Frontend release manifest was not generated: ${MANIFEST_FILE}" >&2
  bash "${DEPLOY_DIR}/publish-frontend.sh" \
    "${FRONTEND_SOURCE_DIR}" "${WEB_DIR}" "${BACKUP_DIR}" "${NEW_COMMIT}" rollback || true
  rollback_application
  exit 1
fi
FRONTEND_MANIFEST_SHA256="$(sha256sum "${MANIFEST_FILE}" | awk '{print $1}')"

if bash "${DEPLOY_DIR}/check-frontend.sh" "${SERVER_PORT:-12345}" "${WEB_DIR}" "${NEW_COMMIT}" http "${SERVER_BIND_ADDRESS}"; then
  printf '%s\n' "${NEW_COMMIT}" > "${VERIFIED_VERSION_FILE}"
  FRONTEND_VERIFICATION_STATUS="verified"
else
  FRONTEND_CHECK_STATUS=$?
  if [[ "${FRONTEND_CHECK_STATUS}" -eq 20 ]]; then
    echo "Frontend assets were published, but Gateway/backend verification is unavailable." >&2
    echo "Keeping the new application and frontend release; no rollback was performed for an upstream 5xx/connection failure." >&2
    compose logs --tail=100 gateway yak-ops >&2 || true
    FRONTEND_VERIFICATION_STATUS="pending"
  else
    echo "Frontend verification failed (check status ${FRONTEND_CHECK_STATUS}). Restoring the previous frontend and application..." >&2
    bash "${DEPLOY_DIR}/publish-frontend.sh" \
      "${FRONTEND_SOURCE_DIR}" "${WEB_DIR}" "${BACKUP_DIR}" "${NEW_COMMIT}" rollback || true
    rollback_application
    exit 1
  fi
fi

printf '%s\n' "${NEW_COMMIT}" > "${VERSION_FILE}"
printf '%s\n' "${NEW_COMMIT}" > "${BACKEND_VERSION}"

if [[ -f "${AGENT_ENABLED}" ]]; then
  if ! agent_deploy "${NEW_COMMIT}"; then
    echo "Java and frontend were updated, but Agent update failed; see Agent logs." >&2
    exit 1
  fi
else
  echo "Agent is disabled. Configure ${AGENT_CONFIG} and run yak-ops-agent-start to enable it."
fi
echo
echo "Yak Ops updated successfully."
echo "  Previous commit:          ${OLD_COMMIT}"
echo "  Current commit:           ${NEW_COMMIT}"
echo "  Previous frontend:        ${PREVIOUS_FRONTEND_VERSION}"
echo "  Current frontend:         ${NEW_COMMIT}"
echo "  Frontend verification:    ${FRONTEND_VERIFICATION_STATUS}"
echo "  Manifest SHA-256:         ${FRONTEND_MANIFEST_SHA256}"
echo "  Image:                    ${NEW_IMAGE}"
echo "  Frontend directory:       ${WEB_DIR}"
echo "  URL:                      http://SERVER_IP:${SERVER_PORT:-12345}/yak-ops/login"
echo
compose ps
agent_status_report
