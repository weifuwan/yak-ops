#!/usr/bin/env bash
set -Eeuo pipefail
DEPLOY_DIR="$(cd -- "$(dirname -- "$(readlink -f -- "${BASH_SOURCE[0]}")")" && pwd)"
ENV_FILE="$DEPLOY_DIR/.env"
if [[ "$EUID" -ne 0 ]]; then exec sudo -E bash "$DEPLOY_DIR/manage.sh" "$@"; fi
source "$DEPLOY_DIR/agent-common.sh"
case "${1:-status}" in
  start)
    deployment_lock
    deployment_bootstrap
    deployment_tags
    deployment_compose up -d --no-build mysql yak-ops gateway
    if [[ -f "$AGENT_ENABLED" ]]; then
      agent_compose up -d --no-deps --no-build yak-ops-agent
      agent_wait
    fi
    ;;
  stop)
    deployment_lock
    deployment_tags
    agent_compose stop
    ;;
  restart)
    deployment_lock
    deployment_tags
    deployment_compose restart yak-ops gateway
    if [[ -f "$AGENT_ENABLED" ]]; then
      agent_compose restart yak-ops-agent
      agent_wait
    fi
    ;;
  status)
    deployment_tags
    agent_compose ps -a
    port="$(deployment_env SERVER_PORT)"
    status="$(curl -sS -o /dev/null -w '%{http_code}' --max-time 5 "http://127.0.0.1:${port:-12345}/yak-ops/actuator/health" || true)"
    echo "Standalone HTTP status: ${status:-unavailable}"
    if [[ -f "$AGENT_ENABLED" ]]; then echo "Agent enabled"; else echo "Agent disabled"; fi
    ;;
  logs)
    deployment_tags
    agent_compose logs -f --tail="${2:-200}" yak-ops gateway yak-ops-agent
    ;;
  *) echo "Usage: $0 {start|stop|restart|status|logs}" >&2; exit 2 ;;
esac
