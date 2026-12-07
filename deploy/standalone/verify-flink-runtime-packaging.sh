#!/usr/bin/env bash
set -Eeuo pipefail

LIBS_DIR="${1:?Usage: verify-flink-runtime-packaging.sh <server-libs-directory>}"

fail() {
    echo "Flink runtime packaging verification failed: $*" >&2
    exit 1
}

[[ -d "${LIBS_DIR}" ]] || fail "libs directory does not exist: ${LIBS_DIR}"
LIBS_DIR="$(cd -- "${LIBS_DIR}" && pwd)"

shopt -s nullglob
CONNECTOR_BASE_JARS=("${LIBS_DIR}"/flink-connector-base-*.jar)
(( ${#CONNECTOR_BASE_JARS[@]} == 1 )) || fail "expected exactly one flink-connector-base JAR in ${LIBS_DIR}, found ${#CONNECTOR_BASE_JARS[@]}"

CONNECTOR_BASE_JAR="${CONNECTOR_BASE_JARS[0]}"
EXPECTED_JAR="${LIBS_DIR}/flink-connector-base-1.20.3.jar"
[[ "${CONNECTOR_BASE_JAR}" == "${EXPECTED_JAR}" ]] || fail "expected Flink 1.20.3, found ${CONNECTOR_BASE_JAR##*/}"

TMP_ENTRIES="$(mktemp)"
trap 'rm -f "${TMP_ENTRIES}"' EXIT
jar tf "${CONNECTOR_BASE_JAR}" > "${TMP_ENTRIES}" || fail "cannot inspect ${CONNECTOR_BASE_JAR##*/}"

REQUIRED_CLASS='org/apache/flink/connector/base/source/reader/RecordEmitter.class'
grep -Fxq "${REQUIRED_CLASS}" "${TMP_ENTRIES}" || fail "${CONNECTOR_BASE_JAR##*/} does not contain ${REQUIRED_CLASS}"

echo "Flink runtime packaging verified: ${CONNECTOR_BASE_JAR##*/} provides RecordEmitter."
