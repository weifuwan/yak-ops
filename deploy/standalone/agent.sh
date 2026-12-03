#!/usr/bin/env bash
set -Eeuo pipefail
DEPLOY_DIR="$(cd -- "$(dirname -- "$(readlink -f -- "${BASH_SOURCE[0]}")")" && pwd)"
ROOT_DIR="$(cd "$DEPLOY_DIR/../.." && pwd)"
ENV_FILE="$DEPLOY_DIR/.env"
if [[ "$EUID" -ne 0 ]]; then exec sudo -E bash "$DEPLOY_DIR/agent.sh" "$@"; fi
source "$DEPLOY_DIR/agent-common.sh"

case "${1:-status}" in
  update|start)
    deployment_lock
    deployment_bootstrap
    if [[ "$1" == update ]]; then
      deployment_fetch
      # Refresh shared lifecycle helpers after the checkout moves to the latest main.
      source "$DEPLOY_DIR/agent-common.sh"
      deployment_bootstrap
    fi
    deployment_tags
    agent_deploy "$(git -C "$ROOT_DIR" rev-parse --short=12 HEAD)"
    ;;
  restart)
    deployment_lock
    deployment_bootstrap
    deployment_tags
    agent_restart_enabled
    ;;
  stop)
    deployment_lock
    deployment_tags
    agent_stop
    if [[ -f "$AGENT_ENABLED" ]]; then
      echo "Agent stopped; enablement is preserved. yak-ops-start will start it again."
    else
      echo "Agent stopped and remains disabled."
    fi
    ;;
  disable)
    deployment_lock
    deployment_tags
    agent_disable
    ;;
  status)
    deployment_tags
    agent_status_report
    ;;
  logs)
    deployment_tags
    agent_compose logs -f --tail="${2:-200}" yak-ops-agent
    ;;
  *)
    echo "Usage: $0 {start|stop|disable|restart|update|status|logs}" >&2
    exit 2
    ;;
esac
