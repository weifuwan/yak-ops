#!/usr/bin/env bash
set -Eeuo pipefail
BIN_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=service-env.sh
source "${BIN_DIR}/service-env.sh"
if [[ ! -f "${PID_FILE}" ]]; then echo "${SERVICE_NAME} is not running."; exit 1; fi
SERVER_PID="$(cat "${PID_FILE}" 2>/dev/null || true)"
if [[ ! "${SERVER_PID}" =~ ^[0-9]+$ ]] || ! kill -0 "${SERVER_PID}" 2>/dev/null; then echo "${SERVICE_NAME} is not running (stale PID file)."; exit 1; fi
PROCESS_ARGS="$(ps -p "${SERVER_PID}" -o args= 2>/dev/null || true)"
if [[ "${PROCESS_ARGS}" != *"${SERVICE_MAIN_CLASS}"* ]]; then echo "PID ${SERVER_PID} does not belong to ${SERVICE_NAME}."; exit 1; fi
echo "${SERVICE_NAME} is running (PID ${SERVER_PID})."
if command -v curl >/dev/null 2>&1; then
  if curl --silent --show-error --fail --max-time 3 "${HEALTH_URL}"; then printf '\n'
  else echo "Process is alive, but the health endpoint is not ready: ${HEALTH_URL}" >&2; exit 1; fi
else echo "curl is not installed; skipped HTTP health check."; fi
