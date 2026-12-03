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
VERIFIED_VERSION_FILE="${DEPLOY_DIR}/data/frontend-verified-version"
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
SERVER_BIND_ADDRESS="$(read_env_value SERVER_BIND_ADDRESS)"
SERVER_BIND_ADDRESS="${SERVER_BIND_ADDRESS:-0.0.0.0}"
HTTP_PROXY="$(read_env_value HTTP_PROXY)"
HTTPS_PROXY="$(read_env_value HTTPS_PROXY)"
NO_PROXY="$(read_env_value NO_PROXY)"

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

echo "[1/6] Fetching the latest yak-ops main branch..."
git -C "${ROOT_DIR}" fetch --prune origin main
git -C "${ROOT_DIR}" checkout main
git -C "${ROOT_DIR}" pull --ff-only origin main
source "${DEPLOY_DIR}/agent-common.sh"
deployment_bootstrap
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

# Resolve the gateway by Docker Compose labels instead of `compose ps -q`.
# The Compose table can show a running service even when the quiet service
# selector returns no ID on some Compose installations.
gateway_container_id() {
  local id
  id="$(docker ps -q \
    --filter "label=com.docker.compose.project=yak-ops" \
    --filter "label=com.docker.compose.service=gateway" \
    --filter "label=com.docker.compose.oneoff=False" \
    | head -n 1)"
  if [[ -z "${id}" ]]; then
    id="$(docker ps -aq \
      --filter "label=com.docker.compose.project=yak-ops" \
      --filter "label=com.docker.compose.service=gateway" \
      --filter "label=com.docker.compose.oneoff=False" \
      | head -n 1)"
  fi
  if [[ -z "${id}" ]]; then
    id="$(compose ps -a -q gateway 2>/dev/null | head -n 1 || true)"
  fi
  printf '%s' "${id}"
}

print_diagnostics() {
  echo "---- Yak Ops frontend update diagnostics ----" >&2
  compose ps >&2 || true
  docker inspect --format 'Application state={{.State.Status}} health={{if .State.Health}}{{.State.Health.Status}}{{else}}not-configured{{end}}' "${CONTAINER_ID}" >&2 2>/dev/null || true
  local gateway_id
  gateway_id="$(gateway_container_id)"
  if [[ -n "${gateway_id}" ]]; then
    docker inspect --format 'Gateway container={{.Name}} state={{.State.Status}} health={{if .State.Health}}{{.State.Health.Status}}{{else}}not-configured{{end}}' "${gateway_id}" >&2 2>/dev/null || true
  else
    echo "Gateway container lookup failed (Compose project/service labels were not found)." >&2
  fi
  compose logs --tail=100 gateway yak-ops >&2 || true
  echo "---------------------------------------------" >&2
}

wait_for_application_ready() {
  local timeout="${YAK_OPS_FRONTEND_HEALTH_TIMEOUT:-180}"
  local elapsed=0 health status state

  if [[ ! "${timeout}" =~ ^[0-9]+$ ]] || (( timeout < 1 )); then
    echo "Invalid YAK_OPS_FRONTEND_HEALTH_TIMEOUT='${timeout}'; using 180 seconds." >&2
    timeout=180
  fi

  echo "Waiting for Java application health (timeout: ${timeout}s)..."
  while (( elapsed < timeout )); do
    state="$(docker inspect --format '{{.State.Status}}' "${CONTAINER_ID}" 2>/dev/null || true)"
    health="$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}not-configured{{end}}' "${CONTAINER_ID}" 2>/dev/null || true)"

    if [[ "${state}" != "running" ]]; then
      echo "Application container entered state '${state:-unknown}'." >&2
      return 1
    fi

    status="$(docker exec "${CONTAINER_ID}" curl -sS -o /dev/null -w '%{http_code}' --max-time 5 \
      "http://127.0.0.1:${SERVER_PORT}/yak-ops/actuator/health" 2>/dev/null || true)"

    if [[ "${health}" == "healthy" && ( "${status}" == "200" || "${status}" == "401" ) ]]; then
      echo "Java application is healthy (HTTP ${status})."
      return 0
    fi

    if (( elapsed == 0 || elapsed % 15 == 0 )); then
      echo "[${elapsed}s] Java application state=${state}, health=${health}, HTTP=${status:-000}..."
    fi
    sleep 5
    elapsed=$((elapsed + 5))
  done

  echo "Java application did not become healthy within ${timeout}s." >&2
  return 1
}

wait_for_gateway_ready() {
  local timeout="${YAK_OPS_GATEWAY_HEALTH_TIMEOUT:-45}"
  local elapsed=0 gateway_id gateway_state gateway_health

  if [[ ! "${timeout}" =~ ^[0-9]+$ ]] || (( timeout < 1 )); then
    timeout=45
  fi

  gateway_id="$(gateway_container_id)"
  if [[ -z "${gateway_id}" ]]; then
    echo "Nginx gateway container could not be located by Docker Compose labels." >&2
    compose ps -a gateway >&2 || true
    return 1
  fi

  echo "Checking Nginx gateway directly inside its container (timeout: ${timeout}s)..."
  while (( elapsed < timeout )); do
    gateway_state="$(docker inspect --format '{{.State.Status}}' "${gateway_id}" 2>/dev/null || true)"
    gateway_health="$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}not-configured{{end}}' "${gateway_id}" 2>/dev/null || true)"

    if [[ "${gateway_state}" != "running" ]]; then
      echo "Nginx gateway entered state '${gateway_state:-unknown}' (health: ${gateway_health:-unknown})." >&2
      return 1
    fi

    # Use the exact endpoint configured by the Compose healthcheck. This avoids
    # depending on host port publishing or Compose's quiet service selector.
    if docker exec "${gateway_id}" wget -q -T 5 -O /dev/null http://127.0.0.1:8080/gateway-health >/dev/null 2>&1; then
      echo "Nginx gateway is healthy (container-local HTTP probe passed; Docker health: ${gateway_health})."
      return 0
    fi

    if [[ "${gateway_health}" == "unhealthy" ]]; then
      echo "Nginx gateway Docker health check is unhealthy and its local probe failed." >&2
      return 1
    fi

    if (( elapsed == 0 || elapsed % 15 == 0 )); then
      echo "[${elapsed}s] Nginx gateway state=${gateway_state}, health=${gateway_health}; local HTTP probe is not ready..."
    fi
    sleep 3
    elapsed=$((elapsed + 3))
  done

  echo "Nginx gateway local health endpoint did not respond within ${timeout}s (last Docker health: ${gateway_health:-unknown})." >&2
  return 1
}

echo "[2/6] Checking the existing Java application and Nginx gateway..."
if ! wait_for_application_ready || ! wait_for_gateway_ready; then
  print_diagnostics
  echo "Frontend files were not changed. Fix the existing application/gateway health first." >&2
  exit 1
fi

UI_IMAGE="yak-ops-ui-builder:${NEW_COMMIT}"
TEMP_DIR="$(mktemp -d /tmp/yak-ops-frontend-update.XXXXXX)"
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
mkdir -p "${BUILD_DIR}"

echo "[3/6] Building only the frontend with Node.js 22..."
if ! docker build \
    --target ui-builder \
    --tag "${UI_IMAGE}" \
    --file "${DEPLOY_DIR}/Dockerfile" \
    --build-arg "YAK_OPS_ASSET_VERSION=${NEW_COMMIT}" \
    --build-arg "HTTP_PROXY=${HTTP_PROXY:-}" \
    --build-arg "HTTPS_PROXY=${HTTPS_PROXY:-}" \
    --build-arg "NO_PROXY=${NO_PROXY:-localhost,127.0.0.1,mysql}" \
    "${ROOT_DIR}"; then
  echo "Frontend build failed. The currently published frontend was not changed." >&2
  exit 1
fi

echo "[4/6] Extracting and validating the versioned frontend build..."
BUILD_CONTAINER="$(docker create "${UI_IMAGE}")"
docker cp "${BUILD_CONTAINER}:/workspace/yak-ops-ui/dist/." "${BUILD_DIR}/"
docker rm "${BUILD_CONTAINER}" >/dev/null
BUILD_CONTAINER=""

if [[ ! -s "${BUILD_DIR}/index.html" || ! -d "${BUILD_DIR}/assets/${NEW_COMMIT}" ]] \
    || ! find "${BUILD_DIR}/assets/${NEW_COMMIT}" -type f -print -quit | grep -q .; then
  echo "Frontend build output is incomplete or missing assets/${NEW_COMMIT}. The published frontend was not changed." >&2
  exit 1
fi

if ! bash "${DEPLOY_DIR}/check-frontend.sh" "${SERVER_PORT}" "${BUILD_DIR}" "${NEW_COMMIT}" local "${SERVER_BIND_ADDRESS}"; then
  echo "Local frontend artifact validation failed. The published frontend was not changed." >&2
  exit 1
fi

PREVIOUS_VERSION="$(cat "${VERSION_FILE}" 2>/dev/null || echo unknown)"
echo "[5/6] Publishing versioned static assets without restarting the application..."
bash "${DEPLOY_DIR}/publish-frontend.sh" \
  "${BUILD_DIR}" "${WEB_DIR}" "${BACKUP_DIR}" "${NEW_COMMIT}" publish
MANIFEST_FILE="${BACKUP_DIR}/${NEW_COMMIT}/manifest.sha256"
if [[ ! -s "${MANIFEST_FILE}" ]]; then
  echo "Frontend release manifest was not generated: ${MANIFEST_FILE}" >&2
  bash "${DEPLOY_DIR}/publish-frontend.sh" \
    "${BUILD_DIR}" "${WEB_DIR}" "${BACKUP_DIR}" "${NEW_COMMIT}" rollback || true
  exit 1
fi
MANIFEST_SHA256="$(sha256sum "${MANIFEST_FILE}" | awk '{print $1}')"

echo "[6/6] Checking the login page and its static assets through the gateway..."
if bash "${DEPLOY_DIR}/check-frontend.sh" "${SERVER_PORT}" "${WEB_DIR}" "${NEW_COMMIT}" http "${SERVER_BIND_ADDRESS}"; then
  printf '%s\n' "${NEW_COMMIT}" > "${VERSION_FILE}"
  printf '%s\n' "${NEW_COMMIT}" > "${VERIFIED_VERSION_FILE}"
  echo
  echo "Yak Ops frontend updated and verified successfully."
  echo "  Previous frontend: ${PREVIOUS_VERSION}"
  echo "  Current frontend:  ${NEW_COMMIT}"
  echo "  Verified frontend: ${NEW_COMMIT}"
  echo "  Manifest SHA-256:  ${MANIFEST_SHA256}"
  echo "  Backend:           NOT REBUILT"
  echo "  Java process:      NOT RESTARTED"
  echo "  URL:               http://SERVER_IP:${SERVER_PORT}/yak-ops/login"
  exit 0
else
  CHECK_STATUS=$?
fi

if [[ "${CHECK_STATUS}" -eq 20 ]]; then
  printf '%s\n' "${NEW_COMMIT}" > "${VERSION_FILE}"
  echo "Frontend release ${NEW_COMMIT} was published, but gateway/backend verification is unavailable." >&2
  echo "Keeping the new index.html and versioned assets; no frontend rollback was performed." >&2
  echo "Published version: $(cat "${VERSION_FILE}")" >&2
  echo "Manifest SHA-256: ${MANIFEST_SHA256}" >&2
  echo "Last verified version: $(cat "${VERIFIED_VERSION_FILE}" 2>/dev/null || echo unknown)" >&2
  print_diagnostics
  echo "After the gateway/Java service is healthy, rerun yak-ops-update-frontend to verify the release." >&2
  exit 2
fi

echo "Frontend HTTP verification failed (check status ${CHECK_STATUS}). Restoring the previous index.html..." >&2
bash "${DEPLOY_DIR}/publish-frontend.sh" \
  "${BUILD_DIR}" "${WEB_DIR}" "${BACKUP_DIR}" "${NEW_COMMIT}" rollback || true
print_diagnostics
exit 1
