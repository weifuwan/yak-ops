#!/usr/bin/env bash
# Yak Ops StandaloneServer environment.
# Edit this file before the first start. Keep DB_PASSWORD private.

DATABASE=mysql

DB_URL="jdbc:mysql://127.0.0.1:3306/yak_ops?useUnicode=true&characterEncoding=UTF-8&serverTimezone=UTC&useSSL=false&allowPublicKeyRetrieval=true"
DB_USERNAME=yak_ops
DB_PASSWORD=CHANGE_ME

SERVER_PORT=12345
MASTER_LISTEN_PORT=5678
WORKER_LISTEN_PORT=1234
ALERT_PORT=50052

SPRING_JACKSON_TIME_ZONE=UTC
LOG_BASE=logs

# Start conservatively; increase Xmx only when the host has enough free memory.
JAVA_OPTS="-Xms512m -Xmx2g -XX:+HeapDumpOnOutOfMemoryError -XX:+ExitOnOutOfMemoryError"
