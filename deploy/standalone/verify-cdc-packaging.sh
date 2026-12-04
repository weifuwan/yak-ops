#!/usr/bin/env bash
set -Eeuo pipefail

LIBS_DIR="${1:?Usage: verify-cdc-packaging.sh <standalone-libs-directory>}"

if [[ ! -d "${LIBS_DIR}" ]]; then
    echo "CDC packaging verification failed: libs directory does not exist: ${LIBS_DIR}" >&2
    exit 1
fi

shopt -s nullglob
MYSQL_PIPELINE_JARS=("${LIBS_DIR}"/yak-ops-cdc-pipeline-connector-mysql-*.jar)
if (( ${#MYSQL_PIPELINE_JARS[@]} != 1 )); then
    echo "CDC packaging verification failed: expected exactly one MySQL pipeline connector JAR in ${LIBS_DIR}, found ${#MYSQL_PIPELINE_JARS[@]}." >&2
    exit 1
fi

MYSQL_PIPELINE_JAR="${MYSQL_PIPELINE_JARS[0]}"
if [[ "${MYSQL_PIPELINE_JAR}" == *-shade.jar ]]; then
    echo "CDC packaging verification failed: expected the shaded MySQL pipeline as the primary artifact, but found the attached -shade classifier: ${MYSQL_PIPELINE_JAR}" >&2
    exit 1
fi

ENTRIES_FILE="$(mktemp)"
trap 'rm -f "${ENTRIES_FILE}"' EXIT

if ! jar tf "${MYSQL_PIPELINE_JAR}" > "${ENTRIES_FILE}"; then
    echo "CDC packaging verification failed: cannot inspect ${MYSQL_PIPELINE_JAR}" >&2
    exit 1
fi

MYSQL_CONNECTION_CLASS="io/debezium/connector/mysql/MySqlConnection.class"
if ! grep -Fxq "${MYSQL_CONNECTION_CLASS}" "${ENTRIES_FILE}"; then
    echo "CDC packaging verification failed: ${MYSQL_PIPELINE_JAR} is missing ${MYSQL_CONNECTION_CLASS}; the standalone package must use the shaded MySQL pipeline main artifact." >&2
    exit 1
fi

CONFIGURATION_CLASS='io.debezium.connector.mysql.MySqlConnection$MySqlConnectionConfiguration'
JAVAP_OUTPUT="$(javap -classpath "${MYSQL_PIPELINE_JAR}" "${CONFIGURATION_CLASS}")"
if ! grep -Fq 'io.debezium.config.Configuration, java.util.Properties' <<< "${JAVAP_OUTPUT}"; then
    echo "CDC packaging verification failed: the shaded MySqlConnectionConfiguration is missing the (Configuration, Properties) constructor." >&2
    printf '%s\n' "${JAVAP_OUTPUT}" >&2
    exit 1
fi

DUPLICATE_CLASS_PATTERN='^io/debezium/connector/mysql/MySqlConnection(\$[^/]+)?\.class$'
for jar_file in "${LIBS_DIR}"/*.jar; do
    [[ -f "${jar_file}" ]] || continue
    [[ "${jar_file}" == "${MYSQL_PIPELINE_JAR}" ]] && continue

    if ! jar tf "${jar_file}" > "${ENTRIES_FILE}"; then
        echo "CDC packaging verification failed: cannot inspect ${jar_file}" >&2
        exit 1
    fi

    if grep -Eq "${DUPLICATE_CLASS_PATTERN}" "${ENTRIES_FILE}"; then
        echo "CDC packaging verification failed: duplicate MySqlConnection classes found in ${jar_file}." >&2
        grep -E "${DUPLICATE_CLASS_PATTERN}" "${ENTRIES_FILE}" >&2 || true
        exit 1
    fi
done

# The JDBC Source and Sink must not define the same catalog class in separate JARs.
# The source catalog lives under .source.catalog; the only class with this FQN
# in the runtime distribution must be the JDBC Sink API interface from jdbc-core.
JDBC_CATALOG_CLASS='org/apache/flink/cdc/connectors/jdbc/catalog/JdbcCatalog.class'
JDBC_CATALOG_CLASS_NAME='org.apache.flink.cdc.connectors.jdbc.catalog.JdbcCatalog'
ABSTRACT_JDBC_CATALOG_CLASS='org/apache/flink/cdc/connectors/jdbc/catalog/AbstractJdbcCatalog.class'
JDBC_CATALOG_JARS=()

for jar_file in "${LIBS_DIR}"/*.jar; do
    [[ -f "${jar_file}" ]] || continue

    if ! jar tf "${jar_file}" > "${ENTRIES_FILE}"; then
        echo "CDC packaging verification failed: cannot inspect ${jar_file}" >&2
        exit 1
    fi

    if grep -Fxq "${JDBC_CATALOG_CLASS}" "${ENTRIES_FILE}"; then
        JDBC_CATALOG_JARS+=("${jar_file}")
    fi
done

if (( ${#JDBC_CATALOG_JARS[@]} != 1 )); then
    echo "CDC packaging verification failed: expected exactly one ${JDBC_CATALOG_CLASS} definition in standalone libs, found ${#JDBC_CATALOG_JARS[@]}." >&2
    printf '  %s\n' "${JDBC_CATALOG_JARS[@]}" >&2
    exit 1
fi

JDBC_CATALOG_JAR="${JDBC_CATALOG_JARS[0]}"
if ! jar tf "${JDBC_CATALOG_JAR}" | grep -Fxq "${ABSTRACT_JDBC_CATALOG_CLASS}"; then
    echo "CDC packaging verification failed: ${JDBC_CATALOG_JAR} contains ${JDBC_CATALOG_CLASS}, but not its matching AbstractJdbcCatalog implementation." >&2
    exit 1
fi

JDBC_CATALOG_API="$(javap -classpath "${JDBC_CATALOG_JAR}" "${JDBC_CATALOG_CLASS_NAME}")"
if ! grep -Fq "interface ${JDBC_CATALOG_CLASS_NAME}" <<< "${JDBC_CATALOG_API}"; then
    echo "CDC packaging verification failed: ${JDBC_CATALOG_CLASS_NAME} must be the JDBC Sink interface, not a JDBC Source implementation." >&2
    printf '%s\n' "${JDBC_CATALOG_API}" >&2
    exit 1
fi

ABSTRACT_JDBC_CATALOG_API="$(javap -classpath "${JDBC_CATALOG_JAR}" org.apache.flink.cdc.connectors.jdbc.catalog.AbstractJdbcCatalog)"
if ! grep -Fq "implements ${JDBC_CATALOG_CLASS_NAME}" <<< "${ABSTRACT_JDBC_CATALOG_API}"; then
    echo "CDC packaging verification failed: AbstractJdbcCatalog does not implement the packaged JDBC Sink catalog interface." >&2
    printf '%s\n' "${ABSTRACT_JDBC_CATALOG_API}" >&2
    exit 1
fi

echo "CDC packaging verified: the MySQL pipeline main JAR contains the JDBC-properties-aware MySqlConnection implementation, with no duplicate copy in standalone libs and an isolated JDBC Source/Sink catalog API."
