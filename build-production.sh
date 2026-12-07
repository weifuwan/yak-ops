#!/usr/bin/env bash
set -Eeuo pipefail
ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
UI_DIR="${ROOT_DIR}/yak-ops-ui"
UI_DIST="${UI_DIR}/dist"
VERSION="$(sed -n 's/^[[:space:]]*<version>\([^<]*\)<\/version>.*/\1/p' "${ROOT_DIR}/pom.xml" | head -n 1)"
if [[ -z "${VERSION}" ]]; then echo "Unable to determine Yak Ops version from pom.xml." >&2; exit 1; fi
if ! command -v node >/dev/null 2>&1 || ! command -v npm >/dev/null 2>&1; then echo "Node.js 22.13+ and npm are required to build the Yak Ops UI." >&2; exit 1; fi
node -e '
const [major, minor] = process.versions.node.split(".").map(Number);
if (major < 22 || (major === 22 && minor < 13)) {
  console.error("Yak Ops UI requires Node.js >=22.13; found " + process.versions.node);
  process.exit(1);
}
'
if [[ -x "${ROOT_DIR}/mvnw" ]]; then MVN="${ROOT_DIR}/mvnw"
elif command -v mvn >/dev/null 2>&1; then MVN="$(command -v mvn)"
else echo "Maven Wrapper or Maven is required." >&2; exit 1; fi

MAVEN_SETTINGS="${ROOT_DIR}/.mvn/settings.xml"
if [[ ! -f "${MAVEN_SETTINGS}" ]]; then
  echo "Maven settings file not found: ${MAVEN_SETTINGS}" >&2
  exit 1
fi

echo "[1/4] Installing UI dependencies and building the frontend..."
(cd "${UI_DIR}" && npm ci && npm run build)
[[ -f "${UI_DIST}/index.html" ]] || { echo "Frontend build did not produce ${UI_DIST}/index.html." >&2; exit 1; }

echo "[2/4] Building API, Master, Worker, Alert and distribution tools..."
echo "Using Maven mirror settings: ${MAVEN_SETTINGS}"
(cd "${ROOT_DIR}" && "${MVN}" -s "${MAVEN_SETTINGS}" -B -Pstaging,production -Dmaven.test.skip=true -pl yak-ops-dist -am clean package)

DIST_DIR="${ROOT_DIR}/yak-ops-dist/target/yak-ops-${VERSION}-bin"
ARCHIVE="${ROOT_DIR}/yak-ops-dist/target/yak-ops-${VERSION}-bin.tar.gz"
[[ -d "${DIST_DIR}" && -f "${ARCHIVE}" ]] || {
  echo "Production distribution was not assembled at the expected path." >&2
  echo "Expected directory: ${DIST_DIR}" >&2
  echo "Expected archive:   ${ARCHIVE}" >&2
  exit 1
}
echo "[3/4] Verifying service and CDC packaging..."
bash "${ROOT_DIR}/deploy/production/verify-production-packaging.sh" "${DIST_DIR}"
echo "[4/4] Production distribution is ready:"
echo "  Directory: ${DIST_DIR}"
echo "  Archive:   ${ARCHIVE}"
