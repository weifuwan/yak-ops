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

DATABASE="${DATABASE:-mysql}"
SPRING_JACKSON_TIME_ZONE="${SPRING_JACKSON_TIME_ZONE:-UTC}"
LOG_BASE="${LOG_BASE:-logs}"
PLUGIN_DIR="${YAK_OPS_PLUGIN_DIR:-${STANDALONE_HOME}/plugins}"
export DATABASE SPRING_JACKSON_TIME_ZONE LOG_BASE

if [[ "${LOG_BASE}" != /* ]]; then
  LOG_BASE="${STANDALONE_HOME}/${LOG_BASE}"
fi
mkdir -p "${LOG_BASE}"
export LOG_BASE

if [[ "${PLUGIN_DIR}" != /* ]]; then
  PLUGIN_DIR="${STANDALONE_HOME}/${PLUGIN_DIR}"
fi
if [[ ! -d "${PLUGIN_DIR}" ]]; then
  echo "Missing connector plugin directory: ${PLUGIN_DIR}" >&2
  exit 1
fi
PLUGIN_JAR="$(find "${PLUGIN_DIR}" -type f -name '*.jar' -print -quit)"
if [[ -z "${PLUGIN_JAR}" ]]; then
  echo "No connector plugin JARs found under ${PLUGIN_DIR}." >&2
  exit 1
fi

if [[ -n "${JAVA_HOME:-}" ]]; then
  JAVA_BIN="${JAVA_HOME}/bin/java"
else
  JAVA_BIN="$(command -v java || true)"
fi

if [[ -z "${JAVA_BIN}" || ! -x "${JAVA_BIN}" ]]; then
  echo "Java executable not found. Install Java 17+ or set JAVA_HOME." >&2
  exit 1
fi

JAVA_VERSION="$("${JAVA_BIN}" -version 2>&1 | sed -n '1s/.*version "\([^"]*\)".*/\1/p')"
if [[ -z "${JAVA_VERSION}" ]]; then
  echo "Unable to determine Java version from ${JAVA_BIN}." >&2
  exit 1
fi
JAVA_MAJOR="${JAVA_VERSION%%.*}"
if [[ "${JAVA_VERSION}" == 1.* ]]; then
  JAVA_MAJOR="${JAVA_VERSION#1.}"
  JAVA_MAJOR="${JAVA_MAJOR%%.*}"
fi
if (( JAVA_MAJOR < 17 )); then
  echo "Yak Ops StandaloneServer requires Java 17 or newer; found ${JAVA_VERSION}." >&2
  exit 1
fi

if [[ ! -f "${STANDALONE_HOME}/conf/application.yaml" ]]; then
  echo "Missing conf/application.yaml. Run this script from a complete StandaloneServer distribution." >&2
  exit 1
fi
LOGBACK_CONFIG="${STANDALONE_HOME}/conf/logback-spring.xml"
if [[ ! -f "${LOGBACK_CONFIG}" ]]; then
  echo "Missing conf/logback-spring.xml. Cannot initialize task instance logging." >&2
  exit 1
fi
if [[ ! -d "${STANDALONE_HOME}/libs" ]] || ! compgen -G "${STANDALONE_HOME}/libs/*.jar" >/dev/null; then
  echo "Missing runtime libraries under ${STANDALONE_HOME}/libs." >&2
  exit 1
fi

JAVA_OPTS="${JAVA_OPTS:--Xms512m -Xmx2g -XX:+HeapDumpOnOutOfMemoryError -XX:+ExitOnOutOfMemoryError}"
read -r -a JAVA_ARGS <<< "${JAVA_OPTS}"
JAVA_ARGS+=(
  "-Duser.timezone=${SPRING_JACKSON_TIME_ZONE}"
  "-Dlogging.config=file:${LOGBACK_CONFIG}"
  "-Dyak.ops.plugins.directory=${PLUGIN_DIR}"
)

cd "${STANDALONE_HOME}"
echo "Starting Yak Ops StandaloneServer"
echo "  Home: ${STANDALONE_HOME}"
echo "  Java: ${JAVA_BIN}"
echo "  Java version: ${JAVA_VERSION}"
echo "  Database profile: ${DATABASE}"
echo "  HTTP port: ${SERVER_PORT:-12345}"
echo "  Log directory: ${LOG_BASE}"
echo "  Logback config: ${LOGBACK_CONFIG}"
echo "  Plugin directory: ${PLUGIN_DIR}"

exec "${JAVA_BIN}" "${JAVA_ARGS[@]}" \
  -cp "${STANDALONE_HOME}/conf:${STANDALONE_HOME}/libs/*" \
  io.yak.ops.StandaloneServer "$@"
