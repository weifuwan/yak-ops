# Yak Ops 生产发行

当前 `main` 分支版本为 `2.1.0`。发行目录和压缩包版本由根目录 `pom.xml` 自动决定；升级平台版本时，以构建脚本生成的实际文件名为准。

生产发行采用 API、Master、Worker、Alert、Data Service 五个独立服务。Standalone 继续保留给测试和集成环境使用，不参与这套生产发行的组装。

## 1. 构建 tar.gz

构建机需要 JDK 17、Node.js 22.13+、npm，以及 Maven Wrapper 所需的依赖访问能力。

在仓库根目录执行：

~~~bash
./build-production.sh
~~~

构建流程：

1. 安装并构建 yak-ops-ui。
2. 使用 Maven Reactor 构建 API、Master、Worker、Alert、Data Service、Tools 及其依赖。
3. 分别组装五个服务的 libs、conf 和 CDC 插件目录。
4. 将 UI、SQL、管理脚本、许可证和 Docker 构建文件放入发行目录。
5. 校验 CDC 插件隔离及发行目录。
6. 生成完整目录和 tar.gz。

产物：

~~~text
yak-ops-dist/target/
├── yak-ops-2.1.0-bin/
└── yak-ops-2.1.0-bin.tar.gz
~~~

构建完成后，可直接进入 `yak-ops-dist/target/yak-ops-2.1.0-bin/` 查看 `bin/`、`api-server/` 和 `docker/` 等目录。镜像构建脚本直接使用该目录。将压缩包解压到空目录后，也会得到同样的单层发行目录。

## 2. tar.gz 部署

上传并解压完整发行包：

~~~bash
tar -xzf yak-ops-2.1.0-bin.tar.gz
cd yak-ops-2.1.0-bin
~~~

编辑唯一的公共配置文件：

~~~text
conf/yak-ops_env.sh
~~~

至少配置数据库账号、密码和数据库类型。默认使用 JDBC Registry，与业务数据库共用同一数据源，不需要 ZooKeeper。DB_URL 未显式配置时，会根据 DATABASE 自动选择本机 MySQL 或 PostgreSQL 默认连接地址。

MySQL 示例：

~~~bash
DATABASE=mysql
DB_USERNAME=yak_ops
DB_PASSWORD=your-password
DB_URL=jdbc:mysql://127.0.0.1:3306/yak_ops?useUnicode=true&characterEncoding=UTF-8&serverTimezone=UTC&useSSL=false&allowPublicKeyRetrieval=true
REGISTRY_TYPE=jdbc
~~~

PostgreSQL 示例：

~~~bash
DATABASE=postgresql
DB_USERNAME=yak_ops
DB_PASSWORD=your-password
DB_URL=jdbc:postgresql://127.0.0.1:5432/yak_ops
REGISTRY_TYPE=jdbc
~~~

先初始化数据库：

~~~bash
./bin/init-schema.sh
~~~

同一台机器部署五个服务：

~~~bash
./bin/start-all.sh
./bin/status-all.sh
~~~

停止所有服务：

~~~bash
./bin/stop-all.sh
~~~

每个服务也可以独立操作：

~~~bash
api-server/bin/start.sh
master-server/bin/start.sh
worker-server/bin/start.sh
alert-server/bin/start.sh
data-service-server/bin/start.sh
~~~

多节点部署时，每台机器解压完整发行包并配置相同的数据库、ZooKeeper 地址；只启动该节点需要承担的服务。Worker 可以部署多台，分别启动 worker-server。跨机器部署时，将 API_BASE_URL 设置为 API 节点可访问的地址，而不是 127.0.0.1。

## 3. 发行目录

~~~text
yak-ops-2.1.0-bin/
├── api-server/
│   ├── bin/
│   ├── conf/
│   ├── libs/
│   ├── web/
│   └── plugins/cdc/
├── master-server/
│   ├── bin/
│   ├── conf/
│   └── libs/
├── worker-server/
│   ├── bin/
│   ├── conf/
│   ├── libs/
│   └── plugins/cdc/
├── alert-server/
│   ├── bin/
│   ├── conf/
│   └── libs/
├── data-service-server/
│   ├── bin/
│   ├── conf/
│   └── libs/
├── tools/
│   ├── bin/
│   ├── conf/
│   ├── libs/
│   └── sql/
├── conf/yak-ops_env.sh
├── bin/
├── docker/
├── licenses/
├── LICENSE
└── NOTICE
~~~

每个服务拥有独立的配置、运行依赖和进程管理脚本。API 发行目录包含构建后的 Web UI。

## 4. CDC 插件隔离

API 在新建和预览同步任务时加载连接器参数，Worker 在执行任务时加载连接器。两者使用同一份插件清单，分别在自己的发行目录下保留完整的 `plugins/cdc/`。Docker 镜像内的路径为 `/opt/yak-ops/plugins/cdc`。

~~~text
plugins/cdc/
├── mysql/       # MySQL 和 OceanBase
├── postgresql/
├── jdbc/        # JDBC Source 与 Sink/runtime 两个 JAR
└── doris/
~~~

各插件目录由独立的类加载器加载。连接器实现不进入服务公共 `libs/`。打包时会检查 API 和 Worker 的插件，并从发行目录读取连接器参数。更新连接器时，请同步更新 API 和 Worker 镜像。

## 5. Docker 镜像

生产 Compose 默认使用 JDBC Registry，与 Yak Ops 业务服务共用同一套数据库，不要求额外部署 ZooKeeper。JDBC Registry 的四张表已包含在 MySQL/PostgreSQL 初始化 SQL 中；首次部署先执行数据库初始化，再启动服务。

准备环境配置：

~~~bash
cp .env.example .env
chmod 600 .env
# Compose 文件位于 docker/ 子目录；建立入口让 Compose 自动读取项目根目录的 .env。
ln -sfn ../.env docker/.env
~~~

编辑 .env，至少设置 DB_URL、DB_USERNAME、DB_PASSWORD。默认：

~~~properties
REGISTRY_TYPE=jdbc
~~~

JDBC Registry 默认复用 DB_URL、DB_USERNAME、DB_PASSWORD。如需独立注册中心数据源，可配置 REGISTRY_JDBC_URL、REGISTRY_DB_USERNAME、REGISTRY_DB_PASSWORD。无需再配置 REGISTRY_ZOOKEEPER_CONNECT_STRING。

初始化数据库（宿主机可访问的连接地址）：

~~~bash
vi conf/yak-ops_env.sh
./bin/init-schema.sh
~~~

Compose 文件位于 `docker/` 子目录，而公共 `.env` 放在发行目录根目录。上面的软链接让直接执行 `docker compose -f docker/compose.yaml ...` 也能自动读取根目录配置，不需要每次额外传入 `--env-file`。

升级到包含数据服务的版本时：data-service 启动阶段会自动检测并补充缺失的增量列（日志输出 `[Data Service]` 警告，可用 `data-service.schema.auto-migrate=false` 关闭）；缺失的数据服务表仍需先执行基线 SQL 的 Data Service 段落。详细 DDL 见 `docs/data-service/migration.md`。

先检查 Compose 配置并启动五个 Java 服务及 Nginx Gateway：

~~~bash
docker compose -f docker/compose.yaml config
docker compose -f docker/compose.yaml up -d
~~~

浏览器仍通过 API_PORT（默认 12345）访问。Gateway 将普通请求转发给 API，并将 /yak-ops/agent-api/ 的 SSE 请求转发给 Data Agent。Master、Worker、Alert 的 RPC 和管理端口不发布到宿主机。

### 启用 Data Agent

Data Agent 是独立 Python 服务，需要配置 OpenAI-compatible 模型。先创建私有配置文件：

~~~bash
cp .env.agent.example .env.agent
chmod 600 .env.agent
vi .env.agent
~~~

至少填写：

~~~dotenv
LLM_BASE_URL=https://你的模型服务/v1
LLM_API_KEY=你的模型密钥
LLM_MODEL=你的模型名称
~~~

在 .env 中生成并设置服务间代理令牌（例如使用 openssl rand -hex 32）：

~~~bash
YAK_AGENT_SERVICE_TOKEN=替换为随机长密钥
~~~

启动 Data Agent Profile：

~~~bash
docker compose --profile agent -f docker/compose.yaml up -d
~~~

检查状态和日志：

~~~bash
docker compose --profile agent -f docker/compose.yaml ps
docker compose --profile agent -f docker/compose.yaml logs -f agent
~~~

Agent 不向宿主机发布独立端口；浏览器通过同源的 /yak-ops/agent-api/ 路径访问，Gateway 负责转发、会话头传递和 SSE 透传。Agent 会话、记忆和审计数据持久化在 docker/data/agent。

停止 Agent 但保留会话数据：

~~~bash
docker compose --profile agent -f docker/compose.yaml stop agent
~~~

扩展 Worker：

~~~bash
docker compose -f docker/compose.yaml up -d --scale worker=3
~~~

## 6. Buildx 多架构镜像

在仓库根目录，先执行 build-production.sh 生成发行目录，再构建镜像。

构建脚本和生产 Compose 默认使用 `weifuwan` 作为镜像前缀，例如 `weifuwan/yak-ops-api:2.1.0`。使用自定义仓库时，请在构建环境和部署用的 `.env` 中设置相同的 `IMAGE_PREFIX`。

本地单架构：

~~~bash
./build-production-images.sh
~~~

将本地构建的 6 个镜像推送到仓库（包括 Data Service 和 Data Agent）：

~~~bash
bash ./push-images.sh 2.1.0
~~~

推送多架构镜像：

~~~bash
IMAGE_PREFIX=ghcr.io/your-org PUSH=true PLATFORMS=linux/amd64,linux/arm64 ./build-production-images.sh
~~~

推送前先登录对应镜像仓库。PUSH=false 时使用 --load，因此只支持单个平台；多架构构建需要 PUSH=true。

## 7. 构建边界

- build-production.sh：生成 tar.gz 和完整发行目录。
- build-production-images.sh：从同一份发行源码构建 API、Master、Worker、Alert、Data Service 五个 Java 镜像及独立 Data Agent 镜像。
- docker/compose.yaml：部署五个独立服务；Gateway 将 `/yak-ops/api/v1/data-service/runtime/**` 转发到独立的 data-service 进程。
- build-standalone.sh：继续用于 Standalone 测试/集成发行，不被生产发行流程替代。


## 8. 官网下载包发布

在云服务器的 Yak Ops 仓库根目录执行：

~~~bash
bash ./publish-release.sh
~~~

脚本从根目录 `pom.xml` 读取版本，并发布 `yak-ops-dist/target/yak-ops-<version>-bin.tar.gz` 到 `/opt/release/v<version>/`。它会校验压缩包、生成 SHA256SUMS、原子更新 `releases.json`，并默认只保留最新两个版本。重复执行同一版本会替换该版本的安装包；不会重启官网 Nginx 或 Yak Ops 服务。

也可以显式指定版本，或调整发布目录和保留数量：

~~~bash
bash ./publish-release.sh 2.1.0
YAK_OPS_RELEASE_DIR=/opt/release YAK_OPS_RELEASE_KEEP_VERSIONS=2 bash ./publish-release.sh
~~~

发布前请确保构建产物已经存在，且 `/opt/release/releases.json` 已初始化。该命令只负责官网静态下载包和版本清单，不负责修复官网 API 反向代理或 502。
