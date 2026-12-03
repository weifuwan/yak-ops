#!/usr/bin/env bash
set -Eeuo pipefail

SERVER_PORT="${1:-12345}"
WEB_DIR="${2:-}"
EXPECTED_VERSION="${3:-}"
MODE="${4:-http}"
SERVER_BIND_ADDRESS="${5:-0.0.0.0}"

# Probe the address actually used by Docker's published port. A wildcard bind
# must be reached through loopback; a specific bind must use that address.
case "${SERVER_BIND_ADDRESS}" in
  ""|0.0.0.0|::)
    PROBE_ADDRESS="127.0.0.1"
    ;;
  *:*)
    PROBE_ADDRESS="[${SERVER_BIND_ADDRESS}]"
    ;;
  *)
    PROBE_ADDRESS="${SERVER_BIND_ADDRESS}"
    ;;
esac
BASE_URL="http://${PROBE_ADDRESS}:${SERVER_PORT}"
HTML_FILE=""
TEMP_HTML=""

cleanup() {
  if [[ -n "${TEMP_HTML}" ]]; then
    rm -f -- "${TEMP_HTML}"
  fi
  return 0
}
trap cleanup EXIT

if [[ -z "${WEB_DIR}" || ! -d "${WEB_DIR}" ]]; then
  echo "Frontend directory is missing: ${WEB_DIR:-<not supplied>}" >&2
  exit 10
fi

fetch_http_status() {
  local url="$1"
  local output_file="${2:-/dev/null}"
  local accept_header="${3:-*/*}"
  local attempt status

  for attempt in 1 2 3; do
    status="$(curl -sS -L --connect-timeout 3 --max-time 15 \
      -H "Accept: ${accept_header}" \
      -o "${output_file}" -w '%{http_code}' "${url}" 2>/dev/null || true)"
    [[ "${status}" =~ ^[0-9]{3}$ ]] || status="000"

    if [[ "${status}" =~ ^2[0-9]{2}$ ]]; then
      printf '%s' "${status}"
      return 0
    fi

    if [[ "${status}" =~ ^5[0-9]{2}$ || "${status}" == "000" ]]; then
      if (( attempt < 3 )); then sleep 2; fi
      continue
    fi

    printf '%s' "${status}"
    return 0
  done

  printf '%s' "${status:-000}"
}

case "${MODE}" in
  local)
    HTML_FILE="${WEB_DIR}/index.html"
    ;;
  http)
    TEMP_HTML="$(mktemp)"
    HTML_FILE="${TEMP_HTML}"
    LOGIN_URL="${BASE_URL}/yak-ops/login"
    # Simulate a browser navigation so SpaFallbackFilter serves index.html.
    # Without text/html, GET /login reaches LoginController's POST-only API and returns 405.
    LOGIN_STATUS="$(fetch_http_status "${LOGIN_URL}" "${HTML_FILE}" "text/html")"

    if [[ "${LOGIN_STATUS}" =~ ^5[0-9]{2}$ || "${LOGIN_STATUS}" == "000" ]]; then
      echo "Gateway/backend is unavailable while checking ${LOGIN_URL} (HTTP ${LOGIN_STATUS})." >&2
      echo "This is an upstream availability failure, not evidence that the frontend build is invalid." >&2
      exit 20
    fi

    if [[ ! "${LOGIN_STATUS}" =~ ^2[0-9]{2}$ ]]; then
      echo "Login page returned HTTP ${LOGIN_STATUS}: ${LOGIN_URL}" >&2
      exit 30
    fi
    ;;
  *)
    echo "Unsupported check mode: ${MODE}. Expected local or http." >&2
    exit 10
    ;;
esac

if [[ ! -s "${HTML_FILE}" ]] || ! grep -qi '<html' "${HTML_FILE}"; then
  echo "Frontend index is missing or does not look like an HTML document: ${HTML_FILE}" >&2
  [[ "${MODE}" == "local" ]] && exit 10 || exit 30
fi

if [[ -n "${EXPECTED_VERSION}" ]] \
    && ! grep -Fq "/assets/${EXPECTED_VERSION}/" "${HTML_FILE}"; then
  echo "Frontend index does not reference the expected asset release ${EXPECTED_VERSION}." >&2
  [[ "${MODE}" == "local" ]] && exit 10 || exit 30
fi

mapfile -t ASSET_REFS < <(
  grep -oE '(src|href)="[^"]+\.(js|css)(\?[^"]*)?"' "${HTML_FILE}" \
    | sed -E 's/^[^"]*"//; s/"$//' || true
)

if (( ${#ASSET_REFS[@]} == 0 )); then
  echo "Frontend HTML does not reference any JavaScript or CSS assets." >&2
  [[ "${MODE}" == "local" ]] && exit 10 || exit 30
fi

for asset_ref in "${ASSET_REFS[@]}"; do
  asset_ref="${asset_ref%%\?*}"

  case "${asset_ref}" in
    http://*|https://*)
      continue
      ;;
    /yak-ops/*)
      local_asset="${WEB_DIR}/${asset_ref#/yak-ops/}"
      ;;
    /*)
      local_asset="${WEB_DIR}/${asset_ref#/}"
      ;;
    *)
      local_asset="${WEB_DIR}/${asset_ref#./}"
      ;;
  esac

  if [[ "${local_asset}" == *"/../"* || "${local_asset}" == *"/.." ]]; then
    echo "Frontend asset path escapes the web directory: ${asset_ref}" >&2
    [[ "${MODE}" == "local" ]] && exit 10 || exit 30
  fi

  if [[ ! -s "${local_asset}" ]]; then
    echo "Frontend build is missing the referenced asset: ${local_asset}" >&2
    [[ "${MODE}" == "local" ]] && exit 10 || exit 30
  fi

  if [[ "${MODE}" == "http" ]]; then
    case "${asset_ref}" in
      http://*|https://*) asset_url="${asset_ref}" ;;
      /*) asset_url="${BASE_URL}${asset_ref}" ;;
      *) asset_url="${BASE_URL}/yak-ops/${asset_ref#./}" ;;
    esac

    ASSET_STATUS="$(fetch_http_status "${asset_url}")"
    if [[ "${ASSET_STATUS}" =~ ^5[0-9]{2}$ || "${ASSET_STATUS}" == "000" ]]; then
      echo "Gateway/backend failed while checking frontend asset ${asset_url} (HTTP ${ASSET_STATUS})." >&2
      exit 20
    fi
    if [[ ! "${ASSET_STATUS}" =~ ^2[0-9]{2}$ ]]; then
      echo "Frontend asset returned HTTP ${ASSET_STATUS}: ${asset_url}" >&2
      exit 30
    fi
  fi
done

if [[ "${MODE}" == "local" ]]; then
  echo "Frontend build is valid: index.html and ${#ASSET_REFS[@]} referenced JavaScript/CSS asset(s) exist locally."
else
  echo "Frontend page and ${#ASSET_REFS[@]} static asset reference(s) are responding."
fi
