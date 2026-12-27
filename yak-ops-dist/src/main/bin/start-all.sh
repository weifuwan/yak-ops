#!/usr/bin/env bash
set -Eeuo pipefail
DIST_HOME="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
for service in api-server master-server worker-server alert-server data-service-server; do "${DIST_HOME}/${service}/bin/start.sh"; done
