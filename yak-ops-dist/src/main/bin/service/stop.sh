#!/usr/bin/env bash
set -Eeuo pipefail
BIN_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=service-env.sh
source "${BIN_DIR}/service-env.sh"
STOP_TIMEOUT="${STOP_TIMEOUT:-45}"
if [[ ! -f "${PID_FILE}" ]]; then echo "${SERVICE_NAME} is not running (PID file not found)."; exit 0; fi
SERVER_PID="$(cat "${PID_FILE}" 2>/dev/null || true)"
if [[ ! "${SERVER_PID}" =~ ^[0-9]+$ ]] || ! kill -0 "${SERVER_PID}" 2>/dev/null; then
  rm -f "${PID_FILE}"; echo "Removed stale PID file; ${SERVICE_NAME} is not running."; exit 0
fi
PROCESS_ARGS="$(ps -p "${SERVER_PID}" -o args= 2>/dev/null || true)"
if [[ "${PROCESS_ARGS}" != *"${SERVICE_MAIN_CLASS}"* ]]; then
  rm -f "${PID_FILE}"; echo "PID ${SERVER_PID} no longer belongs to ${SERVICE_NAME}; removed stale PID file."; exit 0
fi
echo "Stopping ${SERVICE_NAME} (PID ${SERVER_PID})..."
kill -TERM "${SERVER_PID}"
for ((second=0; second<STOP_TIMEOUT; second++)); do
  if ! kill -0 "${SERVER_PID}" 2>/dev/null; then rm -f "${PID_FILE}"; echo "${SERVICE_NAME} stopped."; exit 0; fi
  sleep 1
done
echo "${SERVICE_NAME} is still stopping after ${STOP_TIMEOUT}s. Check logs before forcing termination." >&2
exit 1
