# Yak Ops

<p align="center">
  <img src="yak-ops-ui/apps/web/public/logo.png" alt="Yak Ops Logo" height="100" />
</p>

<p align="center">
  <strong>An Integrated DataOps Platform</strong>
</p>

<p align="center">
  Unify data integration, development, workflow orchestration, data modeling, and operations in one platform.
</p>

<p align="center">
  <a href="#quick-start">Quick Start</a> ·
  <a href="#core-capabilities">Features</a> ·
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

Yak Ops is an open-source DataOps platform designed to simplify the entire data engineering lifecycle.

Built upon and extended from **Apache DolphinScheduler** and **Apache Flink CDC**, Yak Ops integrates data integration, development, workflow orchestration, data modeling, and operational management into a unified workspace.

With a completely redesigned frontend, an independent product experience, and an extensible architecture, Yak Ops aims to make data engineering more efficient and accessible.

## Quick Start

Yak Ops provides a standalone deployment based on Docker Compose.

**Requirements**

- Ubuntu or Debian
- Docker Engine and Docker Compose

**Install**

```bash
curl -fsSL https://raw.githubusercontent.com/weifuwan/yak-ops/main/deploy/standalone/install.sh | sudo bash
```

After installation, access Yak Ops at:

```text
http://SERVER_IP:12345/yak-ops/login
```

For detailed installation and configuration instructions, see the [Standalone Deployment Guide](deploy/standalone/README.md).

## Core Capabilities

**1. Data Integration**

Build and manage batch and real-time data synchronization pipelines.

- Batch data synchronization
- Real-time Change Data Capture (CDC)
- Single-table, multi-table, and database-level synchronization
- Unified data source management
- Synchronization monitoring and recovery

**2. Data Development**

Develop and manage data processing tasks in a unified workspace.

- SQL, Java, Python, Shell, HTTP, and other task types
- Visual task development
- Resource and script management
- Reusable task configurations

**3. Workflow Orchestration**

Design and orchestrate complex data workflows through a visual interface.

- Visual DAG workflow editor
- Drag-and-drop task orchestration
- Conditional branching and workflow control
- Scheduling and dependency management
- Workflow versioning and execution history
- Task recovery and execution management

**4. Data Modeling**

Plan and manage data warehouse models and business metrics.

- Data warehouse planning and architecture
- Dimensional modeling based on Kimball methodology
- Dimension and fact model management
- Atomic, derived, and composite metrics
- Data standards and metadata management
- DDL generation and model publishing

**5. Operations & Monitoring**

Monitor and manage data tasks and execution infrastructure.

- Workflow and synchronization instance management
- Real-time execution monitoring
- Task logs and execution metrics
- Master and Worker monitoring
- Task lifecycle management and recovery

**6. Data Agent**

Integrate AI-assisted capabilities into data engineering workflows.

- Data Agent integration
- AI-assisted data interaction
- Agent session management

## Product Preview

<!-- Product screenshots will be added here. -->

## Documentation

| Documentation | Description |
|---|---|
| [Standalone Deployment](deploy/standalone/README.md) | Installation, configuration, and updates |
| [Data Integration](docs/data-sync/) | Data synchronization |
| [Data Modeling](docs/data-modeling/) | Data warehouse and dimensional modeling |
| [Workflow & Scheduler](docs/scheduler/) | Workflow orchestration and scheduling |
| [Data Agent](docs/agent/) | Agent-related documentation |

## Technology Stack

| Component | Technology |
|---|---|
| Frontend | React, TypeScript, Tailwind CSS |
| Backend | Java, Spring Boot |
| Workflow Orchestration | Apache DolphinScheduler |
| Data Integration | Apache Flink CDC |
| AI Agent | Python |
| Deployment | Docker, Docker Compose |

## Upstream Projects

Yak Ops builds upon and extends capabilities from the following open-source projects:

**[Apache DolphinScheduler](https://github.com/apache/dolphinscheduler)**

Provides the foundation for backend scheduling, workflow orchestration, and related infrastructure.

**[Apache Flink CDC](https://github.com/apache/flink-cdc)**

Provides the foundation for CDC runtime and data integration connectors. Yak Ops incorporates source code based on Flink CDC 3.7.0.

Yak Ops has substantially restructured and extended these upstream components to support its own architecture and product requirements.

The frontend has been completely redesigned and reimplemented, providing an independent user interface and product experience.

## License & Acknowledgements

Yak Ops is distributed under the [Apache License 2.0](LICENSE).

This project incorporates and adapts source code from:

- [Apache DolphinScheduler](https://github.com/apache/dolphinscheduler) — Apache License 2.0.
- [Apache Flink CDC](https://github.com/apache/flink-cdc) — Apache License 2.0.

We sincerely thank the Apache Software Foundation and all upstream contributors for their valuable work.

For detailed license information and attribution notices, please refer to:

- [LICENSE](LICENSE)
- [NOTICE](NOTICE)
- [UPSTREAM.md](UPSTREAM.md)
- [Flink CDC LICENSE](yak-ops-cdc/LICENSE)
- [Flink CDC NOTICE](yak-ops-cdc/NOTICE)
- [Flink CDC UPSTREAM](yak-ops-cdc/UPSTREAM.md)

Yak Ops is an independent project and is not an official Apache Software Foundation project or endorsed by the Apache Software Foundation.

## Community & Contributions

Contributions, bug reports, and feature requests are welcome.

- [GitHub Repository](https://github.com/weifuwan/yak-ops)
- [GitHub Issues](https://github.com/weifuwan/yak-ops/issues)

---

<p align="center">
  <strong>Yak Ops — Making Data Operations Simpler.</strong>
</p>
