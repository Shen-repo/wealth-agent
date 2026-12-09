# Phase 0 — 工程骨架

## 一、阶段目标

在空 Spring Boot 工程上完成技术选型落地，跑通「配置装配 → Mock 数据加载 → 单次对话」的最小闭环，为后续能力域开发提供稳定底座。

## 二、范围

- 引入 AgentScope Java 与 DeepSeek 模型接入
- 建立领域模型与 Mock 数据仓库
- 暴露同步聊天接口 `POST /api/chat`
- 会话状态持久化目录约定

不包含：意图路由、Skill 编排、多子 Agent、流式输出、评测。

## 三、交付物

| 文件 | 内容 |
|---|---|
| `wealth-agent/pom.xml` | Spring Boot 4.2.0 + Java 21；`agentscope-bom 2.0.5`、`agentscope-core`、`agentscope-extensions-model-openai` |
| `src/main/resources/application.yml` | DeepSeek 模型名/地址、会话状态目录等配置项 |
| `config/AgentConfig.java` | `OpenAIChatModel`（`DeepSeekFormatter`，stream=true）、`JsonFileAgentStateStore` |
| `domain/*.java` | Product / Holding / Nav / News / Report / Customer / IndexQuote 七个领域实体 |
| `repository/*.java` | Product / Holding / Nav / Research / Customer / Report 六个接口 + `InMemoryDataRepository` 实现 |
| `web/ChatController.java` | `POST /api/chat`，构造 `RuntimeContext` 后调用 Agent |
| `WealthAgentApplication.java` | 应用启动类 |

## 四、关键决策

| 决策 | 理由 |
|---|---|
| AgentScope Java 2.0.5 + ReActAgent | 满足评测「必须使用 AgentScope Java 版」「标准 ReAct」要求 |
| DeepSeek 走 OpenAI 兼容协议 | 框架内置 `OpenAIChatModel` 适配，无需自研协议层 |
| Mock 数据放内存仓库而非 JSON 文件 | 启动即用、无外部依赖；`domain` 中保留 `source` 字段以便后续溯源 |
| Repository 先接口后实现 | 后续接真实数据源时只替换实现，不改工具与 Agent |
| 状态存 `./data/agent-state` | 本地可复现，已在 `.gitignore` 中排除 |

## 五、验收与结果

| 验收项 | 结果 |
|---|---|
| `./mvnw spring-boot:run` 启动成功 | 通过 |
| Mock 数据可查询（产品/持仓/资讯） | 通过（`WealthAgentSmokeTest` 覆盖） |
| `POST /api/chat` 返回模型回答 | 通过 |
| 会话状态落盘可恢复 | 通过 |

## 六、遗留项

- 单进程内 Agent + 工具，尚未具备独立工具服务形态 → Phase 6 解决
- 工具为本地 `@Tool` 注解注册，未走 MCP 协议 → Phase 6 解决
