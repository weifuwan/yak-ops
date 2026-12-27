#!/usr/bin/env bash
set -Eeuo pipefail
DIST_HOME="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
FAILED=0
for service in data-service-server alert-server worker-server master-server api-server; do if ! "${DIST_HOME}/${service}/bin/stop.sh"; then FAILED=1; fi; done
exit "${FAILED}"
