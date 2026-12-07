#!/usr/bin/env bash
set -Eeuo pipefail
BIN_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=service-env.sh
source "${BIN_DIR}/service-env.sh"
if [[ -n "${JAVA_HOME:-}" ]]; then JAVA_BIN="${JAVA_HOME}/bin/java"; else JAVA_BIN="$(command -v java || true)"; fi
if [[ -z "${JAVA_BIN}" || ! -x "${JAVA_BIN}" ]]; then echo "Java executable not found. Install Java 17+ or set JAVA_HOME." >&2; exit 1; fi
JAVA_VERSION="$("${JAVA_BIN}" -version 2>&1 | sed -n '1s/.*version "\([^"]*\)".*/\1/p')"
if [[ -z "${JAVA_VERSION}" ]]; then echo "Unable to determine Java version from ${JAVA_BIN}." >&2; exit 1; fi
JAVA_MAJOR="${JAVA_VERSION%%.*}"
if [[ "${JAVA_VERSION}" == 1.* ]]; then JAVA_MAJOR="${JAVA_VERSION#1.}"; JAVA_MAJOR="${JAVA_MAJOR%%.*}"; fi
if (( JAVA_MAJOR < 17 )); then echo "Yak Ops requires Java 17 or newer; found ${JAVA_VERSION}." >&2; exit 1; fi
if [[ ! -f "${SERVICE_HOME}/conf/application.yaml" || ! -f "${SERVICE_HOME}/conf/logback-spring.xml" ]]; then
  echo "Missing external application.yaml or logback-spring.xml under ${SERVICE_HOME}/conf." >&2; exit 1
fi
if [[ ! -d "${SERVICE_HOME}/libs" ]] || ! compgen -G "${SERVICE_HOME}/libs/*.jar" >/dev/null; then
  echo "Missing runtime libraries under ${SERVICE_HOME}/libs." >&2; exit 1
fi
if [[ "${SERVICE_NAME}" == "api-server" && ! -f "${SERVICE_HOME}/web/index.html" ]]; then echo "API distribution is missing web/index.html." >&2; exit 1; fi
if [[ "${SERVICE_NAME}" == "worker-server" ]]; then
  if [[ ! -d "${PLUGIN_DIR}" ]] || ! compgen -G "${PLUGIN_DIR}/*/*.jar" >/dev/null; then echo "Missing CDC connector plugins under ${PLUGIN_DIR}." >&2; exit 1; fi
fi
mkdir -p "${LOG_BASE}" "${RUN_DIR}"
LOGBACK_CONFIG="${SERVICE_HOME}/conf/logback-spring.xml"
JAVA_OPTS="${JAVA_OPTS:--Xms512m -Xmx2g -XX:+HeapDumpOnOutOfMemoryError -XX:+ExitOnOutOfMemoryError}"
read -r -a JAVA_ARGS <<< "${JAVA_OPTS}"
JAVA_ARGS+=("-Duser.timezone=${SPRING_JACKSON_TIME_ZONE}" "-Dlogging.config=file:${LOGBACK_CONFIG}" "-Dlog.base=${LOG_BASE}")
if [[ "${SERVICE_NAME}" == "worker-server" ]]; then JAVA_ARGS+=("-Dyak.ops.plugins.directory=${PLUGIN_DIR}"); fi
cd "${SERVICE_HOME}"
echo "Starting ${SERVICE_NAME} (main=${SERVICE_MAIN_CLASS}, port=${SERVER_PORT}, java=${JAVA_VERSION})"
exec "${JAVA_BIN}" "${JAVA_ARGS[@]}" -cp "${SERVICE_HOME}/conf:${SERVICE_HOME}/libs/*" "${SERVICE_MAIN_CLASS}" "$@"
