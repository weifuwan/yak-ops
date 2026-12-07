#!/usr/bin/env bash
set -euo pipefail

BIN_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
TOOLS_HOME="$(cd -- "${BIN_DIR}/.." && pwd)"

ENV_FILE="${TOOLS_HOME}/conf/yak-ops_env.sh"
if [[ ! -f "${ENV_FILE}" ]]; then
  ENV_FILE="${TOOLS_HOME}/../conf/yak-ops_env.sh"
fi
if [[ -f "${ENV_FILE}" ]]; then
  set -a
  # shellcheck source=/dev/null
  source "${ENV_FILE}"
  set +a
fi

DATABASE="${DATABASE:-mysql}"
case "${DATABASE}" in
  mysql|postgresql) ;;
  *)
    echo "Unsupported DATABASE: ${DATABASE}. Use mysql or postgresql." >&2
    exit 2
    ;;
esac

if [[ -n "${JAVA_HOME:-}" ]]; then
  JAVA_BIN="${JAVA_HOME}/bin/java"
else
  JAVA_BIN="$(command -v java || true)"
fi

if [[ -z "${JAVA_BIN}" || ! -x "${JAVA_BIN}" ]]; then
  echo "Java executable not found. Set JAVA_HOME or add Java 17+ to PATH." >&2
  exit 1
fi

read -r -a JVM_OPTS <<< "${JAVA_OPTS:--server -Xms256m -Xmx1g -XX:+HeapDumpOnOutOfMemoryError}"

exec "${JAVA_BIN}" "${JVM_OPTS[@]}" \
  -cp "${TOOLS_HOME}/conf:${TOOLS_HOME}/sql:${TOOLS_HOME}/libs/*" \
  -Dspring.profiles.active="init,${DATABASE}" \
  io.yak.ops.tools.datasource.InitializeYakOps "$@"
