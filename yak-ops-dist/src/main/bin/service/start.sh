#!/usr/bin/env bash
set -Eeuo pipefail
BIN_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=service-env.sh
source "${BIN_DIR}/service-env.sh"
mkdir -p "${RUN_DIR}" "${LOG_BASE}" "$(dirname -- "${PID_FILE}")"
is_service_process() {
  local pid="$1" command_line
  command_line="$(ps -p "${pid}" -o args= 2>/dev/null || true)"
  [[ "${command_line}" == *"${SERVICE_MAIN_CLASS}"* ]]
}
if [[ -f "${PID_FILE}" ]]; then
  EXISTING_PID="$(cat "${PID_FILE}" 2>/dev/null || true)"
  if [[ "${EXISTING_PID}" =~ ^[0-9]+$ ]] && kill -0 "${EXISTING_PID}" 2>/dev/null && is_service_process "${EXISTING_PID}"; then
    echo "${SERVICE_NAME} is already running (PID ${EXISTING_PID})."; exit 0
  fi
  rm -f "${PID_FILE}"
fi
nohup "${BIN_DIR}/run.sh" >> "${CONSOLE_LOG}" 2>&1 </dev/null &
SERVER_PID=$!
printf '%s\n' "${SERVER_PID}" > "${PID_FILE}"
for _ in {1..10}; do
  if ! kill -0 "${SERVER_PID}" 2>/dev/null; then
    rm -f "${PID_FILE}"
    echo "${SERVICE_NAME} failed to stay running. Recent logs:" >&2
    tail -n 80 "${CONSOLE_LOG}" >&2 || true
    exit 1
  fi
  sleep 1
done
echo "${SERVICE_NAME} started (PID ${SERVER_PID})."
echo "Console log: ${CONSOLE_LOG}"
