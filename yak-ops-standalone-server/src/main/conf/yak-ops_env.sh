#!/usr/bin/env bash
# Yak Ops StandaloneServer environment.
# Process environment values take precedence over these defaults.

DATABASE="${DATABASE:-mysql}"
DB_URL="${DB_URL:-jdbc:mysql://127.0.0.1:3306/yak_ops?useUnicode=true&characterEncoding=UTF-8&serverTimezone=UTC&useSSL=false&allowPublicKeyRetrieval=true}"
DB_USERNAME="${DB_USERNAME:-yak_ops}"
DB_PASSWORD="${DB_PASSWORD:-}"

SERVER_PORT="${SERVER_PORT:-12345}"
MASTER_LISTEN_PORT="${MASTER_LISTEN_PORT:-5678}"
WORKER_LISTEN_PORT="${WORKER_LISTEN_PORT:-1234}"
ALERT_PORT="${ALERT_PORT:-50052}"

SPRING_JACKSON_TIME_ZONE="${SPRING_JACKSON_TIME_ZONE:-UTC}"
LOG_BASE="${LOG_BASE:-logs}"
YAK_OPS_PLUGIN_DIR="${YAK_OPS_PLUGIN_DIR:-plugins}"
JAVA_OPTS="${JAVA_OPTS:--Xms512m -Xmx2g -XX:+HeapDumpOnOutOfMemoryError -XX:+ExitOnOutOfMemoryError}"
