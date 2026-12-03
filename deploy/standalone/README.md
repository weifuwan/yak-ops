# Yak Ops StandaloneServer - Docker deployment

The recommended cloud-server deployment is Docker Compose. The application image is built from the current GitHub `main` branch on the server. Node.js, Maven, and the JDK are only required inside Docker build stages; they do not need to be installed on the host.

## First installation

Supported host operating systems: Ubuntu and Debian.

Run this once on the cloud server:

```bash
curl -fsSL https://raw.githubusercontent.com/weifuwan/yak-ops/main/deploy/standalone/install.sh | sudo bash
```

The installer:

1. Installs Git, curl, util-linux, and Docker Engine/Compose if they are missing.
2. Clones `weifuwan/yak-ops` into `/opt/yak-ops` and checks out `main`.
3. Generates strong MySQL credentials in `deploy/standalone/.env`.
4. Creates persistent application-data, log, frontend, and frontend-backup directories.
5. Builds the frontend and Java backend inside Docker.
6. Starts MySQL, Yak Ops and the gateway, then waits for the application HTTP readiness check.
7. Installs the `yak-ops-*` management commands in `/usr/local/bin`.
8. Leaves the optional Python Data Agent disabled; it is not built until explicitly enabled.

The installer preserves an existing `.env`; it never replaces configured database passwords on a subsequent run.

## Update after GitHub main changes

The normal update command is:

```bash
yak-ops-update
```

It fetches the latest `main`, builds a new image tagged with the Git commit, recreates the services, and waits for the HTTP readiness check. If the new application image fails its HTTP readiness check, the script attempts to restore the previous application image.

The update does not run `docker compose down -v`, remove the MySQL volume, or overwrite the environment file.

For frontend-only changes, use:

```bash
yak-ops-update-frontend
```

This command fetches the latest `main`, checks that the existing Java container and Nginx gateway are healthy, builds only the `ui-builder` stage, and publishes the generated files to `deploy/standalone/data/web`. Each deployment writes hashed assets under `assets/<git-commit>/`, so a new release never overwrites files referenced by an already-open browser tab. The new asset directory is staged and renamed atomically; `index.html` is switched only after all assets and public files have been copied. The publisher retains the newest three release directories plus any versions referenced by the current and retained backup indexes, then removes older unused releases and legacy root-level Vite assets when safe. It reuses the persistent `yak-ops-npm-cache`, does not run Maven, does not recreate the application container, and does not restart the Java process. The updater validates the local HTML and every referenced JS/CSS file before publishing, then checks the login page and assets through Nginx. A gateway/backend 5xx or connection failure is reported as an upstream availability problem and does **not** roll back the newly published frontend; the published version is recorded in `data/frontend-version`, while the last end-to-end verified version is recorded separately in `data/frontend-verified-version`. A local artifact error aborts before publication; an HTTP 4xx/static-resource error after publication restores the previous `index.html`. In the frontend-only command, exit status `2` specifically means the new release was published but could not be verified through the gateway; inspect the printed diagnostics and rerun the command after the backend/gateway is healthy. Each release checksum is stored at `data/frontend-backups/<git-commit>/manifest.sha256`.

Use this command for frontend changes that remain compatible with the currently deployed backend. If a frontend change depends on new or changed backend APIs, use the full `yak-ops-update` command instead.

The frontend-only command requires the persistent web-directory mount introduced by this deployment version. Existing installations must perform this one-time migration first:

```bash
cd /opt/yak-ops
sudo git pull --ff-only origin main
sudo bash deploy/standalone/install.sh --local
```

This preserves the existing `.env`, MySQL volume, application data, and logs. It performs one full build and recreates the application container once to attach the persistent web directory. After that migration, `yak-ops-update-frontend` does not restart the application.

## Management commands

| Command | Action |
|---|---|
| `yak-ops-update` | Fetch latest main, rebuild backend and frontend, then update Agent if enabled |
| `yak-ops-update-frontend` | Build and publish only the frontend; no Java or Agent restart |
| `yak-ops-status` | Show core services, Agent desired/runtime state, and gateway health |
| `yak-ops-logs` | Follow application and Agent logs |
| `yak-ops-restart` | Restart Java and gateway, and recreate the enabled Agent; MySQL is not restarted |
| `yak-ops-start` | Start core services and every enabled optional service |
| `yak-ops-stop` | Stop all services while preserving optional-service enablement |


## URLs and ports

- Web UI: `http://SERVER_IP:12345/yak-ops/login` (the context root redirects here)
- API context: `http://SERVER_IP:12345/yak-ops/`
- Health: `http://127.0.0.1:12345/yak-ops/actuator/health`

Only the gateway HTTP port is published. MySQL is private to the Compose network and is not exposed on the public host interface.

Set `SERVER_BIND_ADDRESS=127.0.0.1` in `.env` if the application should only be reachable through a reverse proxy on the same host.

## Persistent data

All state that must survive an application image update is stored outside the application container:

| Host path / Docker volume | Content |
|---|---|
| `deploy/standalone/data/app` | Yak Ops resource files and task working/temp files |
| `deploy/standalone/data/logs` | Application and task logs |
| `deploy/standalone/data/web` | Persistent frontend files mounted read-only at `/opt/yak-ops/web` |
| `deploy/standalone/data/frontend-backups` | Previous frontend entry pages and per-release SHA-256 manifests |
| `deploy/standalone/data/frontend-version` | Frontend release currently published to the persistent web directory |
| `deploy/standalone/data/frontend-verified-version` | Last frontend release verified end-to-end through the gateway |
| `deploy/standalone/data/agent` | Agent sessions, memory, and audit records |
| `deploy/standalone/data/agent-enabled` | Persistent desired-state marker for automatic Agent startup |
| `deploy/standalone/data/agent-version` | Last successfully deployed Agent image tag |
| `deploy/standalone/.env.agent` | Private Agent model and feature configuration |
| Docker volume `yak-ops-mysql-data` | MySQL database files |
| `deploy/standalone/.env` | Database credentials and deployment settings |

Do not delete these paths or run `docker compose down -v` unless you intentionally want to remove persistent database data.

## Configuration

Edit the environment file:

```bash
sudo nano /opt/yak-ops/deploy/standalone/.env
```

Important settings:

- `SERVER_PORT`: application HTTP port (default `12345`)
- `SERVER_BIND_ADDRESS`: host bind address (default `0.0.0.0`)
- `JAVA_OPTS`: JVM heap and runtime options (default max heap `2g`)
- `SPRING_JACKSON_TIME_ZONE`: application timezone
- `HTTP_PROXY` / `HTTPS_PROXY`: optional build-time proxy for the frontend/npm build; not reused by the Python Agent
- `YAK_AGENT_BUILD_HTTP_PROXY` / `YAK_AGENT_BUILD_HTTPS_PROXY`: optional, Agent-only proxy for locked Python dependency downloads; leave empty for direct access
- `YAK_AGENT_PIP_INDEX_URL`: pip index used only to bootstrap the pinned uv installer (defaults to the Aliyun PyPI mirror)
- `MAVEN_OPTS`: optional Java proxy properties for Maven, e.g. `-Dhttps.proxyHost=host.docker.internal -Dhttps.proxyPort=7890 -Dhttp.proxyHost=host.docker.internal -Dhttp.proxyPort=7890`

After changing settings, apply them with `yak-ops-update`.

The installer generates `DB_PASSWORD` and `MYSQL_ROOT_PASSWORD`. Keep this file private (mode 0600). Do not commit it or paste its contents into tickets or chat. Changing the password in this file alone does not rotate a password already initialized in MySQL; rotate the database account and the application setting together.

## Task execution environment

The application image includes JDK 17, Python 3 (with the `python` command), Bash, procps, and sudo. The container runs as root *inside the container* because Yak Ops creates Linux tenant accounts and switches task processes with sudo. It is not run with Docker privileged mode and does not mount the host Docker socket. Do not add a Docker socket mount.

## Maven dependency mirror

The Docker Maven build uses the Aliyun public Maven mirror for requests addressed to Maven Central. This applies to normal dependencies and Maven plugins, and is scoped to the Docker build; the project POM files and developers' local Maven settings are unchanged.

The production Docker build sets `-Dmaven.test.skip=true`. The PostgreSQL source connector explicitly generates its `tests` classifier JAR even when test compilation is skipped, so downstream reactor modules can resolve the test-only dependency without trying to download it from a remote repository. This does not execute tests or add test classes to the runtime distribution.

Configuration: `deploy/standalone/maven-settings.xml`.

## Persistent build dependency caches

The Dockerfile uses BuildKit cache mounts with stable IDs:

| Cache ID | Cached content |
|---|---|
| `yak-ops-npm-cache` | npm package tarballs and metadata from `/root/.npm` |
| `yak-ops-maven-cache` | Maven dependencies and plugins from `/root/.m2/repository` |

These caches are maintained by Docker BuildKit, not by the Yak Ops application container. They survive application image rebuilds, container recreation, and normal `yak-ops-update` runs. `npm ci` still recreates `node_modules`, and Maven still recompiles the application; the caches avoid downloading unchanged packages again. Newly added or changed dependency versions are downloaded as needed.

The caches are separate from the MySQL volume and application-data directories. They can be reclaimed by Docker/BuildKit garbage collection or explicit builder-prune commands; avoid running `docker builder prune` or broad Docker cleanup commands if you want to retain warm build caches.

The Dockerfile intentionally omits a remote `# syntax=docker/dockerfile:...` frontend declaration. It uses the BuildKit frontend bundled with Docker, avoiding an additional Docker Hub pull just to parse the Dockerfile.

## Build behavior

A full `yak-ops-update` builds:

1. UI with Node.js 22.
2. Backend with Maven and JDK 17 using the `staging` profile.
3. StandaloneServer assembly with its runtime JARs and UI assets.
4. A new runtime image containing the assembled distribution.

A `yak-ops-update-frontend` build targets only the first Dockerfile stage (`ui-builder`). It reuses the same BuildKit npm cache, exports `dist/`, and publishes the static files to the persistent host directory. It never enters the Maven stage.

The host only needs Docker Engine, the Compose plugin, Git, and network access to GitHub, Docker image registries, npm, and Maven repositories during the build.

If the build container cannot access npm or Maven repositories, configure `HTTP_PROXY` and `HTTPS_PROXY` in the deployment environment file with an address reachable from Docker build containers. Maven may also need Java proxy properties in `MAVEN_OPTS` (see the configuration section). A proxy bound only to host loopback may need to listen on a host-reachable interface.

## Docker daemon image-pull proxy

The shell's `HTTP_PROXY` / `HTTPS_PROXY` variables and Git's proxy setting do not automatically configure Docker Engine. Docker image pulls (including the Node.js, Maven, and JDK base images) are performed by the Docker daemon/BuildKit, so they need their own reachable proxy configuration if Docker Hub is inaccessible directly.

Before building, verify the registry path:

```bash
docker pull node:22-bookworm-slim
docker pull maven:3.9.9-eclipse-temurin-17
docker pull eclipse-temurin:17-jdk-jammy
```

If these pulls time out, configure the Docker daemon's HTTP/HTTPS proxy using the actual local HTTP or mixed proxy listener provided by sing-box, then restart Docker. Do not assume the Shadowsocks server inbound port is an HTTP proxy port. The proxy must accept HTTP CONNECT requests. For image pulls, a host-local listener such as `http://127.0.0.1:PORT` can be used by the Docker daemon; build containers need a host-reachable listener address, not their own `127.0.0.1`.

## Database behavior

The container waits for MySQL health before starting. On every application container start, the entrypoint runs the existing Yak Ops schema initializer/validator. The HTTP readiness probe accepts HTTP 401 as a successful response because the existing login interceptor protects the Actuator endpoint; the schema initializer has already validated database connectivity before the application starts. It initializes an empty database and validates an existing supported schema; it does not perform historical schema upgrades. Back up the database before deploying changes that alter schema requirements.

## Useful Docker commands

```bash
cd /opt/yak-ops
docker compose --project-directory deploy/standalone \
  --env-file deploy/standalone/.env \
  -f deploy/standalone/compose.yaml \
  -f deploy/standalone/compose.frontend.yaml ps
```

The Compose project uses the stable name `yak-ops`, so its MySQL volume and network remain the same across Git updates.

## Optional Data Agent (Python)

Standalone uses a Compose-managed Nginx gateway on the existing SERVER_PORT
(default 12345). Java and Agent are reachable only on the Compose network;
the gateway forwards /yak-ops/agent-api/ to the Python service, extracts the
HttpOnly sessionId cookie, overrides the service authorization header, and
disables buffering for SSE. The Agent still validates the user's session
and workspace permissions against Java. If using an external reverse proxy,
forward the existing application port and disable buffering for Agent SSE there too.

Agent is disabled by default. The first installation creates a private
`.env.agent` template but does not build or start the Python image. On an
existing server, fetch main before running
the new update script once (this moves the published port from Java to Nginx):

```bash
sudo git -C /opt/yak-ops pull --ff-only origin main
sudo bash /opt/yak-ops/deploy/standalone/update.sh
sudo nano /opt/yak-ops/deploy/standalone/.env.agent
yak-ops-agent-start
```

Set LLM_BASE_URL, LLM_API_KEY and LLM_MODEL in .env.agent. The installer/update
preserves that file and generates a shared random YAK_AGENT_SERVICE_TOKEN in
.env. Keep both files mode 0600. Docker Compose 2.24+ is required for the
optional env_file syntax. Do not publish the Agent port.

The Agent build deliberately does not inherit the generic HTTP_PROXY/HTTPS_PROXY
settings used by the frontend build. Its uv bootstrap uses the Aliyun PyPI
mirror by default; the locked packages are then downloaded from their pinned
uv.lock artifact URLs. If those downloads require a proxy, set the dedicated
YAK_AGENT_BUILD_HTTP_PROXY and/or YAK_AGENT_BUILD_HTTPS_PROXY in .env. For a
proxy running on the Docker host, use a host-reachable address such as
http://host.docker.internal:7890, not 127.0.0.1 (which points back into the
build container). This separation prevents an unrelated or unreachable npm
proxy from breaking the Python image build.

| Command | Action |
|---|---|
| yak-ops-update-agent | Fetch main, build, recreate only Agent and check health |
| yak-ops-agent-start | Build current checkout, start and enable Agent |
| yak-ops-agent-stop | Stop Agent but preserve its enabled state; global start resumes it |
| yak-ops-agent-disable | Stop Agent and remove its enabled state so global start skips it |
| yak-ops-agent-restart | Recreate enabled Agent using its deployed image and current configuration |
| yak-ops-agent-status | Show desired state, container state, health, and gateway reachability |
| yak-ops-agent-logs | Follow Agent logs |

Global update includes Agent only if enabled. Frontend-only updates never
restart Agent. Global stop preserves the Agent enable flag; global start resumes
enabled services with their deployed images and prints an explicit skip message
when Agent is disabled. `yak-ops-agent-stop` stops the process but preserves the
enable flag; use `yak-ops-agent-disable` to opt out of automatic startup. Global
restart restarts Java and gateway and recreates the enabled Agent; MySQL is not
restarted. Agent startup waits for the Agent container's Docker health check only.
Once the container is healthy, the deployed image version and enabled marker are
saved. Gateway availability is checked separately: a Gateway 502, DNS, or upstream
failure prints a warning and Gateway diagnostics, but never stops or rolls back a
healthy Agent. A Gateway-only failure does not make `yak-ops-agent-start` rebuild
the image on the next global start. If the Agent container itself fails its
health check, the previous image is restored when available; otherwise the failed
container is preserved for diagnosis. Startup prints periodic health progress,
and failures print container state and the last 100 Agent log lines. Agent
configuration is checked before an image build; an empty API key is warned about
because some local providers do not require authentication.

Full update and Agent operations share the frontend update lock. If an Agent
build fails, the existing Agent container is not replaced. If the Agent container
fails its own health check after replacement, the previous image is restored when
available. Gateway failures do not trigger Agent rollback. A failure after the
Java/UI update does not roll back those already successful components.

The Agent image uses Python 3.11 on Debian Trixie (glibc 2.41), uv 0.13.10,
uv.lock and `uv sync --locked --no-dev --no-install-project --no-build-package
cocoon-sandbox`. `cocoon-sandbox==0.3.0` publishes an x86_64 wheel tagged
`manylinux_2_39`; Debian Bookworm's glibc 2.36 cannot use it and falls back to
its Rust source build, while Trixie's glibc 2.41 can install the prebuilt wheel.
The explicit `--no-build-package cocoon-sandbox` prevents silently falling back
to a Rust compilation if the expected compatible wheel is unavailable. Its project-local
`uv.toml` enables uv's proxy-index preview feature and routes both package
metadata and artifact downloads through the Aliyun PyPI mirror. The lockfile
continues to record upstream PyPI URLs and SHA-256 hashes, so local development
and CI remain portable; uv rewrites the locked artifact URLs to the mirror at
download time. Dependencies are built before source code is copied, with
persistent BuildKit pip and uv caches. The uv proxy-index feature is preview
and is pinned to uv 0.13.10 for reproducible deployment.

The upstream PyPI index URL in `uv.toml` intentionally matches the exact
registry URL recorded in `yak-ops-agent/uv.lock` (without a trailing slash).
Do not add a trailing slash or regenerate the lockfile just to enable the
Aliyun proxy; `proxy-index` preserves the upstream URL and rewrites downloads.

The Agent runtime remains isolated from the host and the Java image; it does not need host Python, uv or a Rust toolchain. Only one Agent worker runs.
Agent state lives in data/agent/{sessions,memory,audit}; it survives image
replacement. The Agent runs as UID/GID 10001. Keep PTC disabled unless the
execution sandbox has been separately reviewed. Restarts can interrupt
active turns and discard queued in-memory messages.

Health check: `curl -fsS http://127.0.0.1:12345/yak-ops/agent-api/health`
(adjust port). This checks process/gateway availability, not model credentials
or a full chat. `yak-ops-agent-status` reports Agent container health and
Gateway HTTP status separately; a Gateway failure does not stop a healthy Agent.
The global `yak-ops-status` and dedicated `yak-ops-agent-status` distinguish
Agent desired state (enabled/disabled),
container state (created/running/exited), container health, and gateway
reachability. A healthy Nginx gateway alone does not prove the Agent is healthy.
After enabling Agent, log in and send a real message to verify model
connectivity and streaming. The current local-only Vite proxy remains
unchanged.

The Nginx template is syntax-checked before the application is replaced.
Image rollback does not revert edited environment files or database changes.

For a deployment smoke check (no LLM call), run `sudo bash /opt/yak-ops/deploy/standalone/verify-agent.sh` after enabling the Agent.
