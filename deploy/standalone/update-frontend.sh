#!/usr/bin/env bash
set -Eeuo pipefail

if [[ "${EUID}" -ne 0 ]]; then
  if command -v sudo >/dev/null 2>&1; then
    exec sudo -E bash "$(readlink -f -- "${BASH_SOURCE[0]}")" "$@"
  fi
  echo "Run yak-ops-update-frontend as root or install sudo." >&2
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
LOCK_FILE="/run/lock/yak-ops-update.lock"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "Missing ${ENV_FILE}. Run the standalone installer first." >&2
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
HTTP_PROXY="$(read_env_value HTTP_PROXY)"
HTTPS_PROXY="$(read_env_value HTTPS_PROXY)"
NO_PROXY="$(read_env_value NO_PROXY)"

mkdir -p /run/lock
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

CONTAINER_ID="$(compose ps -q yak-ops 2>/dev/null || true)"
if [[ -z "${CONTAINER_ID}" ]]; then
  echo "Yak Ops application container is not running. Start it with yak-ops-start first." >&2
  exit 1
fi

CONTAINER_STATE="$(docker inspect --format '{{.State.Status}}' "${CONTAINER_ID}" 2>/dev/null || true)"
if [[ "${CONTAINER_STATE}" != "running" ]]; then
  echo "Yak Ops application container is not running (state: ${CONTAINER_STATE:-unknown})." >&2
  exit 1
fi

EXPECTED_WEB_DIR="$(readlink -f -- "${WEB_DIR}" 2>/dev/null || true)"
MOUNT_INFO="$(docker inspect --format '{{range .Mounts}}{{if eq .Destination "/opt/yak-ops/web"}}{{.Type}}|{{.Source}}|{{.RW}}{{end}}{{end}}' "${CONTAINER_ID}")"
IFS='|' read -r MOUNT_TYPE MOUNT_SOURCE MOUNT_WRITABLE <<< "${MOUNT_INFO}"
if [[ "${MOUNT_TYPE:-}" != "bind" \
    || "$(readlink -f -- "${MOUNT_SOURCE:-/nonexistent}" 2>/dev/null || true)" != "${EXPECTED_WEB_DIR}" \
    || "${MOUNT_WRITABLE:-true}" != "false" ]]; then
  echo "The running container does not use the persistent read-only frontend directory." >&2
  echo "Run 'yak-ops-update' once to apply the deployment-layout migration." >&2
  echo "That one-time full update recreates the container; subsequent frontend-only updates do not restart it." >&2
  exit 1
fi

UI_IMAGE="yak-ops-ui-builder:${NEW_COMMIT}"
TEMP_DIR="$(mktemp -d "${DEPLOY_DIR}/.frontend-update.XXXXXX")"
BUILD_DIR="${TEMP_DIR}/dist"
BUILD_CONTAINER=""
cleanup() {
  if [[ -n "${BUILD_CONTAINER}" ]]; then
    docker rm -f "${BUILD_CONTAINER}" >/dev/null 2>&1 || true
  fi
  docker image rm "${UI_IMAGE}" >/dev/null 2>&1 || true
  rm -rf -- "${TEMP_DIR}"
}
trap cleanup EXIT
mkdir -p "${BUILD_DIR}" "${WEB_DIR}" "${BACKUP_DIR}"

echo "[2/5] Building only the frontend with Node.js 22..."
if ! docker build \
    --target ui-builder \
    --tag "${UI_IMAGE}" \
    --file "${DEPLOY_DIR}/Dockerfile" \
    --build-arg "HTTP_PROXY=${HTTP_PROXY:-}" \
    --build-arg "HTTPS_PROXY=${HTTPS_PROXY:-}" \
    --build-arg "NO_PROXY=${NO_PROXY:-localhost,127.0.0.1,mysql}" \
    "${ROOT_DIR}"; then
  echo "Frontend build failed. The currently published frontend was not changed." >&2
  exit 1
fi

echo "[3/5] Validating frontend build artifacts..."
BUILD_CONTAINER="$(docker create "${UI_IMAGE}")"
docker cp "${BUILD_CONTAINER}:/workspace/yak-ops-ui/dist/." "${BUILD_DIR}/"
docker rm "${BUILD_CONTAINER}" >/dev/null
BUILD_CONTAINER=""

if [[ ! -s "${BUILD_DIR}/index.html" || ! -d "${BUILD_DIR}/assets" ]] \
    || ! find "${BUILD_DIR}/assets" -type f -print -quit | grep -q .; then
  echo "Frontend build output is incomplete. The currently published frontend was not changed." >&2
  exit 1
fi

PREVIOUS_VERSION="$(cat "${VERSION_FILE}" 2>/dev/null || echo unknown)"
echo "[4/5] Publishing static assets without restarting the application..."
bash "${DEPLOY_DIR}/publish-frontend.sh" \
  "${BUILD_DIR}" "${WEB_DIR}" "${BACKUP_DIR}" "${NEW_COMMIT}" publish

echo "[5/5] Checking the login page and its static assets..."
if ! bash "${DEPLOY_DIR}/check-frontend.sh" "${SERVER_PORT:-12345}"; then
  echo "Frontend verification failed. Restoring the previous index.html..." >&2
  bash "${DEPLOY_DIR}/publish-frontend.sh" \
    "${BUILD_DIR}" "${WEB_DIR}" "${BACKUP_DIR}" "${NEW_COMMIT}" rollback || true
  exit 1
fi

printf '%s\n' "${NEW_COMMIT}" > "${VERSION_FILE}"
echo
echo "Yak Ops frontend updated successfully."
echo "  Previous frontend: ${PREVIOUS_VERSION}"
echo "  Current frontend:  ${NEW_COMMIT}"
echo "  Backend:           NOT REBUILT"
echo "  Java process:      NOT RESTARTED"
echo "  URL:               http://SERVER_IP:${SERVER_PORT:-12345}/yak-ops/login"
\r'}"
  if [[ ${#value} -ge 2 && "${value:0:1}" == '"' && "${value: -1}" == '"' ]]; then
    value="${value:1:${#value}-2}"
  elif [[ ${#value} -ge 2 && "${value:0:1}" == "'" && "${value: -1}" == "'" ]]; then
    value="${value:1:${#value}-2}"
  fi
  printf '%s' "${value}"
}

SERVER_PORT="$(read_env_value SERVER_PORT)"
SERVER_PORT="${SERVER_PORT:-12345}"
HTTP_PROXY="$(read_env_value HTTP_PROXY)"
HTTPS_PROXY="$(read_env_value HTTPS_PROXY)"
NO_PROXY="$(read_env_value NO_PROXY)"

mkdir -p /run/lock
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

CONTAINER_ID="$(compose ps -q yak-ops 2>/dev/null || true)"
if [[ -z "${CONTAINER_ID}" ]]; then
  echo "Yak Ops application container is not running. Start it with yak-ops-start first." >&2
  exit 1
fi

CONTAINER_STATE="$(docker inspect --format '{{.State.Status}}' "${CONTAINER_ID}" 2>/dev/null || true)"
if [[ "${CONTAINER_STATE}" != "running" ]]; then
  echo "Yak Ops application container is not running (state: ${CONTAINER_STATE:-unknown})." >&2
  exit 1
fi

EXPECTED_WEB_DIR="$(readlink -f -- "${WEB_DIR}" 2>/dev/null || true)"
MOUNT_INFO="$(docker inspect --format '{{range .Mounts}}{{if eq .Destination "/opt/yak-ops/web"}}{{.Type}}|{{.Source}}|{{.RW}}{{end}}{{end}}' "${CONTAINER_ID}")"
IFS='|' read -r MOUNT_TYPE MOUNT_SOURCE MOUNT_WRITABLE <<< "${MOUNT_INFO}"
if [[ "${MOUNT_TYPE:-}" != "bind" \
    || "$(readlink -f -- "${MOUNT_SOURCE:-/nonexistent}" 2>/dev/null || true)" != "${EXPECTED_WEB_DIR}" \
    || "${MOUNT_WRITABLE:-true}" != "false" ]]; then
  echo "The running container does not use the persistent read-only frontend directory." >&2
  echo "Run 'yak-ops-update' once to apply the deployment-layout migration." >&2
  echo "That one-time full update recreates the container; subsequent frontend-only updates do not restart it." >&2
  exit 1
fi

UI_IMAGE="yak-ops-ui-builder:${NEW_COMMIT}"
TEMP_DIR="$(mktemp -d "${DEPLOY_DIR}/.frontend-update.XXXXXX")"
BUILD_DIR="${TEMP_DIR}/dist"
BUILD_CONTAINER=""
cleanup() {
  if [[ -n "${BUILD_CONTAINER}" ]]; then
    docker rm -f "${BUILD_CONTAINER}" >/dev/null 2>&1 || true
  fi
  docker image rm "${UI_IMAGE}" >/dev/null 2>&1 || true
  rm -rf -- "${TEMP_DIR}"
}
trap cleanup EXIT
mkdir -p "${BUILD_DIR}" "${WEB_DIR}" "${BACKUP_DIR}"

echo "[2/5] Building only the frontend with Node.js 22..."
if ! docker build \
    --target ui-builder \
    --tag "${UI_IMAGE}" \
    --file "${DEPLOY_DIR}/Dockerfile" \
    --build-arg "HTTP_PROXY=${HTTP_PROXY:-}" \
    --build-arg "HTTPS_PROXY=${HTTPS_PROXY:-}" \
    --build-arg "NO_PROXY=${NO_PROXY:-localhost,127.0.0.1,mysql}" \
    "${ROOT_DIR}"; then
  echo "Frontend build failed. The currently published frontend was not changed." >&2
  exit 1
fi

echo "[3/5] Validating frontend build artifacts..."
BUILD_CONTAINER="$(docker create "${UI_IMAGE}")"
docker cp "${BUILD_CONTAINER}:/workspace/yak-ops-ui/dist/." "${BUILD_DIR}/"
docker rm "${BUILD_CONTAINER}" >/dev/null
BUILD_CONTAINER=""

if [[ ! -s "${BUILD_DIR}/index.html" || ! -d "${BUILD_DIR}/assets" ]] \
    || ! find "${BUILD_DIR}/assets" -type f -print -quit | grep -q .; then
  echo "Frontend build output is incomplete. The currently published frontend was not changed." >&2
  exit 1
fi

PREVIOUS_VERSION="$(cat "${VERSION_FILE}" 2>/dev/null || echo unknown)"
echo "[4/5] Publishing static assets without restarting the application..."
bash "${DEPLOY_DIR}/publish-frontend.sh" \
  "${BUILD_DIR}" "${WEB_DIR}" "${BACKUP_DIR}" "${NEW_COMMIT}" publish

echo "[5/5] Checking the login page and its static assets..."
if ! bash "${DEPLOY_DIR}/check-frontend.sh" "${SERVER_PORT:-12345}"; then
  echo "Frontend verification failed. Restoring the previous index.html..." >&2
  bash "${DEPLOY_DIR}/publish-frontend.sh" \
    "${BUILD_DIR}" "${WEB_DIR}" "${BACKUP_DIR}" "${NEW_COMMIT}" rollback || true
  exit 1
fi

printf '%s\n' "${NEW_COMMIT}" > "${VERSION_FILE}"
echo
echo "Yak Ops frontend updated successfully."
echo "  Previous frontend: ${PREVIOUS_VERSION}"
echo "  Current frontend:  ${NEW_COMMIT}"
echo "  Backend:           NOT REBUILT"
echo "  Java process:      NOT RESTARTED"
echo "  URL:               http://SERVER_IP:${SERVER_PORT:-12345}/yak-ops/login"
