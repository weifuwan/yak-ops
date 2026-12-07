#!/usr/bin/env bash
set -Eeuo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
UI_DIR="${ROOT_DIR}/yak-ops-ui"
UI_DIST="${UI_DIR}/dist"
SERVER_TARGET="${ROOT_DIR}/yak-ops-standalone-server/target"
DISTRIBUTION_DIR="${SERVER_TARGET}/standalone-server"

if ! command -v node >/dev/null 2>&1 || ! command -v npm >/dev/null 2>&1; then
  echo "Node.js 22.13+ and npm are required to build the Yak Ops UI." >&2
  exit 1
fi

node -e '
const [major, minor] = process.versions.node.split(".").map(Number);
if (major < 22 || (major === 22 && minor < 13)) {
  console.error("Yak Ops UI requires Node.js >=22.13; found " + process.versions.node);
  process.exit(1);
}
'

echo "[1/3] Installing UI dependencies and building the frontend..."
(
  cd "${UI_DIR}"
  npm ci
  npm run build
)

if [[ ! -f "${UI_DIST}/index.html" ]]; then
  echo "Frontend build did not produce ${UI_DIST}/index.html." >&2
  exit 1
fi

if [[ -x "${ROOT_DIR}/mvnw" ]]; then
  MVN="${ROOT_DIR}/mvnw"
elif command -v mvn >/dev/null 2>&1; then
  MVN="$(command -v mvn)"
else
  echo "Maven Wrapper or Maven is required." >&2
  exit 1
fi

MAVEN_SETTINGS="${ROOT_DIR}/.mvn/settings.xml"
if [[ ! -f "${MAVEN_SETTINGS}" ]]; then
  echo "Maven settings file not found: ${MAVEN_SETTINGS}" >&2
  exit 1
fi

# Keep downloaded dependencies between builds. Defaults intentionally reuse the
# standard root caches already populated on Linux build hosts.
NPM_CACHE_DIR="${YAK_OPS_NPM_CACHE:-${HOME}/.npm}"
MAVEN_REPO_DIR="${YAK_OPS_MAVEN_REPO:-${HOME}/.m2/repository}"
mkdir -p "${NPM_CACHE_DIR}" "${MAVEN_REPO_DIR}"

echo "[1/3] Installing UI dependencies and building the frontend..."
echo "Using persistent npm cache: ${NPM_CACHE_DIR}"
(
  cd "${UI_DIR}"
  npm ci --prefer-offline --no-audit --no-fund --cache "${NPM_CACHE_DIR}"
  npm run build
)

echo "[2/3] Building StandaloneServer and all runtime modules..."
echo "Using Maven mirror settings: ${MAVEN_SETTINGS}"
echo "Using persistent Maven repository: ${MAVEN_REPO_DIR}"
(
  cd "${ROOT_DIR}"
  "${MVN}" -s "${MAVEN_SETTINGS}" -Dmaven.repo.local="${MAVEN_REPO_DIR}" -Pstaging -Dmaven.test.skip=true -pl yak-ops-standalone-server -am clean package
)

if [[ ! -f "${DISTRIBUTION_DIR}/conf/application.yaml" ]]; then
  echo "StandaloneServer distribution was not assembled at ${DISTRIBUTION_DIR}." >&2
  exit 1
fi
if [[ ! -f "${DISTRIBUTION_DIR}/web/index.html" ]]; then
  echo "StandaloneServer distribution is missing web/index.html." >&2
  exit 1
fi
if ! compgen -G "${DISTRIBUTION_DIR}/libs/*.jar" >/dev/null; then
  echo "StandaloneServer distribution is missing runtime JARs." >&2
  exit 1
fi
if [[ ! -d "${DISTRIBUTION_DIR}/plugins" ]]; then
  echo "StandaloneServer distribution is missing the connector plugins directory." >&2
  exit 1
fi

echo "Verifying isolated connector plugin packaging..."
bash "${ROOT_DIR}/deploy/standalone/verify-cdc-packaging.sh" "${DISTRIBUTION_DIR}/libs"

VERSION="$(sed -n 's/^[[:space:]]*<version>\([^<]*\)<\/version>.*/\1/p' "${ROOT_DIR}/pom.xml" | head -n 1)"
ARCHIVE="${SERVER_TARGET}/standalone-server-${VERSION}.tar.gz"

echo "[3/3] Creating distribution archive..."
tar -czf "${ARCHIVE}" -C "${SERVER_TARGET}" standalone-server

echo "Build completed:"
echo "  Directory: ${DISTRIBUTION_DIR}"
echo "  Archive:   ${ARCHIVE}"
