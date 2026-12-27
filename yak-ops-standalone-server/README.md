## Recommended: one-command Docker deployment

For cloud servers, use the Docker Compose deployment. It builds the frontend and backend inside Docker, keeps MySQL and application data persistent, and provides a one-command update workflow.

First installation on Ubuntu/Debian:

```bash
curl -fsSL https://raw.githubusercontent.com/weifuwan/yak-ops/main/deploy/standalone/install.sh | sudo bash
```

Subsequent full updates after changes reach GitHub `main`:

```bash
yak-ops-update
```

For frontend-only changes, run `yak-ops-update-frontend`. It builds only the UI and publishes static assets without restarting the Java process.

Management commands: `yak-ops-update`, `yak-ops-update-frontend`, `yak-ops-status`, `yak-ops-logs`, `yak-ops-restart`, `yak-ops-start`, and `yak-ops-stop`.

See [Docker deployment guide](../../deploy/standalone/README.md) for persistent volumes, configuration, health checks, and rollback behavior.

---

# Yak Ops Standalone Server

The distribution archive version is derived from the root Maven `pom.xml`. The current `main` branch produces `standalone-server-2.0.2.tar.gz`; use the actual versioned filename printed by `build-standalone.sh` when upgrading.

This module assembles the API, Master, Worker, Alert Server, runtime plugins, configuration, SQL initialization scripts, and built UI into one deployable StandaloneServer distribution.

## Runtime requirements

- Linux x86_64 (the scripts also work on most Linux distributions)
- Java 17 or newer
- MySQL 8.0 or PostgreSQL
- Node.js 22.13+ and npm only when building the UI and distribution
- Maven Wrapper (included in the repository) or Maven 3.9+

StandaloneServer runs API, Master, Worker, and Alert Server in one JVM. It does not require separate API/Master/Worker/Alert service directories.

## Build the distribution

Run from the repository root:

```bash
./build-standalone.sh
```

The script builds the UI first, then builds the StandaloneServer module and its Maven reactor dependencies with the `staging` profile.

Output:

```text
yak-ops-standalone-server/target/standalone-server/
yak-ops-standalone-server/target/standalone-server-2.0.2.tar.gz
```

The distribution contains:

- `bin/run.sh`: foreground process entry point (recommended for systemd)
- `bin/start.sh`, `bin/stop.sh`, `bin/status.sh`: process management scripts
- `bin/init-schema.sh`: database initialization and schema validation
- `conf/application.yaml`, `conf/logback-spring.xml`, `conf/yak-ops_env.sh`
- `sql/`: database initialization SQL
- `libs/`: StandaloneServer and shared application runtime dependencies
- `plugins/cdc/`: isolated CDC connector plugins
- `web/`: built frontend served at the servlet context root
- `deploy/systemd/yak-ops-standalone.service`: example systemd unit

Connector plugins are packaged separately from the application classpath:

```text
plugins/cdc/
├── mysql/       # MySQL CDC source and its shaded runtime
├── postgresql/  # PostgreSQL CDC source and its shaded runtime
├── jdbc/        # JDBC source and MySQL / PostgreSQL sinks
└── doris/       # Doris sink
```

Each plugin directory has its own child-first plugin class loader. Flink CDC SPI, Flink runtime and CDC common APIs are shared from the application class loader. During pipeline composition, the selected Source and Sink plugin JARs are attached to `pipeline.jars`; Flink then loads the submitted job with its own per-job user-code class loader. The job loader keeps connector implementation namespaces child-first while shared Flink/CDC API packages remain parent-first.

All connector JARs selected by one job share that job's user-code class loader. If two connectors used by the same job bring incompatible versions of the same private library, that dependency must be shaded or relocated in the corresponding plugin artifact; separate plugin discovery class loaders alone cannot isolate conflicting classes inside one Flink job.

Keep connector JARs under their plugin directories rather than copying them into `libs/`. Plugin class loaders are initialized lazily and retained for the lifetime of the StandaloneServer process, so restart the server after replacing a plugin JAR.

## Deploy on Ubuntu

### 1. Prepare MySQL

Example Docker command for a local MySQL 8.0 instance:

```bash
docker run -d \
  --name yak-ops-mysql \
  --restart unless-stopped \
  -p 127.0.0.1:3306:3306 \
  -e MYSQL_ROOT_PASSWORD='CHANGE_ROOT_PASSWORD' \
  -e MYSQL_DATABASE=yak_ops \
  -e MYSQL_USER=yak_ops \
  -e MYSQL_PASSWORD='CHANGE_DB_PASSWORD' \
  -v yak-ops-mysql:/var/lib/mysql \
  mysql:8.0
```

If MySQL is managed elsewhere, create an empty `yak_ops` database and a dedicated user with privileges on that database.

### 2. Unpack the distribution

```bash
sudo mkdir -p /opt/yak-ops
sudo tar -xzf standalone-server-2.0.2.tar.gz -C /opt/yak-ops
cd /opt/yak-ops/standalone-server
```

### 3. Configure the environment

Edit `conf/yak-ops_env.sh` and set at least:

- `DB_URL`
- `DB_USERNAME`
- `DB_PASSWORD`

The sample defaults to MySQL on `127.0.0.1:3306/yak_ops`. Do not keep the placeholder password in production.

Adjust `JAVA_OPTS` to the memory available on the host. The default is `-Xms512m -Xmx2g`; it is intentionally lower than the old fixed 4 GB heap.

Supported environment settings include:

| Variable | Default | Purpose |
|---|---|---|
| `DATABASE` | `mysql` | `mysql` or `postgresql` profile |
| `DB_URL` | local MySQL URL | JDBC connection URL |
| `DB_USERNAME` / `DB_PASSWORD` | sample values | Database credentials |
| `SERVER_PORT` | `12345` | HTTP API/UI port |
| `MASTER_LISTEN_PORT` | `5678` | Master internal port |
| `WORKER_LISTEN_PORT` | `1234` | Worker internal port |
| `ALERT_PORT` | `50052` | Alert internal port |
| `SPRING_JACKSON_TIME_ZONE` | `UTC` | JVM and Jackson timezone |
| `LOG_BASE` | `logs` | Log directory, relative to distribution home or absolute |
| `YAK_OPS_PLUGIN_DIR` | `plugins` | Connector plugin root directory, relative to distribution home or absolute |
| `JAVA_OPTS` | `-Xms512m -Xmx2g` | JVM options |

### 4. Initialize or validate the database

Run once before the first start:

```bash
./bin/init-schema.sh
```

The initializer creates a new schema when the database is empty. If the database is already initialized, it validates the current Yak Ops schema version and required tables. It intentionally refuses unsupported legacy schemas and does not perform historical schema upgrades. Do not point it at a database containing unrelated or valuable tables.

For upgrades that bring data-service tables or columns: the data-service runtime detects missing incremental columns on startup and adds them automatically, logging a `[Data Service]` warning. Missing data-service tables still need the Data Service section of the baseline SQL; see `docs/data-service/migration.md` for the exact DDL and the `data-service.schema.auto-migrate=false` switch.

### 5. Start and verify

```bash
./bin/start.sh
./bin/status.sh
```

Stop:

```bash
./bin/stop.sh
```

Logs:

```bash
tail -f logs/yak-ops-standalone.log
tail -f logs/standalone-console.log
```

Open the UI/API at:

```text
http://SERVER_IP:12345/yak-ops/login
```

The health endpoint is:

```text
http://127.0.0.1:12345/yak-ops/actuator/health
```

### 6. Optional: run with systemd

The sample unit assumes the distribution is installed at `/opt/yak-ops/standalone-server`:

```bash
sudo useradd --system --home /opt/yak-ops --shell /usr/sbin/nologin yakops
sudo chown -R yakops:yakops /opt/yak-ops/standalone-server
sudo install -m 0644 deploy/systemd/yak-ops-standalone.service /etc/systemd/system/yak-ops-standalone.service
sudo systemctl daemon-reload
sudo systemctl enable --now yak-ops-standalone
sudo systemctl status yak-ops-standalone
```

View logs:

```bash
sudo journalctl -u yak-ops-standalone -f
```

For systemd deployments, use `systemctl stop yak-ops-standalone` rather than `bin/stop.sh`.

## Network ports

| Port | Component | Exposure |
|---:|---|---|
| 12345 | API Server and UI | Expose through a firewall rule or reverse proxy |
| 5678 | Master | Internal only |
| 1234 | Worker | Internal only |
| 50052 | Alert Server | Internal only |

Only expose the HTTP entry point as required. Keep Master, Worker, and Alert ports private to the host/network.

## PostgreSQL

The distribution includes the PostgreSQL DAO dialect and JDBC driver. To use PostgreSQL as the Yak Ops application database, set `DATABASE=postgresql` and provide a PostgreSQL `DB_URL`, username, and password in `conf/yak-ops_env.sh`. Initialize an empty database with `bin/init-schema.sh` before the first start.

The isolated JDBC Data Sync plugin also bundles the PostgreSQL JDBC driver and Sink dialect. PostgreSQL can therefore be selected independently as a synchronization target; the current editor route format writes to the target database's `public` schema, and PostgreSQL upsert/delete requires a primary key.
