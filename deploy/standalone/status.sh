#!/usr/bin/env bash
set -Eeuo pipefail
SCRIPT_PATH="$(readlink -f -- "${BASH_SOURCE[0]}")"
DEPLOY_DIR="$(cd -- "$(dirname -- "${SCRIPT_PATH}")" && pwd)"
if [[ "${EUID}" -ne 0 ]]; then
  exec sudo bash "${SCRIPT_PATH}" "$@"
fi
docker compose --project-directory "${DEPLOY_DIR}" --env-file "${DEPLOY_DIR}/.env" -f "${DEPLOY_DIR}/compose.yaml" ps
SERVER_PORT="$(awk -F= '$1 == "SERVER_PORT" {print $2}' "${DEPLOY_DIR}/.env" | tail -n 1)"
SERVER_PORT="${SERVER_PORT:-12345}"
if command -v curl >/dev/null 2>&1; then
  echo
  HTTP_STATUS="$(curl --silent --show-error --output /dev/null --write-out '%{http_code}' --max-time 5 "http://127.0.0.1:${SERVER_PORT}/yak-ops/actuator/health" || true)"
  if [[ "${HTTP_STATUS}" == "200" || "${HTTP_STATUS}" == "401" ]]; then
    echo "HTTP endpoint is responding (HTTP ${HTTP_STATUS})."
  else
    echo "HTTP endpoint is not healthy (HTTP ${HTTP_STATUS:-no response})."
  fi
fi
