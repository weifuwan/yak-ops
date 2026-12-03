#!/usr/bin/env bash
# Run on a Docker host after the gateway migration. Does not call the model.
set -Eeuo pipefail
DEPLOY_DIR="$(cd -- "$(dirname -- "$(readlink -f -- "${BASH_SOURCE[0]}")")" && pwd)"
ENV_FILE="$DEPLOY_DIR/.env"
if [[ "$EUID" -ne 0 ]]; then exec sudo bash "$DEPLOY_DIR/verify-agent.sh" "$@"; fi
source "$DEPLOY_DIR/agent-common.sh"
deployment_tags
if [[ ! -f "$AGENT_ENABLED" ]]; then
  echo "Agent is disabled. Run yak-ops-agent-start before verification." >&2
  exit 1
fi
agent_status_report
agent_compose config --quiet
deployment_compose run --rm --no-deps gateway nginx -t
port="$(deployment_env SERVER_PORT)"
base="http://127.0.0.1:${port:-12345}/yak-ops/agent-api"
curl -fsS --max-time 5 "$base/health"
echo
# The gateway must not trust a browser-supplied session header.
status="$(curl -sS --max-time 5 -o /dev/null -w '%{http_code}' \
  -H 'X-Yak-Session-Id: forged' -H 'X-Yak-User-Id: 1' \
  -H 'X-Yak-Workspace-Id: 1' "$base/agent/sessions")"
[[ "$status" == 401 ]] || { echo "Expected 401 for missing cookie; got $status" >&2; exit 1; }
echo "Gateway health and unauthenticated Agent rejection passed."
