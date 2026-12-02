#!/usr/bin/env bash
set -Eeuo pipefail
DEPLOY_DIR="$(cd -- "$(dirname -- "$(readlink -f -- "${BASH_SOURCE[0]}")")" && pwd)"
ROOT_DIR="$(cd "$DEPLOY_DIR/../.." && pwd)"
ENV_FILE="$DEPLOY_DIR/.env"
if [[ "$EUID" -ne 0 ]]; then exec sudo -E bash "$DEPLOY_DIR/agent.sh" "$@"; fi
source "$DEPLOY_DIR/agent-common.sh"

case "${1:-status}" in
  update|start|restart)
    deployment_lock
    deployment_bootstrap
    deployment_tags
    if [[ "$1" == update ]]; then
      deployment_fetch
    fi
    if [[ "$1" == restart ]]; then
      if [[ ! -f "$AGENT_ENABLED" ]]; then
        echo "Agent is disabled. Use yak-ops-agent-start to enable it." >&2
        exit 1
      fi
      agent_prepare_data
      agent_config_check
      echo "Restarting Agent; active turns and queued messages may be interrupted."
      deployment_compose up -d --no-deps --no-build gateway
      agent_compose up -d --no-deps --no-build --force-recreate yak-ops-agent
      agent_wait
    else
      agent_deploy "$(git -C "$ROOT_DIR" rev-parse --short=12 HEAD)"
    fi
    ;;
  stop)
    deployment_lock
    deployment_tags
    agent_compose stop yak-ops-agent
    rm -f "$AGENT_ENABLED"
    ;;
  status)
    deployment_tags
    agent_compose ps -a yak-ops-agent
    if [[ -f "$AGENT_ENABLED" ]]; then echo "Agent enabled"; else echo "Agent disabled"; fi
    if agent_gateway_check; then echo "Agent gateway: healthy"; else echo "Agent gateway: unavailable"; fi
    ;;
  logs) deployment_tags; agent_compose logs -f --tail="${2:-200}" yak-ops-agent ;;
  *) echo "Usage: $0 {start|stop|restart|update|status|logs}" >&2; exit 2 ;;
esac
