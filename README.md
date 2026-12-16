<p align="center">
  <img src="yak-ops-ui/apps/web/public/logo.png" alt="Yak Ops Logo" height="100" />
</p>

<p align="center">
  <strong>An Integrated DataOps Platform</strong>
</p>

<p align="center">
  <a href="README_CN.md">简体中文</a> ·
  <a href="README.md">English</a>
</p>

<p align="center">
  Unify data integration, development, workflow orchestration, data modeling, and operations in one platform.
</p>
<img width="1920" height="945" alt="image" src="https://github.com/user-attachments/assets/5580047e-b49f-4340-803f-e45059a0c9e5" />
<p align="center">
  <a href="#quick-start">Quick Start</a> ·
  <a href="#key-features">Key Features</a> ·
  <a href="#documentation">Documentation</a> ·
  <a href="#upstream-projects">Upstream Projects</a>
</p>

<p align="center">
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-Apache%202.0-blue.svg" alt="License" />
  </a>
  <a href="https://github.com/weifuwan/yak-ops/stargazers">
    <img src="https://img.shields.io/github/stars/weifuwan/yak-ops?style=social" alt="GitHub Stars" />
  </a>
</p>

---
- 官网地址：http://103.236.89.231:9001/
- 线上demo: http://103.236.89.231:12345/yak-ops/login
- 账号密码: admin/yak-ops123

Yak Ops is an open-source DataOps platform designed to simplify the entire data engineering lifecycle.

Built upon and extended from **Apache DolphinScheduler** and **Apache Flink CDC**, Yak Ops brings data integration, development, workflow orchestration, data modeling, and operations together in a unified workspace, featuring a completely redesigned frontend and an independent product experience.

## Quick Start

The easiest way to deploy Yak Ops is through Docker Compose.

**Requirements**

- Ubuntu or Debian
- Docker Engine and Docker Compose

**Installation**

```bash
curl -fsSL https://raw.githubusercontent.com/weifuwan/yak-ops/main/deploy/standalone/install.sh | sudo bash
```

Once installed, access Yak Ops at:

```text
http://SERVER_IP:12345/yak-ops/login
```

For detailed instructions, see the [Standalone Deployment Guide](deploy/standalone/README.md).

## Key Features

**1. Data Integration**

Build and manage batch and real-time data synchronization pipelines with unified support for single-table, multi-table, and database-level operations.

**2. Data Development**

Develop and manage data processing tasks using SQL, Java, Python, Shell, HTTP, and other task types in an integrated development environment.

**3. Workflow Orchestration**

Design, schedule, and execute complex data workflows through a visual DAG editor with conditional branching, version management, and task recovery.

**4. Data Modeling**

Plan data warehouses, manage Kimball dimensional models, define business metrics, and publish data models through automated DDL generation.

**5. Operations & Monitoring**

Monitor workflow and synchronization instances, track execution metrics and logs, and manage task lifecycle and recovery through a unified operations center.

**6. Data Agent**

Integrate AI-assisted data interaction and agent capabilities into the data engineering workflow.

## Product Preview

<!-- Add Yak Ops product screenshots here. -->

## Documentation

- [Standalone Deployment](deploy/standalone/README.md)
- [Data Integration](docs/data-sync/)
- [Data Modeling](docs/data-modeling/)
- [Workflow & Scheduler](docs/scheduler/)
- [Data Agent](docs/agent/)

## Technology Stack

- **Frontend:** React, TypeScript, Tailwind CSS
- **Backend:** Java, Spring Boot
- **Workflow Orchestration:** Apache DolphinScheduler
- **Data Integration:** Apache Flink CDC
- **AI Agent:** Python
- **Deployment:** Docker, Docker Compose

## Upstream Projects

Yak Ops builds upon and adapts the following open-source projects:

- **[Apache DolphinScheduler](https://github.com/apache/dolphinscheduler)** — Backend scheduling, workflow orchestration, and related infrastructure.
- **[Apache Flink CDC](https://github.com/apache/flink-cdc)** — CDC runtime and data integration connectors, based on Flink CDC 3.7.0.

Yak Ops substantially restructures and extends these upstream components to support its own architecture and product requirements.

The frontend has been completely redesigned and reimplemented, providing an independent user interface and product experience.

## License & Acknowledgements

Yak Ops is distributed under the [Apache License 2.0](LICENSE), subject to applicable third-party license terms.

This project incorporates and adapts source code from Apache DolphinScheduler and Apache Flink CDC.

We sincerely thank the Apache Software Foundation and all upstream contributors for their valuable work.

Please refer to the following files for license information and attribution notices:

- [LICENSE](LICENSE)
- [NOTICE](NOTICE)
- [UPSTREAM.md](UPSTREAM.md)
- [Flink CDC LICENSE](yak-ops-cdc/LICENSE)
- [Flink CDC NOTICE](yak-ops-cdc/NOTICE)
- [Flink CDC UPSTREAM](yak-ops-cdc/UPSTREAM.md)

Yak Ops is an independent project and is not an official Apache Software Foundation project or endorsed by the Apache Software Foundation.

## Community & Contributions

- [GitHub Repository](https://github.com/weifuwan/yak-ops)
- [GitHub Issues](https://github.com/weifuwan/yak-ops/issues)

<img width="1920" height="945" alt="数据同步-多表同步" src="https://github.com/user-attachments/assets/6738e184-0c47-4f59-b1c4-e5b3fffcc048" />
<img width="1920" height="945" alt="数据同步-高级属性" src="https://github.com/user-attachments/assets/1e596ccc-2720-4c02-872e-055899f6e396" />
<img width="1920" height="945" alt="数据源选择" src="https://github.com/user-attachments/assets/5df5e2d7-653c-42b0-8a27-85fb58860cbb" />
<img width="1920" height="945" alt="新建文件" src="https://github.com/user-attachments/assets/38221792-ef16-4f18-8394-1bcaff0c5093" />
<img width="1920" height="945" alt="补数中心" src="https://github.com/user-attachments/assets/2fca94cd-a599-458d-b6ff-388f55c9421d" />
<img width="1920" height="945" alt="运维概览" src="https://github.com/user-attachments/assets/96d0a383-3a2b-4d65-b213-ad325e90a7dc" />
<img width="1920" height="945" alt="运行历史" src="https://github.com/user-attachments/assets/b6417458-f258-45e5-80fc-2b6327f204c3" />
<img width="1920" height="945" alt="数仓建模首页" src="https://github.com/user-attachments/assets/2fe67912-205b-445c-862d-0516d44e142f" />
<img width="1920" height="945" alt="node" src="https://github.com/user-attachments/assets/3d391e52-27bc-42b7-bad1-9a0f7eb8490d" />
<img width="1920" height="945" alt="conversation" src="https://github.com/user-attachments/assets/f4898be0-2a99-4597-a571-46aab81ea845" />
<img width="1920" height="945" alt="home" src="https://github.com/user-attachments/assets/6d413878-2173-4e9a-9f1e-3f2b55dd3894" />
<img width="1920" height="945" alt="image" src="https://github.com/user-attachments/assets/2d1f8bf3-98f8-4ff3-94fa-7cac3d708074" />
<img width="1920" height="945" alt="http节点" src="https://github.com/user-attachments/assets/2a698c27-4762-41b2-af8f-543c741246f0" />
<img width="1920" height="945" alt="java节点" src="https://github.com/user-attachments/assets/7b9a9f18-857e-48bd-875b-cc4994d2480f" />




---
<img width="200" height="320" alt="4a9239454a647110489a2e578816796e" src="https://github.com/user-attachments/assets/7b610eb5-5e1b-4942-a8e2-54490b5d650e" />

