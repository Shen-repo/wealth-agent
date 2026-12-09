# 项目协作约定（AGENTS）

本文件对所有在本仓库工作的 AI 助手生效。开始改代码前，先按任务类型加载对应 Skill，再动手。

## 一、改代码前必须加载的 Skill

| 任务类型 | 必须先加载 | 说明 |
|---|---|---|
| 修改 Java 后端代码（`wealth-agent/src/main/java`） | `java-dev-standards` | 命名、OOP、集合、并发、异常日志、注释与 Javadoc、本项目包结构与无 Lombok 约定 |
| 修改前端代码（`wealth-agent-frontend/src`） | `ui-consistency-standards` | Element Plus 使用约定、设计令牌、流式对话四态、状态样式一致性 |
| 编写或修改测试 | `test-standards` + `java-dev-standards` | 测试分层、AAA、断言、离线约定；Java 侧 JUnit 5 / AssertJ 细节 |
| 新增或变更 HTTP / SSE / MCP 契约 | `api-design-standards` | 扁平响应、错误表达、SSE 事件、MCP 工具 schema 与鉴权 |
| 拆解需求、写验收标准 | `requirement-breakdown` | 垂直切片、DoD、Agent 类需求验收口径、MCP 契约影响面 |
| 提交、分支、CI、评测门禁 | `git-cicd-standards` | 提交规范、流水线、127 题回归门禁 |
| 引入数据库、缓存、消息队列、分布式组件 | `database-middleware-standards` | 当前为 Mock 阶段，未引入真实存储前只作参考 |

Skill 位于 `.trae/skills/`，通过 Skill 工具加载（或输入 `/技能名`）。未加载对应 Skill 时，不得声称改动「符合项目规范」。

## 二、项目事实（改动前先对齐）

- Java 21 + Spring Boot 4.2.0 + AgentScope 2.0.5 + MCP Java SDK 0.17.2（Streamable HTTP）
- 双启动入口：Agent 8080（`com.shen.WealthAgentApplication`）、MCP Server 8081（`com.shen.wealthagent.mcp.McpServerApplication`，`-Pmcp-server -Dspring-boot.run.profiles=mcp`）
- 包职责：`domain` 数据 record、`repository` 取数（Mock）、`tool` 原子工具、`skill` 场景编排、`mcp` 协议适配、`trace` 链路追溯、`web` 接入与合规
- 无 Lombok、无 WebFlux、无数据库 / ORM / Redis / MQ；数据全部来自 `InMemoryDataRepository`
- 密钥只经环境变量注入（`DEEPSEEK_API_KEY`、`MCP_AUTH_TOKEN`），缺失时 `EnvGuard` 启动失败，禁止写回配置文件
- 前端 Vue3 + Vite + TypeScript + Element Plus + marked，默认 5173

## 三、修改后必须验证

```bash
cd wealth-agent && ./mvnw test        # 当前 70 个用例，必须全绿
cd wealth-agent-frontend && npm run build   # 含 vue-tsc 类型检查
```

涉及提示词、工具、Skill、路由逻辑的改动，还须跑 127 题评测，均分不低于基线 4.49/5（五维加权），红线问题（编造数据、承诺收益、诱导交易）0 容忍，「响应时延实测」四题首 token 不超过 5/8/15 秒预算。

## 四、硬性禁止

- 硬编码密钥、Token 或任何凭据；把密钥提交进配置文件
- 为减少样板引入 Lombok；把 `Mono` / `Flux` 扩散到业务层
- 编造产品费率、收益、持仓、行情等业务数据；绕过工具直接给数值结论
- 在数据来源未变更的情况下修改 `source` 标注
- 未经确认大范围重构与本次任务无关的代码
