# Yak Ops

<p align="center">
  <img src="yak-ops-ui/apps/web/public/logo.png" alt="Yak Ops Logo" height="100" />
</p>

<p align="center">
  <strong>面向企业数据建设的一体化大数据治理与 DataOps 平台</strong>
</p>

<p align="center">
  融合数据集成、数据开发、工作流编排、数据建模与 AI Agent，让数据工程在统一平台中协同完成。
</p>

<p align="center">
  <a href="README.md">English</a> ·
  <a href="README_CN.md">简体中文</a> ·
  <a href="https://github.com/weifuwan/yak-ops">GitHub</a> ·
  <a href="https://github.com/weifuwan/yak-ops/issues">问题反馈</a>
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

Yak Ops 是一个开源的一体化大数据治理与 DataOps 平台，面向企业数据建设场景，致力于将数据工程中的常用能力整合到统一工作台。

平台基于并扩展了 **Apache DolphinScheduler** 与 **Apache Flink CDC**，在此基础上构建独立的产品架构与交互体验，覆盖从数据接入、任务开发、流程编排到数据建模和运行管理的主要环节，并融合 AI Agent 能力，帮助用户通过自然语言理解数据任务、分析运行情况和辅助完成操作。

## 核心能力

### 1. 数据集成

支持实时与离线数据同步，覆盖单表、多表及整库同步场景。提供任务配置、运行控制、执行状态与日志查看等能力。

### 2. 数据开发

提供统一的数据开发环境，支持 SQL、Java、Python、Shell、HTTP 等多种任务类型，便于开发、调试和管理数据处理任务。

### 3. 工作流编排

通过可视化 DAG 编排任务，支持依赖关系、定时调度、运行实例、失败处理与任务恢复，连接数据开发和实际运行流程。

### 4. 数据建模

围绕维度建模与数仓规划，支持数据模型、维度表、事实表及业务指标等内容的管理，并提供模型发布与 DDL 生成能力。

### 5. 运维管理

统一查看工作流和数据同步任务的运行状态、执行记录、日志及相关指标，支持任务生命周期管理与运行问题排查。

### 6. AI Agent

将 AI Agent 融入数据工程工作流，支持通过自然语言查询和理解数据同步任务、分析运行信息，并在明确的权限与确认机制下辅助执行操作。Agent 可结合当前页面和业务对象上下文开展工作，减少重复描述，让交互更贴近实际任务。

## 产品界面

<img width="1920" alt="Yak Ops 产品总览" src="https://github.com/user-attachments/assets/5580047e-b49f-4340-803f-e45059a0c9e5" />

<img width="1920" alt="数据同步-多表同步" src="https://github.com/user-attachments/assets/6738e184-0c47-4f59-b1c4-e5b3fffcc048" />

<img width="1920" alt="数据同步-高级属性" src="https://github.com/user-attachments/assets/1e596ccc-2720-4c02-872e-055899f6e396" />

<img width="1920" alt="数据源选择" src="https://github.com/user-attachments/assets/5df5e2d7-653c-42b0-8a27-85fb58860cbb" />

<img width="1920" alt="数据开发" src="https://github.com/user-attachments/assets/38221792-ef16-4f18-8394-1bcaff0c5093" />

<img width="1920" alt="运维概览" src="https://github.com/user-attachments/assets/96d0a383-3a2b-4d65-b213-ad325e90a7dc" />

<img width="1920" alt="运行历史" src="https://github.com/user-attachments/assets/b6417458-f258-45e5-80fc-2b6327f204c3" />

<img width="1920" alt="数仓建模" src="https://github.com/user-attachments/assets/2fe67912-205b-445c-862d-0516d44e142f" />

<img width="1920" alt="AI Agent 对话" src="https://github.com/user-attachments/assets/f4898be0-2a99-4597-a571-46aab81ea845" />

## 快速开始

Yak Ops 提供 Standalone 部署方式，适合在 Linux 服务器上快速安装和体验。

**环境要求**

- Ubuntu 或 Debian
- Docker Engine
- Docker Compose

**一键安装**

```bash
curl -fsSL https://raw.githubusercontent.com/weifuwan/yak-ops/main/deploy/standalone/install.sh | sudo bash
```

安装完成后，在浏览器访问：

```text
http://服务器IP:12345/yak-ops/login
```

详细步骤请参考：[Standalone 部署指南](deploy/standalone/README.md)。

## 文档

- [Standalone 部署](deploy/standalone/README.md)
- [数据集成](docs/data-sync/)
- [数据建模](docs/data-modeling/)
- [工作流与调度](docs/scheduler/)
- [Data Agent](docs/agent/)

## 技术栈

| 模块 | 主要技术 |
| --- | --- |
| 前端 | React、TypeScript、Tailwind CSS |
| 后端 | Java、Spring Boot |
| 工作流编排 | Apache DolphinScheduler |
| 数据集成 | Apache Flink CDC |
| AI Agent | Python |
| 部署 | Docker、Docker Compose |

## 上游项目与致谢

Yak Ops 基于并扩展了以下开源项目：

- [Apache DolphinScheduler](https://github.com/apache/dolphinscheduler)：工作流调度及相关基础能力。
- [Apache Flink CDC](https://github.com/apache/flink-cdc)：CDC 运行时与数据集成连接器，基于 Flink CDC 3.7.0。

感谢 Apache 软件基金会及所有上游项目贡献者的工作。

Yak Ops 对上游项目进行了适配和扩展，是独立开源项目，并非 Apache 软件基金会官方项目，也未获得其官方背书。

## 许可证

Yak Ops 使用 [Apache License 2.0](LICENSE)，同时遵循相关第三方组件的许可证要求。

有关许可证和上游代码归属的详细信息，请参阅：

- [LICENSE](LICENSE)
- [NOTICE](NOTICE)
- [UPSTREAM.md](UPSTREAM.md)
- [Flink CDC LICENSE](yak-ops-cdc/LICENSE)
- [Flink CDC NOTICE](yak-ops-cdc/NOTICE)
- [Flink CDC UPSTREAM](yak-ops-cdc/UPSTREAM.md)

## 参与项目

欢迎体验、交流和参与 Yak Ops 共建。

- [GitHub 仓库](https://github.com/weifuwan/yak-ops)
- [提交问题或建议](https://github.com/weifuwan/yak-ops/issues)
- [查看项目文档](https://github.com/weifuwan/yak-ops/tree/main/docs)

感谢每一位关注和支持 Yak Ops 的朋友。我们会持续打磨产品，让数据工程变得更加简单、连贯。
