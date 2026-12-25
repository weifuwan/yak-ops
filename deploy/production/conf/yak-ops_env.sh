#!/usr/bin/env bash
# Shared production configuration for API, Master, Worker, Alert and schema initialization.
# Process environment variables supplied by Docker Compose or a service manager take precedence.

DATABASE="${DATABASE:-mysql}"
DB_USERNAME="${DB_USERNAME:-yak_ops}"
DB_PASSWORD="${DB_PASSWORD:-}"
if [[ -z "${DB_URL:-}" ]]; then
  case "${DATABASE}" in
    mysql) DB_URL="jdbc:mysql://127.0.0.1:3306/yak_ops?useUnicode=true&characterEncoding=UTF-8&serverTimezone=UTC&useSSL=false&allowPublicKeyRetrieval=true" ;;
    postgresql) DB_URL="jdbc:postgresql://127.0.0.1:5432/yak_ops" ;;
  esac
fi
REGISTRY_TYPE="${REGISTRY_TYPE:-jdbc}"
REGISTRY_ZOOKEEPER_NAMESPACE="${REGISTRY_ZOOKEEPER_NAMESPACE:-yak-ops}"
REGISTRY_ZOOKEEPER_CONNECT_STRING="${REGISTRY_ZOOKEEPER_CONNECT_STRING:-127.0.0.1:2181}"
MASTER_LISTEN_PORT="${MASTER_LISTEN_PORT:-5678}"
WORKER_LISTEN_PORT="${WORKER_LISTEN_PORT:-1234}"
ALERT_PORT="${ALERT_PORT:-50052}"
API_BASE_URL="${API_BASE_URL:-http://127.0.0.1:12345/yak-ops}"
SPRING_JACKSON_TIME_ZONE="${SPRING_JACKSON_TIME_ZONE:-UTC}"
LOG_BASE="${LOG_BASE:-logs}"

# Optional global or per-service JVM overrides:
# JAVA_OPTS="-Xms512m -Xmx2g"
# API_JAVA_OPTS="-Xms512m -Xmx2g"
# MASTER_JAVA_OPTS="-Xms512m -Xmx2g"
# WORKER_JAVA_OPTS="-Xms1g -Xmx4g"
# ALERT_JAVA_OPTS="-Xms256m -Xmx1g"
