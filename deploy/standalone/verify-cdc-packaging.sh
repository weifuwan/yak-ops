#!/usr/bin/env bash
set -Eeuo pipefail

LIBS_DIR="${1:?Usage: verify-cdc-packaging.sh <server-libs-directory>}"

if [[ ! -d "${LIBS_DIR}" ]]; then
    echo "Connector packaging verification failed: libs directory does not exist: ${LIBS_DIR}" >&2
    exit 1
fi

LIBS_DIR="$(cd -- "${LIBS_DIR}" && pwd)"
DISTRIBUTION_DIR="$(cd -- "$(dirname -- "${LIBS_DIR}")" && pwd)"
PLUGIN_ROOT="${DISTRIBUTION_DIR}/plugins/cdc"

if [[ ! -d "${PLUGIN_ROOT}" ]]; then
    echo "Connector packaging verification failed: plugin directory does not exist: ${PLUGIN_ROOT}" >&2
    exit 1
fi

shopt -s nullglob

single_plugin_jar() {
    local directory="$1"
    local pattern="$2"
    local label="$3"
    local matches=("${directory}"/${pattern})

    if (( ${#matches[@]} != 1 )); then
        echo "Connector packaging verification failed: expected exactly one ${label} JAR in ${directory}, found ${#matches[@]}." >&2
        exit 1
    fi

    printf '%s' "${matches[0]}"
}

MYSQL_PLUGIN_JAR="$(single_plugin_jar "${PLUGIN_ROOT}/mysql" 'yak-ops-cdc-pipeline-connector-mysql-*.jar' 'MySQL CDC plugin')"
OCEANBASE_PLUGIN_JAR="$(single_plugin_jar "${PLUGIN_ROOT}/mysql" 'yak-ops-cdc-pipeline-connector-oceanbase-*.jar' 'OceanBase CDC plugin')"
POSTGRES_PLUGIN_JAR="$(single_plugin_jar "${PLUGIN_ROOT}/postgresql" 'yak-ops-cdc-pipeline-connector-postgres-*.jar' 'PostgreSQL CDC plugin')"
# The JDBC plugin is intentionally made of exactly two sibling JARs:
# the shaded Sink/runtime artifact (including MySQL and PostgreSQL dialects) and the bounded Source SPI component.
JDBC_PLUGIN_JAR="$(single_plugin_jar "${PLUGIN_ROOT}/jdbc" 'yak-ops-cdc-pipeline-connector-jdbc-[0-9]*.jar' 'JDBC Sink/runtime plugin')"
JDBC_SOURCE_PLUGIN_JAR="$(single_plugin_jar "${PLUGIN_ROOT}/jdbc" 'yak-ops-cdc-pipeline-connector-jdbc-source-*.jar' 'JDBC source plugin component')"
JDBC_PLUGIN_JARS=("${PLUGIN_ROOT}/jdbc"/*.jar)
if (( ${#JDBC_PLUGIN_JARS[@]} != 2 )); then
    echo "Connector packaging verification failed: expected exactly 2 JDBC plugin component JARs in ${PLUGIN_ROOT}/jdbc, found ${#JDBC_PLUGIN_JARS[@]}." >&2
    printf '  %s\n' "${JDBC_PLUGIN_JARS[@]}" >&2
    exit 1
fi
DORIS_PLUGIN_JAR="$(single_plugin_jar "${PLUGIN_ROOT}/doris" 'yak-ops-cdc-pipeline-connector-doris-*.jar' 'Doris plugin')"

for plugin_jar in "${MYSQL_PLUGIN_JAR}" "${OCEANBASE_PLUGIN_JAR}" "${POSTGRES_PLUGIN_JAR}" "${JDBC_PLUGIN_JAR}" "${JDBC_SOURCE_PLUGIN_JAR}" "${DORIS_PLUGIN_JAR}"; do
    if [[ "${plugin_jar}" == *-shade.jar ]]; then
        echo "Connector packaging verification failed: expected the shaded main artifact, not an attached -shade JAR: ${plugin_jar}" >&2
        exit 1
    fi
done

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "${TMP_DIR}"' EXIT
ENTRIES_FILE="${TMP_DIR}/entries.txt"
SERVICE_FILE='META-INF/services/org.apache.flink.cdc.common.factories.Factory'
JDBC_DIALECT_SERVICE_FILE='META-INF/services/org.apache.flink.cdc.connectors.jdbc.internal.dialect.JdbcDialectFactory'

check_service_provider() {
    local jar_file="$1"
    local provider="$2"
    local extract_dir="${TMP_DIR}/$(basename -- "${jar_file}")"
    mkdir -p "${extract_dir}"

    if ! (cd "${extract_dir}" && jar xf "${jar_file}" "${SERVICE_FILE}"); then
        echo "Connector packaging verification failed: cannot extract Factory service descriptor from ${jar_file}." >&2
        exit 1
    fi

    local service_file="${extract_dir}/${SERVICE_FILE}"
    if [[ ! -f "${service_file}" ]] || ! grep -Fxq "${provider}" "${service_file}"; then
        echo "Connector packaging verification failed: ${jar_file} does not register ${provider}." >&2
        exit 1
    fi
}


check_dialect_provider() {
    local jar_file="$1"
    local provider="$2"
    local extract_dir="${TMP_DIR}/jdbc-dialects"
    mkdir -p "${extract_dir}"

    if ! (cd "${extract_dir}" && jar xf "${jar_file}" "${JDBC_DIALECT_SERVICE_FILE}"); then
        echo "Connector packaging verification failed: cannot extract JDBC dialect service descriptor from ${jar_file}." >&2
        exit 1
    fi

    local service_file="${extract_dir}/${JDBC_DIALECT_SERVICE_FILE}"
    if [[ ! -f "${service_file}" ]] || ! grep -Fxq "${provider}" "${service_file}"; then
        echo "Connector packaging verification failed: ${jar_file} does not register JDBC dialect ${provider}." >&2
        exit 1
    fi
}

check_required_class() {
    local jar_file="$1"
    local class_name="$2"

    if ! jar tf "${jar_file}" > "${ENTRIES_FILE}"; then
        echo "Connector packaging verification failed: cannot inspect ${jar_file}." >&2
        exit 1
    fi
    if ! grep -Fxq "${class_name}" "${ENTRIES_FILE}"; then
        echo "Connector packaging verification failed: ${jar_file} is missing ${class_name}." >&2
        exit 1
    fi
}

# Verify the plugin entry points and their service registrations.
check_required_class "${MYSQL_PLUGIN_JAR}" 'org/apache/flink/cdc/connectors/mysql/factory/MySqlDataSourceFactory.class'
check_service_provider "${MYSQL_PLUGIN_JAR}" 'org.apache.flink.cdc.connectors.mysql.factory.MySqlDataSourceFactory'

check_required_class "${OCEANBASE_PLUGIN_JAR}" 'org/apache/flink/cdc/connectors/oceanbase/factory/OceanBaseDataSourceFactory.class'
check_service_provider "${OCEANBASE_PLUGIN_JAR}" 'org.apache.flink.cdc.connectors.oceanbase.factory.OceanBaseDataSourceFactory'

check_required_class "${POSTGRES_PLUGIN_JAR}" 'org/apache/flink/cdc/connectors/postgres/factory/PostgresDataSourceFactory.class'
check_service_provider "${POSTGRES_PLUGIN_JAR}" 'org.apache.flink.cdc.connectors.postgres.factory.PostgresDataSourceFactory'

# The JDBC Source SPI is intentionally kept as a sibling JAR. Both JARs are
# loaded by one ConnectorPluginClassLoader for plugins/cdc/jdbc.
check_required_class "${JDBC_SOURCE_PLUGIN_JAR}" 'org/apache/flink/cdc/connectors/jdbc/factory/JdbcDataSourceFactory.class'
check_required_class "${JDBC_SOURCE_PLUGIN_JAR}" 'org/apache/flink/cdc/connectors/jdbc/source/JdbcDataSource.class'
check_required_class "${JDBC_SOURCE_PLUGIN_JAR}" 'org/apache/flink/cdc/connectors/jdbc/factory/JdbcSourceOptions.class'
check_service_provider "${JDBC_SOURCE_PLUGIN_JAR}" 'org.apache.flink.cdc.connectors.jdbc.factory.JdbcDataSourceFactory'

check_required_class "${JDBC_PLUGIN_JAR}" 'org/apache/flink/cdc/connectors/jdbc/factory/JdbcDataSinkFactory.class'
# The JDBC Sink shades only Flink JDBC Core APIs, not the all-dialect aggregate.
check_required_class "${JDBC_PLUGIN_JAR}" 'org/apache/flink/connector/jdbc/JdbcConnectionOptions.class'
check_required_class "${JDBC_PLUGIN_JAR}" 'org/apache/flink/connector/jdbc/JdbcExecutionOptions.class'
check_required_class "${JDBC_PLUGIN_JAR}" 'org/apache/flink/connector/jdbc/internal/JdbcOutputFormat.class'
check_required_class "${JDBC_PLUGIN_JAR}" 'org/apache/flink/cdc/connectors/jdbc/source/JdbcSource.class'
check_required_class "${JDBC_PLUGIN_JAR}" 'org/apache/flink/cdc/connectors/jdbc/config/JdbcSourceConfig.class'
check_service_provider "${JDBC_PLUGIN_JAR}" 'org.apache.flink.cdc.connectors.jdbc.factory.JdbcDataSinkFactory'
check_required_class "${JDBC_PLUGIN_JAR}" 'org/apache/flink/cdc/connectors/jdbc/postgres/dialect/PostgreSqlDialect.class'
check_required_class "${JDBC_PLUGIN_JAR}" 'org/postgresql/Driver.class'
check_dialect_provider "${JDBC_PLUGIN_JAR}" 'org.apache.flink.cdc.connectors.jdbc.postgres.factory.PostgreSqlJdbcDialectFactory'

check_required_class "${DORIS_PLUGIN_JAR}" 'org/apache/flink/cdc/connectors/doris/factory/DorisDataSinkFactory.class'
check_required_class "${DORIS_PLUGIN_JAR}" 'org/apache/doris/flink/sink/DorisSink.class'
check_service_provider "${DORIS_PLUGIN_JAR}" 'org.apache.flink.cdc.connectors.doris.factory.DorisDataSinkFactory'

# The MySQL plugin must contain its parser and relocated ANTLR runtime.
MYSQL_LEXER_CLASS='io/debezium/ddl/parser/mysql/generated/MySqlLexer.class'
MYSQL_DDL_PARSER_CLASS='io/debezium/connector/mysql/antlr/MySqlAntlrDdlParser.class'
MYSQL_CONNECTION_CLASS='io/debezium/connector/mysql/MySqlConnection.class'
SHADED_ANTLR_LEXER_CLASS='org/apache/flink/cdc/connectors/shaded/org/antlr/v4/runtime/Lexer.class'
RAW_ANTLR_LEXER_CLASS='org/antlr/v4/runtime/Lexer.class'

for required_class in "${MYSQL_LEXER_CLASS}" "${MYSQL_DDL_PARSER_CLASS}" "${MYSQL_CONNECTION_CLASS}" "${SHADED_ANTLR_LEXER_CLASS}"; do
    check_required_class "${MYSQL_PLUGIN_JAR}" "${required_class}"
done

if ! jar tf "${MYSQL_PLUGIN_JAR}" > "${ENTRIES_FILE}"; then
    echo "Connector packaging verification failed: cannot inspect ${MYSQL_PLUGIN_JAR}." >&2
    exit 1
fi
for phase in Snapshot Streaming; do
    for suffix in Metrics MetricsMXBean; do
        required_class="io/debezium/connector/mysql/MySql${phase}ChangeEventSource${suffix}.class"
        if ! grep -Fxq "${required_class}" "${ENTRIES_FILE}"; then
            echo "Connector packaging verification failed: ${MYSQL_PLUGIN_JAR} is missing ${required_class}." >&2
            exit 1
        fi
    done
done
if grep -Fxq "${RAW_ANTLR_LEXER_CLASS}" "${ENTRIES_FILE}"; then
    echo "Connector packaging verification failed: unrelocated ANTLR runtime found in ${MYSQL_PLUGIN_JAR}." >&2
    exit 1
fi

MYSQL_LEXER_API="$(javap -classpath "${MYSQL_PLUGIN_JAR}" io.debezium.ddl.parser.mysql.generated.MySqlLexer)"
if ! grep -Fq 'extends org.apache.flink.cdc.connectors.shaded.org.antlr.v4.runtime.Lexer' <<< "${MYSQL_LEXER_API}"; then
    echo "Connector packaging verification failed: MySqlLexer does not extend the relocated Flink CDC ANTLR Lexer." >&2
    printf '%s\n' "${MYSQL_LEXER_API}" >&2
    exit 1
fi

CONFIGURATION_CLASS='io.debezium.connector.mysql.MySqlConnection$MySqlConnectionConfiguration'
JAVAP_OUTPUT="$(javap -classpath "${MYSQL_PLUGIN_JAR}" "${CONFIGURATION_CLASS}")"
if ! grep -Fq 'io.debezium.config.Configuration, java.util.Properties' <<< "${JAVAP_OUTPUT}"; then
    echo "Connector packaging verification failed: MySqlConnectionConfiguration is missing the (Configuration, Properties) constructor." >&2
    printf '%s\n' "${JAVAP_OUTPUT}" >&2
    exit 1
fi

# The PostgreSQL implementation must remain inside its own plugin artifact.
check_required_class "${POSTGRES_PLUGIN_JAR}" 'io/debezium/connector/postgresql/PostgresConnector.class'

# Connector implementations and their plugin-private runtime artifacts must not leak into libs.
FORBIDDEN_RUNTIME_PATTERNS=(
    'yak-ops-connector-debezium-*.jar'
    'yak-ops-connector-mysql-cdc-*.jar'
    'yak-ops-connector-oceanbase-cdc-*.jar'
    'yak-ops-cdc-pipeline-connector-oceanbase-*.jar'
    'yak-ops-connector-postgres-cdc-*.jar'
    'yak-ops-cdc-base-*.jar'
    'yak-ops-cdc-pipeline-connector-mysql-*.jar'
    'yak-ops-cdc-pipeline-connector-postgres-*.jar'
    'yak-ops-cdc-pipeline-connector-jdbc-*.jar'
    'yak-ops-cdc-pipeline-connector-jdbc-core-*.jar'
    'yak-ops-cdc-pipeline-connector-jdbc-mysql-*.jar'
    'yak-ops-cdc-pipeline-connector-jdbc-postgres-*.jar'
    'yak-ops-cdc-pipeline-connector-jdbc-source-*.jar'
    'yak-ops-connector-jdbc-*.jar'
    'yak-ops-cdc-pipeline-connector-doris-*.jar'
    'debezium-api-*.jar'
    'debezium-embedded-*.jar'
    'debezium-core-*.jar'
    'debezium-ddl-parser-*.jar'
    'debezium-connector-mysql-*.jar'
    'debezium-connector-postgres-*.jar'
    'antlr4-runtime-*.jar'
    'mysql-binlog-connector-java-*.jar'
    'flink-connector-jdbc-*.jar'
    'flink-doris-connector-1.20-*.jar'
    'mysql-connector-java-*.jar'
)
# Report every leaked artifact in one run. Several patterns intentionally overlap
# (for example, the JDBC family and its individual Yak Ops modules), so de-duplicate
# paths before printing the diagnostic.
LEAKED_ARTIFACTS=()
declare -A SEEN_LEAKED_ARTIFACTS=()
for artifact_pattern in "${FORBIDDEN_RUNTIME_PATTERNS[@]}"; do
    matches=("${LIBS_DIR}"/${artifact_pattern})
    for artifact_path in "${matches[@]}"; do
        [[ -f "${artifact_path}" ]] || continue
        if [[ -z "${SEEN_LEAKED_ARTIFACTS[$artifact_path]+present}" ]]; then
            SEEN_LEAKED_ARTIFACTS["$artifact_path"]=1
            LEAKED_ARTIFACTS+=("${artifact_path}")
        fi
    done
done

if (( ${#LEAKED_ARTIFACTS[@]} > 0 )); then
    echo "Connector packaging verification failed: plugin-owned artifacts leaked into application libs:" >&2
    printf '  - %s\n' "${LEAKED_ARTIFACTS[@]}" >&2
    exit 1
fi

# JDBC Source and Sink share one isolated plugin class loader: the source SPI is a
# companion JAR, while the shaded JDBC artifact carries the Sink and source runtime.
JDBC_CATALOG_CLASS='org/apache/flink/cdc/connectors/jdbc/catalog/JdbcCatalog.class'
ABSTRACT_JDBC_CATALOG_CLASS='org/apache/flink/cdc/connectors/jdbc/catalog/AbstractJdbcCatalog.class'
JDBC_CATALOG_CLASS_NAME='org.apache.flink.cdc.connectors.jdbc.catalog.JdbcCatalog'
check_required_class "${JDBC_PLUGIN_JAR}" "${JDBC_CATALOG_CLASS}"
check_required_class "${JDBC_PLUGIN_JAR}" "${ABSTRACT_JDBC_CATALOG_CLASS}"

JDBC_CATALOG_API="$(javap -classpath "${JDBC_PLUGIN_JAR}" "${JDBC_CATALOG_CLASS_NAME}")"
if ! grep -Fq "interface ${JDBC_CATALOG_CLASS_NAME}" <<< "${JDBC_CATALOG_API}"; then
    echo "Connector packaging verification failed: ${JDBC_CATALOG_CLASS_NAME} must be the JDBC Sink API interface." >&2
    printf '%s\n' "${JDBC_CATALOG_API}" >&2
    exit 1
fi

ABSTRACT_JDBC_CATALOG_API="$(javap -classpath "${JDBC_PLUGIN_JAR}" org.apache.flink.cdc.connectors.jdbc.catalog.AbstractJdbcCatalog)"
if ! grep -Fq "implements ${JDBC_CATALOG_CLASS_NAME}" <<< "${ABSTRACT_JDBC_CATALOG_API}"; then
    echo "Connector packaging verification failed: AbstractJdbcCatalog does not implement the JDBC Sink catalog API." >&2
    printf '%s\n' "${ABSTRACT_JDBC_CATALOG_API}" >&2
    exit 1
fi

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
javac -proc:none -cp "${LIBS_DIR}/*" -d "${TMP_DIR}" "${SCRIPT_DIR}/VerifyCdcPlugins.java"
verify_args=()
if [[ "${2:-}" != "--static-only" ]]; then
    verify_args+=(--smoke)
fi
if ! java -Xmx768m -Dyak.ops.plugins.directory="${PLUGIN_ROOT}" -cp "${TMP_DIR}:${LIBS_DIR}/*" \
        VerifyCdcPlugins "${verify_args[@]}" > "${TMP_DIR}/verify.log" 2>&1; then
    cat "${TMP_DIR}/verify.log" >&2
    exit 1
fi
grep -E '^(Verified |MiniCluster verified |.* loader=.* source=)' "${TMP_DIR}/verify.log" || true

echo "Connector packaging verified: MySQL, OceanBase, PostgreSQL, JDBC (MySQL/PostgreSQL sinks) and Doris are distributed as isolated plugins; Debezium/ANTLR and connector-private JARs are absent from application libs."
