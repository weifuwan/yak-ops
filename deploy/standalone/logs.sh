#!/usr/bin/env bash
set -Eeuo pipefail
SCRIPT_PATH="$(readlink -f -- "${BASH_SOURCE[0]}")"
DEPLOY_DIR="$(cd -- "$(dirname -- "${SCRIPT_PATH}")" && pwd)"
if [[ "${EUID}" -ne 0 ]]; then
  exec sudo bash "${SCRIPT_PATH}" "$@"
fi
docker compose --project-directory "${DEPLOY_DIR}" --env-file "${DEPLOY_DIR}/.env" -f "${DEPLOY_DIR}/compose.yaml" logs -f --tail="${1:-200}" yak-ops
