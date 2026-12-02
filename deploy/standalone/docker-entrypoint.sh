#!/usr/bin/env bash
set -Eeuo pipefail

APP_HOME="/opt/yak-ops"
LOG_BASE="${LOG_BASE:-/var/log/yak-ops}"
DATA_BASEDIR_PATH="${DATA_BASEDIR_PATH:-/data}"
RESOURCE_STORAGE_UPLOAD_BASE_PATH="${RESOURCE_STORAGE_UPLOAD_BASE_PATH:-/data/resources}"

mkdir -p \
  "${LOG_BASE}" \
  "${DATA_BASEDIR_PATH}" \
  "${RESOURCE_STORAGE_UPLOAD_BASE_PATH}" \
  "${DATA_BASEDIR_PATH}/tmp" \
  "${DATA_BASEDIR_PATH}/exec/process"

cd "${APP_HOME}"

if [[ "${YAK_OPS_INIT_SCHEMA:-true}" == "true" ]]; then
  echo "Checking Yak Ops database schema..."
  "${APP_HOME}/bin/init-schema.sh"
else
  echo "YAK_OPS_INIT_SCHEMA=false; skipping database initialization and validation."
fi

echo "Starting Yak Ops StandaloneServer..."
exec "${APP_HOME}/bin/run.sh" "$@"
