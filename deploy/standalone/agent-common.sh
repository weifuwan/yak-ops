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

agent_gateway_check() {
  local port
  port="$(deployment_env SERVER_PORT)"
  port="${port:-12345}"
  curl -fsS --max-time 5 "http://127.0.0.1:$port/yak-ops/agent-api/health" >/dev/null 2>&1
}

agent_wait() {
  local elapsed=0 id health
  while (( elapsed < ${YAK_AGENT_HEALTH_TIMEOUT:-180} )); do
    id="$(agent_compose ps -a -q yak-ops-agent 2>/dev/null || true)"
    if [[ -n "$id" ]]; then
      health="$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$id" 2>/dev/null || true)"
      case "$health" in
        healthy) if agent_gateway_check; then return 0; fi ;;
        unhealthy|exited|dead|removing) return 1 ;;
      esac
    fi
    sleep 3
    elapsed=$((elapsed + 3))
  done
  return 1
}

agent_diagnostics() {
  local id
  echo "---- Agent diagnostics ----" >&2
  agent_compose ps -a yak-ops-agent >&2 || true
  id="$(agent_compose ps -a -q yak-ops-agent 2>/dev/null | head -n 1 || true)"
  if [[ -n "$id" ]]; then
    docker inspect --format 'Container={{.Name}} State={{.State.Status}} ExitCode={{.State.ExitCode}} OOMKilled={{.State.OOMKilled}} Error={{.State.Error}} Health={{if .State.Health}}{{.State.Health.Status}}{{else}}not-configured{{end}}' "$id" >&2 || true
  fi
  echo "---- Last 100 Agent log lines ----" >&2
  agent_compose logs --tail=100 yak-ops-agent >&2 || true
  if agent_gateway_check; then
    echo "Agent gateway: healthy" >&2
  else
    echo "Agent gateway: unavailable" >&2
  fi
  echo "--------------------------" >&2
}

agent_wait_or_report() {
  if agent_wait; then
    return 0
  fi
  echo "Agent did not become healthy through the production gateway." >&2
  agent_diagnostics
  return 1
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
  deployment_compose up -d --no-deps --no-build gateway || return 1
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
  local id state health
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
  if agent_gateway_check; then
    echo "Agent gateway: healthy"
  elif [[ -f "$AGENT_ENABLED" ]]; then
    echo "Agent gateway: unavailable"
  else
    echo "Agent gateway: inactive (Agent disabled)"
  fi
}

agent_deploy() {
  local tag="$1" previous was_enabled=false rollback_tag=""
  agent_config_precheck || return 1
  previous="$(deployment_current_tag yak-ops-agent yak-ops-agent "$AGENT_VERSION")"
  [[ -f "$AGENT_ENABLED" ]] && was_enabled=true
  if [[ -z "$(deployment_compose ps -q gateway)" ]]; then
    echo "The production gateway is not running. Run yak-ops-update once to migrate the deployment." >&2
    return 1
  fi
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
  deployment_compose up -d --no-deps --no-build gateway || return 1
  echo "Recreating Agent; active turns and queued messages may be interrupted."
  if agent_compose up -d --no-deps --no-build --force-recreate yak-ops-agent \
      && agent_wait; then
    printf '%s\n' "$tag" > "$AGENT_VERSION"
    touch "$AGENT_ENABLED"
    echo "Agent is healthy through the production gateway."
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
      echo "Previous Agent image restored." >&2
    else
      echo "Agent rollback did not pass the health check." >&2
      agent_diagnostics
    fi
  else
    # Keep the failed container and its logs for diagnosis. The next start/update
    # uses --force-recreate and can replace it without losing the diagnostic record.
    agent_compose stop yak-ops-agent || true
  fi
  return 1
}

agent_config_check() {
  agent_compose run --rm --no-deps --entrypoint python yak-ops-agent \
    -c 'from yak_agent.config import Settings; from yak_agent.tools.registry import load_operations; from yak_agent.tools.validation import validate_registry; from yak_agent.agent.prompt import validate_prompt_bundle; settings = Settings.load(); validate_registry(); validate_prompt_bundle(settings.prompt_dir, sorted({op.get("domain") for op in load_operations() if op.get("domain")}))'
}
