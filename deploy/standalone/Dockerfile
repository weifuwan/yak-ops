FROM node:22-bookworm-slim AS ui-builder
WORKDIR /workspace/yak-ops-ui
COPY yak-ops-ui/ ./
# Persist npm's package-download cache across image builds.
RUN --mount=type=cache,id=yak-ops-npm-cache,target=/root/.npm,sharing=locked \
    npm ci
# Keep dependency installation cached while giving each production release its own asset directory.
ARG YAK_OPS_ASSET_VERSION
ENV YAK_OPS_ASSET_VERSION=${YAK_OPS_ASSET_VERSION}
# Pass the release id explicitly to Vite and fail the image build if versioned assets are not emitted.
RUN set -eu; \
    if [ -z "${YAK_OPS_ASSET_VERSION}" ]; then \
      echo "YAK_OPS_ASSET_VERSION build argument is required for standalone frontend builds." >&2; \
      exit 1; \
    fi; \
    echo "Building Yak Ops frontend asset release: ${YAK_OPS_ASSET_VERSION}"; \
    YAK_OPS_ASSET_VERSION="${YAK_OPS_ASSET_VERSION}" npm run build; \
    if [ ! -d "dist/assets/${YAK_OPS_ASSET_VERSION}" ] \
      || ! find "dist/assets/${YAK_OPS_ASSET_VERSION}" -type f -print -quit | grep -q .; then \
      echo "Vite did not emit the expected versioned asset directory: dist/assets/${YAK_OPS_ASSET_VERSION}" >&2; \
      echo "Actual dist asset layout:" >&2; \
      find dist -maxdepth 3 -type f -print | head -80 >&2 || true; \
      exit 1; \
    fi

FROM maven:3.9.9-eclipse-temurin-17 AS server-builder
ARG MAVEN_OPTS
WORKDIR /workspace
# Use the Aliyun public mirror for Maven Central dependencies and plugins.
COPY deploy/standalone/maven-settings.xml /root/.m2/settings.xml
COPY . .
COPY --from=ui-builder /workspace/yak-ops-ui/dist /workspace/yak-ops-ui/dist
# Persist Maven's local repository across image builds.
RUN --mount=type=cache,id=yak-ops-maven-cache,target=/root/.m2/repository,sharing=locked \
    MAVEN_OPTS="${MAVEN_OPTS}" mvn -B -s /root/.m2/settings.xml -Pstaging -Dmaven.test.skip=true \
      -pl yak-ops-standalone-server -am clean package \
    && bash deploy/standalone/verify-cdc-packaging.sh \
      /workspace/yak-ops-standalone-server/target/standalone-server/libs \
    && bash deploy/standalone/verify-flink-runtime-packaging.sh \
      /workspace/yak-ops-standalone-server/target/standalone-server/libs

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
