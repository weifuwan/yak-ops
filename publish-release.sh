#!/usr/bin/env bash
set -Eeuo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
RELEASE_DIR="${YAK_OPS_RELEASE_DIR:-/opt/release}"
KEEP_VERSIONS="${YAK_OPS_RELEASE_KEEP_VERSIONS:-2}"
VERSION="${1:-$(sed -n 's/^[[:space:]]*<version>\([^<]*\)<\/version>.*/\1/p' "${ROOT_DIR}/pom.xml" | head -n 1)}"
ARCHIVE="${ROOT_DIR}/yak-ops-dist/target/yak-ops-${VERSION}-bin.tar.gz"
TAG="v${VERSION}"
STAGE_DIR=""
BACKUP_DIR=""
TARGET_PUBLISHED="false"
PUBLISHED="false"

fail() {
  echo "ERROR: $*" >&2
  exit 1
}

[[ "${VERSION}" =~ ^[0-9]+(\.[0-9]+){1,3}$ ]] || fail "Invalid version '${VERSION}'. Expected a numeric version such as 2.0.2."
[[ "${KEEP_VERSIONS}" =~ ^[1-9][0-9]*$ ]] || fail "YAK_OPS_RELEASE_KEEP_VERSIONS must be a positive integer."
[[ -f "${ARCHIVE}" && -s "${ARCHIVE}" ]] || fail "Release archive not found: ${ARCHIVE}"
command -v python3 >/dev/null 2>&1 || fail "python3 is required."
command -v sha256sum >/dev/null 2>&1 || fail "sha256sum is required."
command -v flock >/dev/null 2>&1 || fail "flock is required."

mkdir -p "${RELEASE_DIR}"
[[ -f "${RELEASE_DIR}/releases.json" ]] || fail "Release manifest not found: ${RELEASE_DIR}/releases.json"

exec 9>"${RELEASE_DIR}/.publish-release.lock"
flock -n 9 || fail "Another release publication is already running."

STAGE_DIR="$(mktemp -d "${RELEASE_DIR}/.v${VERSION}.staging.XXXXXX")"
BACKUP_DIR="${RELEASE_DIR}/.v${VERSION}.backup.$$"
cleanup() {
  if [[ -n "${STAGE_DIR}" && -d "${STAGE_DIR}" ]]; then
    rm -rf -- "${STAGE_DIR}"
  fi
  if [[ "${PUBLISHED}" != "true" && "${TARGET_PUBLISHED}" == "true" ]]; then
    rm -rf -- "${RELEASE_DIR}/${TAG}"
    if [[ -n "${BACKUP_DIR}" && -d "${BACKUP_DIR}" ]]; then
      mv -- "${BACKUP_DIR}" "${RELEASE_DIR}/${TAG}" || true
    fi
  elif [[ "${PUBLISHED}" == "true" && -n "${BACKUP_DIR}" && -d "${BACKUP_DIR}" ]]; then
    rm -rf -- "${BACKUP_DIR}"
  fi
}
trap cleanup EXIT

echo "[1/5] Validating release archive..."
gzip -t "${ARCHIVE}"
cp -- "${ARCHIVE}" "${STAGE_DIR}/yak-ops-${VERSION}-bin.tar.gz"
(
  cd "${STAGE_DIR}"
  sha256sum "yak-ops-${VERSION}-bin.tar.gz" > SHA256SUMS
  sha256sum -c SHA256SUMS
  chmod 0644 "yak-ops-${VERSION}-bin.tar.gz" SHA256SUMS
)
chmod 0755 "${STAGE_DIR}"
chmod 0755 "${RELEASE_DIR}"

echo "[2/5] Publishing package files..."
if [[ -d "${RELEASE_DIR}/${TAG}" ]]; then
  mv -- "${RELEASE_DIR}/${TAG}" "${BACKUP_DIR}"
fi
mv -- "${STAGE_DIR}" "${RELEASE_DIR}/${TAG}"
STAGE_DIR=""
TARGET_PUBLISHED="true"

echo "[3/5] Updating releases.json..."
YAK_RELEASE_VERSION="${VERSION}" YAK_RELEASE_DIR="${RELEASE_DIR}" YAK_RELEASE_KEEP="${KEEP_VERSIONS}" python3 <<'PY'
import json
import os
import tempfile
from datetime import datetime, timezone
from pathlib import Path

release_dir = Path(os.environ["YAK_RELEASE_DIR"])
version = os.environ["YAK_RELEASE_VERSION"]
keep = int(os.environ["YAK_RELEASE_KEEP"])
manifest = release_dir / "releases.json"

with manifest.open("r", encoding="utf-8") as stream:
    data = json.load(stream)

releases = data.get("releases")
if not isinstance(releases, list):
    raise SystemExit("Invalid releases.json: expected a 'releases' array.")

package_name = f"yak-ops-{version}-bin.tar.gz"
package_path = release_dir / f"v{version}" / package_name
if not package_path.is_file():
    raise SystemExit(f"Published package is missing: {package_path}")

existing = next((item for item in releases if item.get("version") == version), {})
entry = dict(existing)
entry.update({
    "tag": f"v{version}",
    "version": version,
    "name": existing.get("name") or f"Yak Ops v{version}",
    "notesUrl": existing.get("notesUrl") or f"https://github.com/weifuwan/yak-ops/releases/tag/v{version}",
    "sourceUrl": existing.get("sourceUrl") or f"https://github.com/weifuwan/yak-ops/archive/refs/tags/v{version}.tar.gz",
    "publishedAt": existing.get("publishedAt") or datetime.now(timezone.utc).strftime("%Y-%m-%d"),
    "packageName": package_name,
    "packageUrl": f"/releases/v{version}/{package_name}",
    "packageSize": package_path.stat().st_size,
    "checksumUrl": f"/releases/v{version}/SHA256SUMS",
})

def version_key(item):
    return tuple(int(part) for part in item.get("version", "0").split("."))

releases = [item for item in releases if item.get("version") != version]
releases.append(entry)
releases.sort(key=version_key, reverse=True)
data["releases"] = releases[:keep]

fd, temporary = tempfile.mkstemp(prefix=".releases.", suffix=".json", dir=release_dir)
try:
    with os.fdopen(fd, "w", encoding="utf-8") as stream:
        json.dump(data, stream, ensure_ascii=False, indent=2)
        stream.write("\n")
        stream.flush()
        os.fsync(stream.fileno())
    os.chmod(temporary, 0o644)
    os.replace(temporary, manifest)
    os.chmod(manifest, 0o644)
except Exception:
    try:
        os.unlink(temporary)
    except FileNotFoundError:
        pass
    raise

print("Retained versions: " + ", ".join(item["version"] for item in data["releases"]))
PY

PUBLISHED="true"

echo "[4/5] Removing packages outside the retained version list..."
python3 - "${RELEASE_DIR}" "${KEEP_VERSIONS}" <<'PY'
import json
import re
import shutil
import sys
from pathlib import Path

release_dir = Path(sys.argv[1])
keep = int(sys.argv[2])
with (release_dir / "releases.json").open("r", encoding="utf-8") as stream:
    data = json.load(stream)
retained = {f"v{item['version']}" for item in data["releases"]}

for path in release_dir.iterdir():
    if path.is_dir() and re.fullmatch(r"v[0-9]+(?:\.[0-9]+){1,3}", path.name) and path.name not in retained:
        shutil.rmtree(path)
        print(f"Removed old release: {path.name}")
PY

echo "[5/5] Verifying published files..."
(
  cd "${RELEASE_DIR}/${TAG}"
  sha256sum -c SHA256SUMS
)
python3 -m json.tool "${RELEASE_DIR}/releases.json" >/dev/null
find "${RELEASE_DIR}" -mindepth 1 -maxdepth 2 -type f ! -name '.publish-release.lock' -printf '%p (%s bytes)\n' | sort

echo
echo "Yak Ops v${VERSION} published successfully."
echo "Release directory: ${RELEASE_DIR}/${TAG}"
echo "Manifest:          ${RELEASE_DIR}/releases.json"
