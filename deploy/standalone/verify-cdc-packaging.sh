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

POSTGRES_PIPELINE_JARS=("${LIBS_DIR}"/yak-ops-cdc-pipeline-connector-postgres-*.jar)
if (( ${#POSTGRES_PIPELINE_JARS[@]} != 1 )); then
    echo "CDC packaging verification failed: expected exactly one PostgreSQL pipeline connector JAR in ${LIBS_DIR}, found ${#POSTGRES_PIPELINE_JARS[@]}." >&2
    exit 1
fi

POSTGRES_PIPELINE_JAR="${POSTGRES_PIPELINE_JARS[0]}"
if [[ "${POSTGRES_PIPELINE_JAR}" == *-shade.jar ]]; then
    echo "CDC packaging verification failed: expected the shaded PostgreSQL pipeline as the primary artifact, but found the attached -shade classifier: ${POSTGRES_PIPELINE_JAR}" >&2
    exit 1
fi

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

# The MySQL pipeline must contain the DDL parser and its relocated ANTLR runtime.
MYSQL_LEXER_CLASS='io/debezium/ddl/parser/mysql/generated/MySqlLexer.class'
MYSQL_DDL_PARSER_CLASS='io/debezium/connector/mysql/antlr/MySqlAntlrDdlParser.class'
SHADED_ANTLR_LEXER_CLASS='org/apache/flink/cdc/connectors/shaded/org/antlr/v4/runtime/Lexer.class'
RAW_ANTLR_LEXER_CLASS='org/antlr/v4/runtime/Lexer.class'

for required_class in "${MYSQL_LEXER_CLASS}" "${MYSQL_DDL_PARSER_CLASS}" "${SHADED_ANTLR_LEXER_CLASS}"; do
    if ! grep -Fxq "${required_class}" "${ENTRIES_FILE}"; then
        echo "CDC packaging verification failed: ${MYSQL_PIPELINE_JAR} is missing required shaded MySQL parser class ${required_class}." >&2
        exit 1
    fi
done

MYSQL_LEXER_API="$(javap -classpath "${MYSQL_PIPELINE_JAR}" io.debezium.ddl.parser.mysql.generated.MySqlLexer)"
if ! grep -Fq 'extends org.apache.flink.cdc.connectors.shaded.org.antlr.v4.runtime.Lexer' <<< "${MYSQL_LEXER_API}"; then
    echo "CDC packaging verification failed: MySqlLexer does not extend the relocated Flink CDC ANTLR Lexer." >&2
    printf '%s\n' "${MYSQL_LEXER_API}" >&2
    exit 1
fi

if ! jar tf "${POSTGRES_PIPELINE_JAR}" > "${ENTRIES_FILE}"; then
    echo "CDC packaging verification failed: cannot inspect ${POSTGRES_PIPELINE_JAR}" >&2
    exit 1
fi
if ! grep -Fxq 'io/debezium/connector/postgresql/PostgresConnector.class' "${ENTRIES_FILE}"; then
    echo "CDC packaging verification failed: ${POSTGRES_PIPELINE_JAR} is missing the PostgreSQL connector implementation." >&2
    exit 1
fi

# Restore the MySQL entry list for the existing MySqlConnection checks below.
if ! jar tf "${MYSQL_PIPELINE_JAR}" > "${ENTRIES_FILE}"; then
    echo "CDC packaging verification failed: cannot inspect ${MYSQL_PIPELINE_JAR}" >&2
    exit 1
fi

# These original artifacts are already embedded by the shaded source pipeline JARs.
# Keeping them in libs reintroduces duplicate, unrelocated Debezium/ANTLR classes.
FORBIDDEN_RUNTIME_PATTERNS=(
    'yak-ops-connector-debezium-*.jar'
    'yak-ops-connector-mysql-cdc-*.jar'
    'yak-ops-connector-postgres-cdc-*.jar'
    'debezium-api-*.jar'
    'debezium-embedded-*.jar'
    'debezium-core-*.jar'
    'debezium-ddl-parser-*.jar'
    'debezium-connector-mysql-*.jar'
    'debezium-connector-postgres-*.jar'
    'antlr4-runtime-*.jar'
    'mysql-binlog-connector-java-*.jar'
)
for artifact_pattern in "${FORBIDDEN_RUNTIME_PATTERNS[@]}"; do
    matches=("${LIBS_DIR}"/${artifact_pattern})
    if (( ${#matches[@]} > 0 )); then
        echo "CDC packaging verification failed: original runtime artifact must not be present in standalone libs: ${matches[0]}" >&2
        exit 1
    fi
done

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

# Ensure MySQL parser classes are provided only by the shaded MySQL pipeline,
# and that the unrelocated ANTLR runtime is absent from the complete standalone classpath.
MYSQL_LEXER_JARS=()
MYSQL_DDL_PARSER_JARS=()
POSTGRES_CONNECTOR_JARS=()

for jar_file in "${LIBS_DIR}"/*.jar; do
    [[ -f "${jar_file}" ]] || continue

    if ! jar tf "${jar_file}" > "${ENTRIES_FILE}"; then
        echo "CDC packaging verification failed: cannot inspect ${jar_file}" >&2
        exit 1
    fi

    if grep -Fxq "${RAW_ANTLR_LEXER_CLASS}" "${ENTRIES_FILE}"; then
        echo "CDC packaging verification failed: unrelocated ANTLR runtime found in ${jar_file}." >&2
        exit 1
    fi

    if grep -Fxq "${MYSQL_LEXER_CLASS}" "${ENTRIES_FILE}"; then
        MYSQL_LEXER_JARS+=("${jar_file}")
    fi

    if grep -Fxq "${MYSQL_DDL_PARSER_CLASS}" "${ENTRIES_FILE}"; then
        MYSQL_DDL_PARSER_JARS+=("${jar_file}")
    fi

    if grep -Fxq 'io/debezium/connector/postgresql/PostgresConnector.class' "${ENTRIES_FILE}"; then
        POSTGRES_CONNECTOR_JARS+=("${jar_file}")
    fi
done

if (( ${#MYSQL_LEXER_JARS[@]} != 1 )) || [[ "${MYSQL_LEXER_JARS[0]:-}" != "${MYSQL_PIPELINE_JAR}" ]]; then
    echo "CDC packaging verification failed: MySqlLexer must exist only in the shaded MySQL pipeline JAR." >&2
    printf '  %s\n' "${MYSQL_LEXER_JARS[@]}" >&2
    exit 1
fi

if (( ${#MYSQL_DDL_PARSER_JARS[@]} != 1 )) || [[ "${MYSQL_DDL_PARSER_JARS[0]:-}" != "${MYSQL_PIPELINE_JAR}" ]]; then
    echo "CDC packaging verification failed: MySqlAntlrDdlParser must exist only in the shaded MySQL pipeline JAR." >&2
    printf '  %s\n' "${MYSQL_DDL_PARSER_JARS[@]}" >&2
    exit 1
fi

if (( ${#POSTGRES_CONNECTOR_JARS[@]} != 1 )) || [[ "${POSTGRES_CONNECTOR_JARS[0]:-}" != "${POSTGRES_PIPELINE_JAR}" ]]; then
    echo "CDC packaging verification failed: PostgresConnector must exist only in the shaded PostgreSQL pipeline JAR." >&2
    printf '  %s\n' "${POSTGRES_CONNECTOR_JARS[@]}" >&2
    exit 1
fi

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
if ! jar tf "${JDBC_CATALOG_JAR}" > "${ENTRIES_FILE}"; then
    echo "CDC packaging verification failed: cannot inspect ${JDBC_CATALOG_JAR}" >&2
    exit 1
fi
if ! grep -Fxq "${ABSTRACT_JDBC_CATALOG_CLASS}" "${ENTRIES_FILE}"; then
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

echo "CDC packaging verified: shaded MySQL/PostgreSQL pipeline artifacts are isolated from raw Debezium/ANTLR dependencies, MySqlLexer uses the relocated ANTLR runtime, and the JDBC Source/Sink catalog API is isolated."
