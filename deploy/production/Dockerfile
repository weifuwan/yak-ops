FROM eclipse-temurin:17-jdk-jammy
ARG SERVICE
WORKDIR /opt/yak-ops
RUN apt-get update \
    && apt-get install -y --no-install-recommends bash ca-certificates curl procps sudo passwd python3 python-is-python3 \
    && rm -rf /var/lib/apt/lists/*
COPY ${SERVICE}-server/ ./
COPY conf/yak-ops_env.sh ./conf/yak-ops_env.sh
ENV LANG=C.UTF-8 \
    LC_ALL=C.UTF-8 \
    DOCKER=true \
    LOG_BASE=/var/log/yak-ops \
    YAK_OPS_SERVICE=${SERVICE}
RUN chmod 0755 ./bin/*.sh \
    && mkdir -p /var/log/yak-ops ./run \
    && test -f ./conf/application.yaml \
    && test -d ./libs
EXPOSE 12345 12346 5678 5679 1234 1235 50052 50053 50062
ENTRYPOINT ["/opt/yak-ops/bin/run.sh"]
