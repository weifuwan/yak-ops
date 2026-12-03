#!/usr/bin/env bash
# Shared by the standalone updater and management commands.
AGENT_CONFIG="${DEPLOY_DIR}/.env.agent"
AGENT_DATA="${DEPLOY_DIR}/data/agent"
AGENT_ENABLED="${DEPLOY_DIR}/data/agent-enabled"
AGENT_VERSION="${DEPLOY_DIR}/data/agent-version"
BACKEND_VERSION="${DEPLOY_DIR}/data/backend-version"

deployment_commands() {
  local name script action
  while read -r name script action; do
    cat > "/usr/local/bin/$name" <<EOF
#!/usr/bin/env bash
set -Eeuo pipefail
if [[ "\${EUID}" -eq 0 ]]; then
  exec bash "$DEPLOY_DIR/$script" $action "\$@"
fi
exec sudo bash "$DEPLOY_DIR/$script" $action "\$@"
EOF
    chmod 0755 "/usr/local/bin/$name"
  done <<'COMMANDS'
yak-ops-update update.sh
yak-ops-update-frontend update-frontend.sh
yak-ops-update-agent agent.sh update
yak-ops-agent-start agent.sh start
yak-ops-agent-stop agent.sh stop
yak-ops-agent-disable agent.sh disable
yak-ops-agent-restart agent.sh restart
yak-ops-agent-status agent.sh status
yak-ops-agent-logs agent.sh logs
yak-ops-start manage.sh start
yak-ops-stop manage.sh stop
yak-ops-restart manage.sh restart
yak-ops-status manage.sh status
yak-ops-logs manage.sh logs
COMMANDS
}

deployment_bootstrap() {
  mkdir -p "$DEPLOY_DIR/data"
  if [[ ! -f "$AGENT_CONFIG" ]]; then
    install -m 0600 "$DEPLOY_DIR/agent.env.example" "$AGENT_CONFIG"
  fi
  chmod 0600 "$AGENT_CONFIG" "$ENV_FILE"
  if ! grep -q '^YAK_AGENT_SERVICE_TOKEN=' "$ENV_FILE"; then
    printf '\nYAK_AGENT_SERVICE_TOKEN=%s\n' "$(openssl rand -hex 32)" >> "$ENV_FILE"
  fi
  local token
  token="$(deployment_env YAK_AGENT_SERVICE_TOKEN)"
  if [[ ! "$token" =~ ^[a-zA-Z0-9_-]{32,}$ ]]; then
    echo "Set a random YAK_AGENT_SERVICE_TOKEN (at least 32 URL-safe characters) in $ENV_FILE." >&2
    return 1
  fi
  export YAK_AGENT_SERVICE_TOKEN="$token"
  deployment_commands
}

deployment_env() {
  local value
  value="$(awk -v key="$1" 'index($0, key "=") == 1 {v=substr($0,length(key)+2)} END {print v}' "$ENV_FILE")"
  if [[ "$value" == \"*\" || "$value" == \'*\' ]]; then
    value="${value:1:${#value}-2}"
  fi
  printf '%s' "$value"
}

deployment_lock() {
  mkdir -p /run/lock
  exec 9>/run/lock/yak-ops-update.lock
  flock -n 9 || { echo "Another Yak Ops deployment is running." >&2; return 1; }
}

deployment_fetch() {
  if ! git -C "$ROOT_DIR" diff --quiet || ! git -C "$ROOT_DIR" diff --cached --quiet; then
    echo "The repository has local tracked changes; commit or revert them first." >&2
    return 1
  fi
  git -C "$ROOT_DIR" fetch --prune origin main
  git -C "$ROOT_DIR" checkout main
  git -C "$ROOT_DIR" pull --ff-only origin main
}

deployment_current_tag() {
  local service="$1" prefix="$2" version="$3" id image
  id="$(docker ps -aq --filter label=com.docker.compose.project=yak-ops --filter "label=com.docker.compose.service=$service" --filter label=com.docker.compose.oneoff=False | head -n 1)"
  if [[ -n "$id" ]]; then
    image="$(docker inspect --format '{{.Config.Image}}' "$id")"
    if [[ "$image" == "$prefix:"* ]]; then
      printf '%s' "${image#*:}"
      return
    fi
  fi
  if [[ -s "$version" ]]; then cat "$version"; else printf latest; fi
}

deployment_tags() {
  export YAK_OPS_IMAGE_TAG="$(deployment_current_tag yak-ops yak-ops-standalone "$BACKEND_VERSION")"
  export YAK_AGENT_IMAGE_TAG="$(deployment_current_tag yak-ops-agent yak-ops-agent "$AGENT_VERSION")"
}

deployment_compose() {
  docker compose --project-directory "$DEPLOY_DIR" --env-file "$ENV_FILE" \
    -f "$DEPLOY_DIR/compose.yaml" -f "$DEPLOY_DIR/compose.frontend.yaml" "$@"
}

agent_compose() {
  deployment_compose --profile agent "$@"
}

agent_prepare_data() {
  install -d -m 0700 -o 10001 -g 10001 "$AGENT_DATA" \
    "$AGENT_DATA/sessions" "$AGENT_DATA/memory" "$AGENT_DATA/audit"
}

agent_config_value() {
  local key="$1" value
  value="$(awk -v key="$key" '
    /^[[:space:]]*#/ { next }
    {
      line=$0
      sub(/^[[:space:]]*/, "", line)
      separator=index(line, "=")
      if (!separator || substr(line, 1, separator - 1) != key) next
      value=substr(line, separator + 1)
      sub(/^[[:space:]]+/, "", value)
      sub(/[[:space:]]+$/, "", value)
      if (length(value) >= 2 && substr(value, 1, 1) == "\"" && substr(value, length(value), 1) == "\"") {
        value=substr(value, 2, length(value) - 2)
      } else if (length(value) >= 2 && substr(value, 1, 1) == sprintf("%c", 39) && substr(value, length(value), 1) == sprintf("%c", 39)) {
        value=substr(value, 2, length(value) - 2)
      }
      print value
      exit
    }' "$AGENT_CONFIG")"
  printf '%s' "$value"
}

agent_config_precheck() {
  if [[ ! -s "$AGENT_CONFIG" ]]; then
    echo "Missing Agent configuration: $AGENT_CONFIG" >&2
    return 1
  fi
  chmod 0600 "$AGENT_CONFIG"
  local base model key
  base="$(agent_config_value LLM_BASE_URL)"
  model="$(agent_config_value LLM_MODEL)"
  key="$(agent_config_value LLM_API_KEY)"
  if [[ -z "$base" ]]; then
    echo "LLM_BASE_URL is empty in $AGENT_CONFIG." >&2
    return 1
  fi
  if [[ ! "$base" =~ ^https?://[^[:space:]]+$ ]]; then
    echo "LLM_BASE_URL must be an absolute http(s) URL in $AGENT_CONFIG." >&2
    return 1
  fi
  if [[ -z "$model" ]]; then
    echo "LLM_MODEL is empty in $AGENT_CONFIG." >&2
    return 1
  fi
  if [[ -z "$key" ]]; then
    echo "Warning: LLM_API_KEY is empty; the configured model provider must allow unauthenticated requests." >&2
  fi
}

agent_gateway_http_status() {
  local port status
  port="$(deployment_env SERVER_PORT)"
  port="${port:-12345}"
  status="$(curl -sS -o /dev/null -w '%{http_code}' --max-time 5 \
    "http://127.0.0.1:${port}/yak-ops/agent-api/health" 2>/dev/null || true)"
  printf '%s' "${status:-000}"
}

agent_gateway_check() {
  [[ "$(agent_gateway_http_status)" == "200" ]]
}

agent_gateway_diagnostics() {
  local gateway_id
  gateway_id="$(deployment_compose ps -q gateway 2>/dev/null || true)"
  if [[ -z "$gateway_id" ]]; then
    echo "Gateway container: not running" >&2
    return 0
  fi
  echo "---- Gateway -> Agent upstream probe ----" >&2
  deployment_compose exec -T gateway \
    wget -q -T 5 -O - http://yak-ops-agent:8090/health >&2 || true
  echo "---- Last 60 Gateway log lines ----" >&2
  deployment_compose logs --tail=60 gateway >&2 || true
}

agent_gateway_report() {
  local status
  status="$(agent_gateway_http_status)"
  if [[ "$status" == "200" ]]; then
    echo "Agent gateway: healthy (HTTP 200)"
    return 0
  fi

  echo "WARNING: Agent is healthy and enabled, but the production gateway returned HTTP ${status}." >&2
  echo "The Agent container will be kept running. Diagnose the Gateway/upstream separately." >&2
  agent_gateway_diagnostics
  return 0
}

agent_wait() {
  local timeout="${YAK_AGENT_HEALTH_TIMEOUT:-180}"
  local started="$SECONDS" elapsed=0 last_report=-10 id="" health=""

  if [[ ! "$timeout" =~ ^[0-9]+$ ]] || (( timeout < 1 )); then
    echo "Invalid YAK_AGENT_HEALTH_TIMEOUT='${timeout}'; using 180 seconds." >&2
    timeout=180
  fi

  echo "Waiting for Agent container health (timeout: ${timeout}s)..."
  while :; do
    elapsed=$((SECONDS - started))
    id="$(agent_compose ps -a -q yak-ops-agent 2>/dev/null || true)"

    if [[ -n "$id" ]]; then
      health="$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$id" 2>/dev/null || true)"
      case "$health" in
        healthy)
          echo "Agent container health: healthy (${elapsed}s)."
          return 0
          ;;
        unhealthy)
          echo "Agent container health: unhealthy (${elapsed}s)." >&2
          return 1
          ;;
        exited|dead|removing)
          echo "Agent container entered state '${health}' (${elapsed}s)." >&2
          docker inspect --format 'ExitCode={{.State.ExitCode}} OOMKilled={{.State.OOMKilled}} Error={{.State.Error}}' "$id" >&2 2>/dev/null || true
          return 1
          ;;
      esac
    else
      health="container-not-created"
    fi

    if (( elapsed >= timeout )); then
      echo "Agent container did not become healthy within ${timeout}s (last state: ${health:-unknown})." >&2
      return 1
    fi

    if (( elapsed == 0 || elapsed - last_report >= 10 )); then
      echo "[${elapsed}s] Agent container health: ${health:-starting}..."
      last_report="$elapsed"
    fi
    sleep 3
  done
}

agent_diagnostics() {
  local id gateway_status
  echo "---- Agent diagnostics ----" >&2
  agent_compose ps -a yak-ops-agent >&2 || true
  id="$(agent_compose ps -a -q yak-ops-agent 2>/dev/null | head -n 1 || true)"
  if [[ -n "$id" ]]; then
    docker inspect --format 'Container={{.Name}} State={{.State.Status}} ExitCode={{.State.ExitCode}} OOMKilled={{.State.OOMKilled}} Error={{.State.Error}} Health={{if .State.Health}}{{.State.Health.Status}}{{else}}not-configured{{end}}' "$id" >&2 || true
  fi
  echo "---- Last 100 Agent log lines ----" >&2
  agent_compose logs --tail=100 yak-ops-agent >&2 || true
  gateway_status="$(agent_gateway_http_status)"
  echo "Agent gateway: HTTP ${gateway_status}" >&2
  if [[ "$gateway_status" != "200" ]]; then
    agent_gateway_diagnostics
  fi
  echo "--------------------------" >&2
}

agent_wait_or_report() {
  if ! agent_wait; then
    echo "Agent container did not become healthy." >&2
    agent_diagnostics
    return 1
  fi
  agent_gateway_report
}

agent_start_existing() {
  local image
  agent_config_precheck || return 1
  agent_prepare_data || return 1
  image="yak-ops-agent:${YAK_AGENT_IMAGE_TAG:-latest}"
  if ! docker image inspect "$image" >/dev/null 2>&1; then
    echo "Agent is enabled but image $image is missing. Run yak-ops-agent-start to build and enable it." >&2
    return 1
  fi
  echo "Starting enabled Python Agent..."
  if ! agent_compose up -d --no-deps --no-build yak-ops-agent; then
    agent_diagnostics
    return 1
  fi
  agent_wait_or_report
}

agent_restart_enabled() {
  if [[ ! -f "$AGENT_ENABLED" ]]; then
    echo "Agent is disabled. Use yak-ops-agent-start to enable it." >&2
    return 1
  fi
  agent_config_precheck || return 1
  agent_prepare_data || return 1
  local image="yak-ops-agent:${YAK_AGENT_IMAGE_TAG:-latest}"
  if ! docker image inspect "$image" >/dev/null 2>&1; then
    echo "Agent image $image is missing. Run yak-ops-agent-start or yak-ops-update-agent to build it." >&2
    return 1
  fi
  if ! agent_config_check; then
    echo "Agent configuration validation failed; the existing container was not replaced." >&2
    return 1
  fi
  if ! deployment_compose up -d --no-deps --no-build gateway; then
    echo "WARNING: Gateway could not be started; continuing with the Agent container." >&2
  fi
  echo "Recreating Agent; active turns and queued messages may be interrupted."
  if ! agent_compose up -d --no-deps --no-build --force-recreate yak-ops-agent; then
    agent_diagnostics
    return 1
  fi
  agent_wait_or_report
}

agent_stop() {
  local id
  id="$(agent_compose ps -a -q yak-ops-agent 2>/dev/null | head -n 1 || true)"
  if [[ -n "$id" ]]; then
    agent_compose stop yak-ops-agent
  else
    echo "Agent container does not exist; nothing to stop."
  fi
}

agent_disable() {
  agent_stop
  rm -f "$AGENT_ENABLED"
  echo "Agent disabled. The enable flag was removed; yak-ops-start will skip it."
}

agent_status_report() {
  local id state health gateway_status
  if [[ -f "$AGENT_ENABLED" ]]; then
    echo "Agent desired state: enabled"
  else
    echo "Agent desired state: disabled"
  fi
  agent_compose ps -a yak-ops-agent
  id="$(agent_compose ps -a -q yak-ops-agent 2>/dev/null | head -n 1 || true)"
  if [[ -z "$id" ]]; then
    echo "Agent container: not created"
  else
    state="$(docker inspect --format '{{.State.Status}}' "$id" 2>/dev/null || echo unknown)"
    health="$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}not-configured{{end}}' "$id" 2>/dev/null || echo unknown)"
    echo "Agent container: $state (health: $health)"
  fi
  gateway_status="$(agent_gateway_http_status)"
  if [[ "$gateway_status" == "200" ]]; then
    echo "Agent gateway: healthy (HTTP 200)"
  elif [[ -f "$AGENT_ENABLED" ]]; then
    echo "Agent gateway: unavailable (HTTP ${gateway_status})"
  else
    echo "Agent gateway: inactive (Agent disabled)"
  fi
}

agent_deploy() {
  local tag="$1" previous was_enabled=false rollback_tag=""
  agent_config_precheck || return 1
  previous="$(deployment_current_tag yak-ops-agent yak-ops-agent "$AGENT_VERSION")"
  [[ -f "$AGENT_ENABLED" ]] && was_enabled=true
  agent_prepare_data || return 1
  if [[ "$was_enabled" == true ]] && docker image inspect "yak-ops-agent:$previous" >/dev/null 2>&1 \
      && [[ "$previous" == "$tag" ]]; then
    rollback_tag="rollback-$tag-$(date +%s)"
    docker image tag "yak-ops-agent:$previous" "yak-ops-agent:$rollback_tag" || return 1
    previous="$rollback_tag"
  fi
  export YAK_AGENT_IMAGE_TAG="$tag"
  echo "Building yak-ops-agent:$tag (locked Python dependencies)..."
  if ! agent_compose build yak-ops-agent; then
    cat >&2 <<'BUILD_HELP'
Agent image build failed. The Agent no longer inherits the generic HTTP_PROXY/HTTPS_PROXY
used by the frontend build. If PyPI artifact downloads require a proxy, configure
YAK_AGENT_BUILD_HTTP_PROXY and/or YAK_AGENT_BUILD_HTTPS_PROXY in deploy/standalone/.env.
A proxy running on the Docker host must use a host-reachable address (for example,
http://host.docker.internal:7890), not 127.0.0.1 inside the build container.
BUILD_HELP
    return 1
  fi
  if ! agent_config_check; then
    echo "Agent configuration validation failed. The running Agent was not replaced." >&2
    return 1
  fi
  if ! deployment_compose up -d --no-deps --no-build gateway; then
    echo "WARNING: Gateway could not be started; continuing with the Agent container." >&2
  fi
  echo "Recreating Agent; active turns and queued messages may be interrupted."
  if agent_compose up -d --no-deps --no-build --force-recreate yak-ops-agent \
      && agent_wait; then
    printf '%s\n' "$tag" > "$AGENT_VERSION"
    touch "$AGENT_ENABLED"
    echo "Agent container is healthy and enabled."
    agent_gateway_report
    return 0
  fi

  echo "Agent deployment failed." >&2
  agent_diagnostics
  if [[ "$was_enabled" == true ]] && docker image inspect "yak-ops-agent:$previous" >/dev/null 2>&1; then
    echo "Restoring previous Agent image: $previous" >&2
    export YAK_AGENT_IMAGE_TAG="$previous"
    if agent_compose up -d --no-deps --no-build --force-recreate yak-ops-agent \
        && agent_wait; then
      printf '%s\n' "$previous" > "$AGENT_VERSION"
      touch "$AGENT_ENABLED"
      echo "Previous Agent image restored and container is healthy." >&2
      agent_gateway_report
    else
      echo "Agent rollback did not pass the health check." >&2
      agent_diagnostics
    fi
  else
    # Do not stop or remove the failed container. Keep its state and logs available
    # for diagnosis; a later start/update can replace it with --force-recreate.
    echo "No previous Agent image is available for rollback; the current container has been preserved for diagnosis." >&2
  fi
  return 1
}

agent_config_check() {
  agent_compose run --rm --no-deps --entrypoint python yak-ops-agent \
    -c 'from yak_agent.config import Settings; from yak_agent.tools.registry import load_operations; from yak_agent.tools.validation import validate_registry; from yak_agent.agent.prompt import validate_prompt_bundle; settings = Settings.load(); validate_registry(); validate_prompt_bundle(settings.prompt_dir, sorted({op.get("domain") for op in load_operations() if op.get("domain")}))'
}
