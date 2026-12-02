# syntax=docker/dockerfile:1.7

FROM node:22-bookworm-slim AS ui-builder
WORKDIR /workspace/yak-ops-ui
COPY yak-ops-ui/ ./
RUN --mount=type=cache,target=/root/.npm npm ci \
    && npm run build

FROM maven:3.9.9-eclipse-temurin-17 AS server-builder
ARG MAVEN_OPTS
WORKDIR /workspace
COPY . .
COPY --from=ui-builder /workspace/yak-ops-ui/dist /workspace/yak-ops-ui/dist
RUN --mount=type=cache,target=/root/.m2 \
    MAVEN_OPTS="${MAVEN_OPTS}" mvn -B -Pstaging -Dmaven.test.skip=true \
      -pl yak-ops-standalone-server -am clean package

# Yak Ops uses sudo/useradd inside the container for Linux tenant execution.
FROM eclipse-temurin:17-jdk-jammy AS runtime
ENV LANG=C.UTF-8 \
    LC_ALL=C.UTF-8 \
    LOG_BASE=/var/log/yak-ops

RUN apt-get update \
    && apt-get install -y --no-install-recommends \
       bash ca-certificates curl procps sudo passwd python3 python-is-python3 \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /opt/yak-ops
COPY --from=server-builder /workspace/yak-ops-standalone-server/target/standalone-server/ ./
COPY deploy/standalone/docker-entrypoint.sh /usr/local/bin/yak-ops-entrypoint
RUN chmod 0755 /usr/local/bin/yak-ops-entrypoint \
    && mkdir -p /data /var/log/yak-ops

EXPOSE 12345
ENTRYPOINT ["/usr/local/bin/yak-ops-entrypoint"]
