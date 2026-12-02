#!/usr/bin/env bash
set -Eeuo pipefail

INSTALL_DIR="/opt/yak-ops"
REPO_URL="https://github.com/weifuwan/yak-ops.git"

if [[ "${EUID}" -ne 0 ]]; then
  echo "Run the installer as root, for example:" >&2
  echo "curl -fsSL https://raw.githubusercontent.com/weifuwan/yak-ops/main/deploy/standalone/install.sh | sudo bash" >&2
  exit 1
fi

if [[ "${1:-}" != "--local" ]]; then
  if [[ ! -f /etc/os-release ]]; then
    echo "Cannot identify this Linux distribution." >&2
    exit 1
  fi
  # shellcheck source=/dev/null
  source /etc/os-release
  case "${ID:-}" in
    ubuntu|debian) ;;
    *)
      echo "Automatic Docker installation currently supports Ubuntu and Debian; found ${ID:-unknown}." >&2
      exit 1
      ;;
  esac

  apt-get update
  apt-get install -y ca-certificates curl git openssl util-linux

  if ! command -v docker >/dev/null 2>&1 || ! docker compose version >/dev/null 2>&1; then
    echo "Installing Docker Engine and the Compose plugin..."
    curl -fsSL https://get.docker.com -o /tmp/yak-ops-get-docker.sh
    sh /tmp/yak-ops-get-docker.sh
    rm -f /tmp/yak-ops-get-docker.sh
  fi

  if command -v systemctl >/dev/null 2>&1; then
    systemctl enable --now docker
  fi

  git_retry() {
    local attempt
    for attempt in 1 2 3; do
      if git -c http.version=HTTP/1.1 \
          -c http.maxRequests=1 \
          -c http.lowSpeedLimit=1 \
          -c http.lowSpeedTime=300 \
          -C "${INSTALL_DIR}" "$@"; then
        return 0
      fi
      echo "Git operation failed (attempt ${attempt}/3)." >&2
      if (( attempt < 3 )); then
        sleep $((attempt * 5))
      fi
    done
    return 1
  }

  clone_with_retry() {
    local attempt
    for attempt in 1 2 3; do
      if [[ -e "${INSTALL_DIR}" ]]; then
        if [[ -d "${INSTALL_DIR}" && -z "$(ls -A "${INSTALL_DIR}")" ]]; then
          rmdir "${INSTALL_DIR}"
        else
          echo "${INSTALL_DIR} is not empty; refusing to overwrite it." >&2
          return 1
        fi
      fi

      echo "Cloning Yak Ops main branch (attempt ${attempt}/3)..."
      if git -c http.version=HTTP/1.1 \
          -c http.maxRequests=1 \
          -c http.lowSpeedLimit=1 \
          -c http.lowSpeedTime=300 \
          clone --depth 1 --single-branch --branch main "${REPO_URL}" "${INSTALL_DIR}"; then
        return 0
      fi

      echo "Git clone was interrupted; removing the incomplete checkout before retrying." >&2
      rm -rf -- "${INSTALL_DIR}"
      if (( attempt < 3 )); then
        sleep $((attempt * 10))
      fi
    done

    echo "Unable to clone Yak Ops after three attempts. Check outbound HTTPS access to github.com and retry." >&2
    return 1
  }

  if [[ -d "${INSTALL_DIR}/.git" ]]; then
    ORIGIN="$(git -C "${INSTALL_DIR}" remote get-url origin)"
    if [[ "${ORIGIN}" != *"weifuwan/yak-ops"* ]]; then
      echo "${INSTALL_DIR} already contains a different Git repository: ${ORIGIN}" >&2
      exit 1
    fi

    if ! git -C "${INSTALL_DIR}" rev-parse --verify HEAD >/dev/null 2>&1; then
      EXTRA_CONTENT="$(find "${INSTALL_DIR}" -mindepth 1 -maxdepth 1 ! -name .git -print -quit)"
      if [[ -n "${EXTRA_CONTENT}" ]]; then
        echo "The Git checkout is incomplete, but it also contains non-Git files. Refusing to delete ${INSTALL_DIR}." >&2
        exit 1
      fi
      echo "Found an incomplete Git clone from an interrupted installation; removing it safely."
      rm -rf -- "${INSTALL_DIR}"
      clone_with_retry
    else
      if ! git -C "${INSTALL_DIR}" diff --quiet || ! git -C "${INSTALL_DIR}" diff --cached --quiet; then
        echo "The existing repository has local tracked changes. Commit or revert them before installing." >&2
        exit 1
      fi
      git_retry fetch --prune origin main
      git_retry checkout main
      git_retry pull --ff-only origin main
    fi
  else
    if [[ -e "${INSTALL_DIR}" ]]; then
      if [[ -d "${INSTALL_DIR}" && -z "$(ls -A "${INSTALL_DIR}")" ]]; then
        rmdir "${INSTALL_DIR}"
      else
        echo "${INSTALL_DIR} exists but is not a Yak Ops Git checkout." >&2
        exit 1
      fi
    fi
    clone_with_retry
  fi

  exec bash "${INSTALL_DIR}/deploy/standalone/install.sh" --local
fi

DEPLOY_DIR="${INSTALL_DIR}/deploy/standalone"
ENV_FILE="${DEPLOY_DIR}/.env"

mkdir -p "${DEPLOY_DIR}/data/app" "${DEPLOY_DIR}/data/logs" \
  "${DEPLOY_DIR}/data/web" "${DEPLOY_DIR}/data/frontend-backups"

if [[ ! -f "${ENV_FILE}" ]]; then
  DB_PASSWORD="$(openssl rand -hex 24)"
  MYSQL_ROOT_PASSWORD="$(openssl rand -hex 24)"
  umask 077
  cat > "${ENV_FILE}" <<EOF
YAK_OPS_IMAGE_TAG=latest
SERVER_BIND_ADDRESS=0.0.0.0
SERVER_PORT=12345
MYSQL_DATABASE=yak_ops
DB_USERNAME=yak_ops
DB_PASSWORD=${DB_PASSWORD}
MYSQL_ROOT_PASSWORD=${MYSQL_ROOT_PASSWORD}
SPRING_JACKSON_TIME_ZONE=UTC
JAVA_OPTS="-Xms512m -Xmx2g -XX:+HeapDumpOnOutOfMemoryError -XX:+ExitOnOutOfMemoryError"
HTTP_PROXY=
HTTPS_PROXY=
MAVEN_OPTS=
NO_PROXY=localhost,127.0.0.1,mysql
EOF
  chmod 0600 "${ENV_FILE}"
  echo "Generated database credentials in ${ENV_FILE}."
else
  chmod 0600 "${ENV_FILE}"
  echo "Keeping existing deployment configuration: ${ENV_FILE}"
fi

install_command() {
  local command_name="$1"
  local script_name="$2"
  cat > "/usr/local/bin/${command_name}" <<EOF
#!/usr/bin/env bash
set -Eeuo pipefail
if [[ "\${EUID}" -eq 0 ]]; then
  exec bash "${DEPLOY_DIR}/${script_name}" "\$@"
fi
exec sudo bash "${DEPLOY_DIR}/${script_name}" "\$@"
EOF
  chmod 0755 "/usr/local/bin/${command_name}"
}

install_command yak-ops-update update.sh
install_command yak-ops-update-frontend update-frontend.sh
install_command yak-ops-logs logs.sh
install_command yak-ops-status status.sh
install_command yak-ops-restart restart.sh
install_command yak-ops-stop stop.sh
install_command yak-ops-start start.sh

echo
echo "Yak Ops Docker deployment is ready to build."
echo "Install directory: ${INSTALL_DIR}"
echo "Configuration:     ${ENV_FILE}"
echo
bash "${DEPLOY_DIR}/update.sh"
