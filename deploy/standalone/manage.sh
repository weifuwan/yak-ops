#!/usr/bin/env bash
set -Eeuo pipefail
DEPLOY_DIR="$(cd -- "$(dirname -- "$(readlink -f -- "${BASH_SOURCE[0]}")")" && pwd)"
ROOT_DIR="$(cd "$DEPLOY_DIR/../.." && pwd)"
ENV_FILE="$DEPLOY_DIR/.env"
if [[ "$EUID" -ne 0 ]]; then exec sudo -E bash "$DEPLOY_DIR/manage.sh" "$@"; fi
source "$DEPLOY_DIR/agent-common.sh"

case "${1:-status}" in
  start)
    deployment_lock
    deployment_bootstrap
    deployment_tags
    echo "Starting Yak Ops Standalone..."
    deployment_compose up -d --no-build mysql yak-ops gateway
    if [[ -f "$AGENT_ENABLED" ]]; then
      agent_start_existing
    else
      echo "Data Agent: disabled (skipped). Configure $AGENT_CONFIG and run yak-ops-agent-start to enable it."
    fi
    ;;
  stop)
    deployment_lock
    deployment_tags
    echo "Stopping all Yak Ops services (Agent enablement is preserved)..."
    agent_compose stop
    echo "Yak Ops Standalone stopped. Run yak-ops-start to resume enabled services."
    ;;
  restart)
    deployment_lock
    deployment_bootstrap
    deployment_tags
    echo "Ensuring core services are running..."
    deployment_compose up -d --no-build mysql yak-ops gateway
    echo "Restarting Yak Ops application and gateway (MySQL is not restarted)..."
    deployment_compose restart yak-ops gateway
    if [[ -f "$AGENT_ENABLED" ]]; then
      agent_restart_enabled
    else
      echo "Data Agent: disabled (skipped)."
    fi
    ;;
  status)
    deployment_tags
    deployment_compose ps -a
    port="$(deployment_env SERVER_PORT)"
    status="$(curl -sS -o /dev/null -w '%{http_code}' --max-time 5 "http://127.0.0.1:${port:-12345}/yak-ops/actuator/health" || true)"
    echo "Standalone HTTP status: ${status:-unavailable}"
    agent_status_report
    ;;
  logs)
    deployment_tags
    agent_compose logs -f --tail="${2:-200}" yak-ops gateway yak-ops-agent
    ;;
  *) echo "Usage: $0 {start|stop|restart|status|logs}" >&2; exit 2 ;;
esac
