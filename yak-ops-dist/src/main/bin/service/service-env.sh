#!/usr/bin/env bash
set -Eeuo pipefail
SERVICE_BIN_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
SERVICE_HOME="$(cd -- "${SERVICE_BIN_DIR}/.." && pwd)"
SERVICE_NAME="${YAK_OPS_SERVICE:-$(basename -- "${SERVICE_HOME}")}"

case "${SERVICE_NAME}" in
  api|api-server) SERVICE_NAME="api-server"; SERVICE_MAIN_CLASS="io.yak.ops.api.ApiApplicationServer"; SERVICE_SERVER_PORT="12345"; SERVICE_HEALTH_PATH="/yak-ops/actuator/health" ;;
  master|master-server) SERVICE_NAME="master-server"; SERVICE_MAIN_CLASS="io.yak.ops.server.master.MasterServer"; SERVICE_SERVER_PORT="5679"; SERVICE_HEALTH_PATH="/actuator/health" ;;
  worker|worker-server) SERVICE_NAME="worker-server"; SERVICE_MAIN_CLASS="io.yak.ops.server.worker.WorkerServer"; SERVICE_SERVER_PORT="1235"; SERVICE_HEALTH_PATH="/actuator/health" ;;
  alert|alert-server) SERVICE_NAME="alert-server"; SERVICE_MAIN_CLASS="io.yak.ops.alert.AlertServer"; SERVICE_SERVER_PORT="50053"; SERVICE_HEALTH_PATH="/actuator/health" ;;
  data-service|data-service-server) SERVICE_NAME="data-service-server"; SERVICE_MAIN_CLASS="io.yak.ops.dataservice.server.DataServiceServer"; SERVICE_SERVER_PORT="12346"; SERVICE_HEALTH_PATH="/yak-ops/actuator/health" ;;
  *) echo "Unsupported Yak Ops service: ${SERVICE_NAME}" >&2; exit 2 ;;
esac

ENV_FILE="${SERVICE_HOME}/conf/yak-ops_env.sh"
if [[ ! -f "${ENV_FILE}" ]]; then ENV_FILE="${SERVICE_HOME}/../conf/yak-ops_env.sh"; fi
if [[ -f "${ENV_FILE}" ]]; then
  set -a
  # shellcheck source=/dev/null
  source "${ENV_FILE}"
  set +a
fi

DATABASE="${DATABASE:-mysql}"
SPRING_JACKSON_TIME_ZONE="${SPRING_JACKSON_TIME_ZONE:-UTC}"
SERVER_PORT="${SERVER_PORT:-${SERVICE_SERVER_PORT}}"
case "${SERVICE_NAME}" in
  api-server) JAVA_OPTS="${API_JAVA_OPTS:-${JAVA_OPTS:--Xms512m -Xmx2g -XX:+HeapDumpOnOutOfMemoryError -XX:+ExitOnOutOfMemoryError}}" ;;
  master-server) JAVA_OPTS="${MASTER_JAVA_OPTS:-${JAVA_OPTS:--Xms512m -Xmx2g -XX:+HeapDumpOnOutOfMemoryError -XX:+ExitOnOutOfMemoryError}}" ;;
  worker-server) JAVA_OPTS="${WORKER_JAVA_OPTS:-${JAVA_OPTS:--Xms1g -Xmx4g -XX:+HeapDumpOnOutOfMemoryError -XX:+ExitOnOutOfMemoryError}}" ;;
  alert-server) JAVA_OPTS="${ALERT_JAVA_OPTS:-${JAVA_OPTS:--Xms256m -Xmx1g -XX:+HeapDumpOnOutOfMemoryError -XX:+ExitOnOutOfMemoryError}}" ;;
  data-service-server) JAVA_OPTS="${DATA_SERVICE_JAVA_OPTS:-${JAVA_OPTS:--Xms512m -Xmx2g -XX:+HeapDumpOnOutOfMemoryError -XX:+ExitOnOutOfMemoryError}}" ;;
esac
if [[ "${SERVICE_NAME}" != "worker-server" ]]; then
  SPRING_PROFILES_ACTIVE="${SPRING_PROFILES_ACTIVE:-${DATABASE}}"
  export SPRING_PROFILES_ACTIVE
fi

LOG_BASE="${LOG_BASE:-logs}"
if [[ "${LOG_BASE}" != /* ]]; then LOG_BASE="${SERVICE_HOME}/${LOG_BASE}"; fi
RUN_DIR="${RUN_DIR:-${SERVICE_HOME}/run}"
PID_FILE="${PID_FILE:-${RUN_DIR}/${SERVICE_NAME}.pid}"
CONSOLE_LOG="${CONSOLE_LOG:-${LOG_BASE}/${SERVICE_NAME}-console.log}"
HEALTH_URL="${HEALTH_URL:-http://127.0.0.1:${SERVER_PORT}${SERVICE_HEALTH_PATH}}"
PLUGIN_DIR=""
if [[ "${SERVICE_NAME}" == "api-server" || "${SERVICE_NAME}" == "worker-server" ]]; then
  PLUGIN_DIR="${YAK_OPS_PLUGIN_DIR:-${SERVICE_HOME}/plugins/cdc}"
  if [[ "${PLUGIN_DIR}" != /* ]]; then PLUGIN_DIR="${SERVICE_HOME}/${PLUGIN_DIR}"; fi
  YAK_OPS_PLUGIN_DIR="${PLUGIN_DIR}"
  export YAK_OPS_PLUGIN_DIR
fi
export SERVICE_BIN_DIR SERVICE_HOME SERVICE_NAME SERVICE_MAIN_CLASS SERVICE_SERVER_PORT
export SERVER_PORT DATABASE SPRING_JACKSON_TIME_ZONE LOG_BASE RUN_DIR PID_FILE CONSOLE_LOG HEALTH_URL JAVA_OPTS
