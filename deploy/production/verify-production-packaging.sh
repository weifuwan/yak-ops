#!/usr/bin/env bash
set -Eeuo pipefail
DIST_DIR="${1:?Usage: verify-production-packaging.sh <production-distribution-directory>}"
[[ -d "${DIST_DIR}" ]] || { echo "Production distribution directory not found: ${DIST_DIR}" >&2; exit 1; }
DIST_DIR="$(cd -- "${DIST_DIR}" && pwd)"
DEPLOY_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
fail() { echo "Production packaging verification failed: $*" >&2; exit 1; }
shopt -s nullglob
declare -A SERVICE_ARTIFACTS=(
  [api]="yak-ops-api" [master]="yak-ops-master" [worker]="yak-ops-worker" [alert]="yak-ops-alert-server"
  [data-service]="yak-ops-data-service-server"
)
FORBIDDEN_PATTERNS=(
  'yak-ops-connector-oceanbase-cdc-*.jar' 'yak-ops-cdc-pipeline-connector-oceanbase-*.jar'
  'yak-ops-connector-debezium-*.jar' 'yak-ops-connector-mysql-cdc-*.jar' 'yak-ops-connector-postgres-cdc-*.jar'
  'yak-ops-cdc-base-*.jar' 'yak-ops-cdc-pipeline-connector-mysql-*.jar' 'yak-ops-cdc-pipeline-connector-postgres-*.jar'
  'yak-ops-cdc-pipeline-connector-jdbc-*.jar' 'yak-ops-cdc-pipeline-connector-jdbc-core-*.jar'
  'yak-ops-cdc-pipeline-connector-jdbc-mysql-*.jar' 'yak-ops-cdc-pipeline-connector-jdbc-postgres-*.jar' 'yak-ops-cdc-pipeline-connector-jdbc-source-*.jar'
  'yak-ops-connector-jdbc-*.jar' 'yak-ops-cdc-pipeline-connector-doris-*.jar'
  'debezium-api-*.jar' 'debezium-embedded-*.jar' 'debezium-core-*.jar' 'debezium-ddl-parser-*.jar'
  'debezium-connector-mysql-*.jar' 'debezium-connector-postgres-*.jar' 'antlr4-runtime-*.jar'
  'mysql-binlog-connector-java-*.jar' 'flink-connector-jdbc*.jar' 'flink-doris-connector-1.20-*.jar' 'mysql-connector-java-*.jar'
)
for service in api master worker alert data-service; do
  case "${service}" in api) directory=api-server ;; master) directory=master-server ;; worker) directory=worker-server ;; alert) directory=alert-server ;; data-service) directory=data-service-server ;; esac
  SERVICE_DIR="${DIST_DIR}/${directory}"
  LIBS_DIR="${SERVICE_DIR}/libs"
  [[ -f "${SERVICE_DIR}/conf/application.yaml" ]] || fail "${directory}/conf/application.yaml is missing"
  [[ -f "${SERVICE_DIR}/conf/logback-spring.xml" ]] || fail "${directory}/conf/logback-spring.xml is missing"
  [[ -x "${SERVICE_DIR}/bin/run.sh" ]] || fail "${directory}/bin/run.sh is missing or not executable"
  [[ -d "${LIBS_DIR}" ]] || fail "${directory}/libs is missing"
  service_jars=( "${LIBS_DIR}/${SERVICE_ARTIFACTS[$service]}"-*.jar )
  (( ${#service_jars[@]} > 0 )) || fail "${directory} server JAR is missing"
  runtime_jars=( "${LIBS_DIR}"/*.jar )
  (( ${#runtime_jars[@]} > 0 )) || fail "${directory}/libs contains no runtime JARs"
  for pattern in "${FORBIDDEN_PATTERNS[@]}"; do
    leaked=( "${LIBS_DIR}"/${pattern} )
    for artifact in "${leaked[@]}"; do
      [[ -f "${artifact}" ]] || continue
      fail "CDC plugin-owned artifact leaked into ${directory}/libs: ${artifact##*/}"
    done
  done
done
[[ -f "${DIST_DIR}/api-server/web/index.html" ]] || fail "API Web UI is missing"
[[ -x "${DIST_DIR}/bin/init-schema.sh" ]] || fail "bin/init-schema.sh is missing"
[[ -x "${DIST_DIR}/bin/start-all.sh" ]] || fail "bin/start-all.sh is missing"
[[ -f "${DIST_DIR}/conf/yak-ops_env.sh" ]] || fail "shared conf/yak-ops_env.sh is missing"
[[ -x "${DIST_DIR}/tools/bin/init-schema.sh" ]] || fail "tools/bin/init-schema.sh is missing"
[[ -d "${DIST_DIR}/tools/sql" ]] || fail "tools/sql is missing"
[[ -f "${DIST_DIR}/docker/Dockerfile" ]] || fail "Dockerfile is missing"
for config in compose.yaml nginx.conf.template; do
  cmp -s "${DEPLOY_DIR}/production/${config}" "${DIST_DIR}/docker/${config}" \
    || fail "docker/${config} is missing or differs from deploy/production/${config}"
done
[[ -f "${DIST_DIR}/.env.example" ]] || fail ".env.example is missing"
[[ -f "${DIST_DIR}/LICENSE" ]] || fail "LICENSE is missing"
[[ -f "${DIST_DIR}/NOTICE" ]] || fail "NOTICE is missing"
[[ -d "${DIST_DIR}/licenses" ]] || fail "third-party licenses directory is missing"
for directory in api-server master-server worker-server; do
  compgen -G "${DIST_DIR}/${directory}/libs/yak-ops-task-data-sync-*.jar" >/dev/null || fail "${directory} is missing the Data Sync task provider"
  bash "${DEPLOY_DIR}/standalone/verify-flink-runtime-packaging.sh" "${DIST_DIR}/${directory}/libs"
done
for directory in api-server worker-server; do
  service_dir="${DIST_DIR}/${directory}"
  echo "Checking CDC connector discovery in ${directory}..."
  verify_args=()
  if [[ "${directory}" == api-server ]]; then
    verify_args+=(--static-only)
  fi
  bash "${DEPLOY_DIR}/standalone/verify-cdc-packaging.sh" "${service_dir}/libs" "${verify_args[@]}"
  java -Dyak.ops.plugins.directory="${service_dir}/plugins/cdc" \
    -cp "${service_dir}/libs/*" "${DEPLOY_DIR}/production/VerifyConnectorOptions.java" \
    || fail "${directory} cannot load the packaged Data Sync connector options"
done
echo "Production packaging verified: API, Master, Worker, Alert, Data Service, Docker configuration, UI, tools, licenses, Flink runtime and isolated CDC plugins."
