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
STOP_TIMEOUT="${STOP_TIMEOUT:-30}"

if [[ ! -f "${PID_FILE}" ]]; then
  echo "Yak Ops StandaloneServer is not running (PID file not found)."
  exit 0
fi

SERVER_PID="$(cat "${PID_FILE}" 2>/dev/null || true)"
if [[ ! "${SERVER_PID}" =~ ^[0-9]+$ ]] || ! kill -0 "${SERVER_PID}" 2>/dev/null; then
  rm -f "${PID_FILE}"
  echo "Removed stale PID file; server is not running."
  exit 0
fi

PROCESS_ARGS="$(ps -p "${SERVER_PID}" -o args= 2>/dev/null || true)"
if [[ "${PROCESS_ARGS}" != *io.yak.ops.StandaloneServer* ]]; then
  rm -f "${PID_FILE}"
  echo "PID ${SERVER_PID} no longer belongs to Yak Ops; removed stale PID file."
  exit 0
fi

echo "Stopping Yak Ops StandaloneServer (PID ${SERVER_PID})..."
kill -TERM "${SERVER_PID}"

for ((second=0; second<STOP_TIMEOUT; second++)); do
  if ! kill -0 "${SERVER_PID}" 2>/dev/null; then
    rm -f "${PID_FILE}"
    echo "Yak Ops StandaloneServer stopped."
    exit 0
  fi
  sleep 1
done

echo "Server is still stopping after ${STOP_TIMEOUT}s. Check logs before forcing termination." >&2
exit 1
