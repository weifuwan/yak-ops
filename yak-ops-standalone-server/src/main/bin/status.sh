#!/usr/bin/env bash
set -Eeuo pipefail

BIN_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
STANDALONE_HOME="$(cd -- "${BIN_DIR}/.." && pwd)"
ENV_FILE="${STANDALONE_HOME}/conf/yak-ops_env.sh"

if [[ -f "${ENV_FILE}" ]]; then
  set -a
  # shellcheck source=/dev/null
  source "${ENV_FILE}"
  set +a
fi

PID_FILE="${PID_FILE:-${STANDALONE_HOME}/run/standalone-server.pid}"
if [[ ! -f "${PID_FILE}" ]]; then
  echo "Yak Ops StandaloneServer is not running."
  exit 1
fi

SERVER_PID="$(cat "${PID_FILE}" 2>/dev/null || true)"
if [[ ! "${SERVER_PID}" =~ ^[0-9]+$ ]] || ! kill -0 "${SERVER_PID}" 2>/dev/null; then
  echo "Yak Ops StandaloneServer is not running (stale PID file)."
  exit 1
fi

PROCESS_ARGS="$(ps -p "${SERVER_PID}" -o args= 2>/dev/null || true)"
if [[ "${PROCESS_ARGS}" != *io.yak.ops.StandaloneServer* ]]; then
  echo "PID ${SERVER_PID} does not belong to Yak Ops StandaloneServer."
  exit 1
fi

echo "Yak Ops StandaloneServer is running (PID ${SERVER_PID})."
SERVER_PORT="${SERVER_PORT:-12345}"
HEALTH_URL="${HEALTH_URL:-http://127.0.0.1:${SERVER_PORT}/yak-ops/actuator/health}"
if command -v curl >/dev/null 2>&1; then
  if curl --silent --show-error --fail --max-time 3 "${HEALTH_URL}"; then
    printf '\n'
  else
    echo "Process is alive, but the HTTP health endpoint is not ready: ${HEALTH_URL}"
  fi
else
  echo "curl is not installed; skipped HTTP health check."
fi
