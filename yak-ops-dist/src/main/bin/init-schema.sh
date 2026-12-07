#!/usr/bin/env bash
set -Eeuo pipefail
DIST_HOME="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
exec "${DIST_HOME}/tools/bin/init-schema.sh" "$@"
