#!/usr/bin/env bash
set -Eeuo pipefail

SERVER_PORT="${1:-12345}"
BASE_URL="http://127.0.0.1:${SERVER_PORT}"
HTML_FILE="$(mktemp)"
trap 'rm -f "${HTML_FILE}"' EXIT

if ! curl -fsSL --max-time 15 "${BASE_URL}/yak-ops/login" -o "${HTML_FILE}"; then
  echo "Frontend page check failed: ${BASE_URL}/yak-ops/login" >&2
  exit 1
fi

if ! grep -qi '<html' "${HTML_FILE}"; then
  echo "Frontend response does not look like an HTML document." >&2
  exit 1
fi

mapfile -t ASSET_REFS < <(
  grep -oE '(src|href)="[^"]+\.(js|css)(\?[^"]*)?"' "${HTML_FILE}" \
    | sed -E 's/^[^"]*"//; s/"$//'
)

if (( ${#ASSET_REFS[@]} == 0 )); then
  echo "Frontend HTML does not reference any JavaScript or CSS assets." >&2
  exit 1
fi

for asset_ref in "${ASSET_REFS[@]}"; do
  asset_ref="${asset_ref%%\?*}"
  case "${asset_ref}" in
    http://*|https://*) asset_url="${asset_ref}" ;;
    /*) asset_url="${BASE_URL}${asset_ref}" ;;
    *) asset_url="${BASE_URL}/yak-ops/${asset_ref#./}" ;;
  esac

  if ! curl -fsS --max-time 15 -o /dev/null "${asset_url}"; then
    echo "Frontend asset check failed: ${asset_url}" >&2
    exit 1
  fi
done

echo "Frontend page and ${#ASSET_REFS[@]} static asset reference(s) are responding."
