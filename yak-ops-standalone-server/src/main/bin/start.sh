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

LOG_BASE="${LOG_BASE:-logs}"
if [[ "${LOG_BASE}" != /* ]]; then
  LOG_BASE="${STANDALONE_HOME}/${LOG_BASE}"
fi
RUN_DIR="${STANDALONE_HOME}/run"
PID_FILE="${PID_FILE:-${RUN_DIR}/standalone-server.pid}"
CONSOLE_LOG="${CONSOLE_LOG:-${LOG_BASE}/standalone-console.log}"
mkdir -p "${RUN_DIR}" "${LOG_BASE}" "$(dirname -- "${PID_FILE}")"

is_standalone_process() {
  local pid="$1"
  local command_line
  command_line="$(ps -p "${pid}" -o args= 2>/dev/null || true)"
  [[ "${command_line}" == *io.yak.ops.StandaloneServer* ]]
}

if [[ -f "${PID_FILE}" ]]; then
  EXISTING_PID="$(cat "${PID_FILE}" 2>/dev/null || true)"
  if [[ "${EXISTING_PID}" =~ ^[0-9]+$ ]] && kill -0 "${EXISTING_PID}" 2>/dev/null && is_standalone_process "${EXISTING_PID}"; then
    echo "Yak Ops StandaloneServer is already running (PID ${EXISTING_PID})."
    exit 0
  fi
  rm -f "${PID_FILE}"
fi

nohup "${BIN_DIR}/run.sh" >> "${CONSOLE_LOG}" 2>&1 </dev/null &
SERVER_PID=$!
printf '%s\n' "${SERVER_PID}" > "${PID_FILE}"

for _ in {1..10}; do
  if ! kill -0 "${SERVER_PID}" 2>/dev/null; then
    rm -f "${PID_FILE}"
    echo "Yak Ops StandaloneServer failed to stay running. Recent logs:" >&2
    tail -n 80 "${CONSOLE_LOG}" >&2 || true
    exit 1
  fi
  sleep 1
done

echo "Yak Ops StandaloneServer started (PID ${SERVER_PID})."
echo "Console log: ${CONSOLE_LOG}"
echo "Run ${BIN_DIR}/status.sh to check the HTTP health endpoint."
