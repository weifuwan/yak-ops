#!/usr/bin/env bash
set -Eeuo pipefail
DIST_HOME="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
FAILED=0
for service in api-server master-server worker-server alert-server data-service-server; do if ! "${DIST_HOME}/${service}/bin/status.sh"; then FAILED=1; fi; done
exit "${FAILED}"
