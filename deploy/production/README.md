# Yak Ops 生产发行

生产发行采用 API、Master、Worker、Alert 四个独立服务。Standalone 继续保留给测试和集成环境使用，不参与这套生产发行的组装。

## 1. 构建 tar.gz

构建机需要 JDK 17、Node.js 22.13+、npm，以及 Maven Wrapper 所需的依赖访问能力。

在仓库根目录执行：

~~~bash
./build-production.sh
~~~

构建流程：

1. 安装并构建 yak-ops-ui。
2. 使用 Maven Reactor 构建 API、Master、Worker、Alert、Tools 及其依赖。
3. 分别组装四个服务的 libs、conf 和 CDC 插件目录。
4. 将 UI、SQL、管理脚本、许可证和 Docker 构建文件放入发行目录。
5. 校验 CDC 插件隔离及发行目录。
6. 生成完整目录和 tar.gz。

产物：

~~~text
yak-ops-dist/target/
├── yak-ops-2.0.0-bin/
└── yak-ops-2.0.0-bin.tar.gz
~~~

## 2. tar.gz 部署

上传并解压完整发行包：

~~~bash
tar -xzf yak-ops-2.0.0-bin.tar.gz
cd yak-ops-2.0.0-bin
~~~

编辑唯一的公共配置文件：

~~~text
conf/yak-ops_env.sh
~~~

至少配置数据库账号、密码、数据库类型和 ZooKeeper 地址。DB_URL 未显式配置时，会根据 DATABASE 自动选择本机 MySQL 或 PostgreSQL 默认连接地址。

MySQL 示例：

~~~bash
DATABASE=mysql
DB_USERNAME=yak_ops
DB_PASSWORD=your-password
DB_URL=jdbc:mysql://127.0.0.1:3306/yak_ops?useUnicode=true&characterEncoding=UTF-8&serverTimezone=UTC&useSSL=false&allowPublicKeyRetrieval=true
REGISTRY_ZOOKEEPER_CONNECT_STRING=127.0.0.1:2181
~~~

PostgreSQL 示例：

~~~bash
DATABASE=postgresql
DB_USERNAME=yak_ops
DB_PASSWORD=your-password
DB_URL=jdbc:postgresql://127.0.0.1:5432/yak_ops
REGISTRY_ZOOKEEPER_CONNECT_STRING=127.0.0.1:2181
~~~

先初始化数据库：

~~~bash
./bin/init-schema.sh
~~~

同一台机器部署四个服务：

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
~~~

多节点部署时，每台机器解压完整发行包并配置相同的数据库、ZooKeeper 地址；只启动该节点需要承担的服务。Worker 可以部署多台，分别启动 worker-server。跨机器部署时，将 API_BASE_URL 设置为 API 节点可访问的地址，而不是 127.0.0.1。

## 3. 发行目录

~~~text
yak-ops-2.0.0-bin/
├── api-server/
│   ├── bin/
│   ├── conf/
│   ├── libs/
│   └── web/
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

Worker 的 CDC Connector 单独放在 plugins/cdc 下：

~~~text
worker-server/plugins/cdc/
├── mysql/
├── postgresql/
├── jdbc/
└── doris/
~~~

MySQL、PostgreSQL、JDBC 和 Doris Connector 不进入 worker-server/libs。JDBC 插件保留 Sink/runtime JAR 与 Source SPI companion JAR 两个组件，由同一个隔离类加载器加载。

API、Master、Worker 的 Task、Datasource、Storage SPI 实现进入各自服务的 libs；Flink CDC Connector 实现仍然只作为 Worker 的独立插件分发。

## 5. Docker 镜像

发行目录内包含 Dockerfile 和 Compose 文件。先准备 Compose 环境配置：

~~~bash
cp .env.example .env
~~~

编辑 .env，设置 DB_URL、DB_USERNAME、DB_PASSWORD 和 REGISTRY_ZOOKEEPER_CONNECT_STRING。

首次启动前，需要先初始化数据库。在宿主机上编辑 conf/yak-ops_env.sh，确保 DB_URL 是宿主机能够访问的数据库地址，然后执行：

~~~bash
./bin/init-schema.sh
~~~

如果数据库地址对宿主机和容器不同，可以分别配置 conf/yak-ops_env.sh 与 .env：前者用于初始化，后者用于容器运行。

构建并启动四个服务：

~~~bash
docker compose -f docker/compose.yaml build
docker compose -f docker/compose.yaml up -d
~~~

Compose 只负责四个 Yak Ops 服务；MySQL/PostgreSQL 和 ZooKeeper 使用已有基础设施，不会额外启动一套数据库或注册中心。默认只向宿主机发布 API 端口，Master、Worker、Alert 的 RPC 和管理端口留在 Compose 内部网络。

扩展 Worker：

~~~bash
docker compose -f docker/compose.yaml up -d --scale worker=3
~~~

## 6. Buildx 多架构镜像

在仓库根目录，先执行 build-production.sh 生成发行目录，再构建镜像。

本地单架构：

~~~bash
./build-production-images.sh
~~~

推送多架构镜像：

~~~bash
IMAGE_PREFIX=ghcr.io/your-org PUSH=true PLATFORMS=linux/amd64,linux/arm64 ./build-production-images.sh
~~~

推送前先登录对应镜像仓库。PUSH=false 时使用 --load，因此只支持单个平台；多架构构建需要 PUSH=true。

## 7. 构建边界

- build-production.sh：生成 tar.gz 和完整发行目录。
- build-production-images.sh：从同一份发行目录构建四个服务镜像。
- docker/compose.yaml：部署四个独立服务。
- build-standalone.sh：继续用于 Standalone 测试/集成发行，不被生产发行流程替代。
