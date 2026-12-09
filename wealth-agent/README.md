# wealth-agent 后端

财富智能体的 Spring Boot 服务，包含 Agent 与 MCP Server 两个独立启动入口。完整的环境准备与前端启动见[根目录 README](../README.md)。

## 双入口

| 入口 | 主类 | 端口 | 启动命令 |
|---|---|---|---|
| Agent | `com.shen.WealthAgentApplication` | 8080 | `./mvnw spring-boot:run` |
| MCP Server | `com.shen.wealthagent.mcp.McpServerApplication` | 8081 | `./mvnw -Pmcp-server spring-boot:run -Dspring-boot.run.profiles=mcp` |

Agent 负责对话编排、合规拦截与调用链采集；MCP Server 只暴露工具能力，不加载 Agent、Skill 与 Web 层。

## 包职责

| 包 | 职责 |
|---|---|
| `config` | 智能体、模型与 MCP 客户端装配 |
| `compliance` | 合规红线判定 |
| `domain` | 数据载体（record） |
| `repository` | Mock 数据仓库 |
| `tool` | 原子工具，同时是 MCP 工具 schema 来源 |
| `skill` | 场景编排 |
| `mcp` | MCP 协议适配、鉴权与服务端 |
| `trace` | 调用链采集 |
| `web` | HTTP / SSE 接入与接口模型 |

## 环境变量

| 变量 | 必填 | 默认值 |
|---|---|---|
| `DEEPSEEK_API_KEY` | Agent 必填 | 无 |
| `MCP_AUTH_TOKEN` | MCP Server 必填 | 无 |
| `AGENT_AUTH_TOKEN` | 生产必填 | 无（为空时不鉴权，仅限本地开发） |
| `AGENT_RATE_LIMIT_PER_MINUTE` | 否 | `60` |
| `AGENT_GATEWAY_SECRET` | 生产推荐 | 无（为空时不校验网关身份并忽略 `X-User-Id`） |
| `AGENT_GATEWAY_MAX_SKEW_SECONDS` | 否 | `300` |
| `OTEL_TRACES_SAMPLE_RATE` | 否 | `0.1`（启用 `otlp` profile 时生效） |
| `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT` | 否 | `http://localhost:4318/v1/traces` |
| `MCP_CLIENT_MODE` | 否 | `remote`（`local` 为离线调试） |
| `DEEPSEEK_MODEL` | 否 | `deepseek-chat` |
| `MCP_SERVER_PORT` | 否 | `8081` |
| `AGENT_STATE_DIR` | 否 | `./data/agent-state` |

密钥只经环境变量注入，禁止写入配置文件。

## 接口

- `POST /api/chat`：同步返回回复、调用链与耗时。
- `POST /api/chat/stream`：SSE，事件为 `delta` / `done` / `error`。
- `/api` 接口：配置 `AGENT_AUTH_TOKEN` 后需携带 `Authorization: Bearer <token>`，否则返回 401；单客户端每分钟超过 `AGENT_RATE_LIMIT_PER_MINUTE` 返回 429。
- 网关身份：配置 `AGENT_GATEWAY_SECRET` 后校验 `X-User-Id`、`X-User-Timestamp`、`X-User-Signature`（HMAC-SHA256），失败返回 401；未配置时忽略客户端 `X-User-Id`。多实例限流应在网关按用户维度实现，应用内限流仅作单实例兜底。
- `POST /mcp/product|allocation|research`：MCP Streamable HTTP，需 `Authorization: Bearer <token>`。
- `GET /actuator/health`：健康检查，与 `info`、`prometheus` 一同暴露，供容器探活与指标抓取。
- `GET /actuator/prometheus`：Prometheus 指标，含 JVM 指标与 HTTP 请求延迟直方图，统一带 `application` 标签。

请求与响应字段见[根目录 README](../README.md#接口)。

## 日志与追踪

- 默认控制台文本日志；`--spring.profiles.active=json-logs` 输出 ECS 结构化 JSON（`logging.structured.format.console: ecs`）。
- 追踪默认关闭（`management.tracing.enabled: false`）；`--spring.profiles.active=otlp` 时按 `OTEL_TRACES_SAMPLE_RATE` 采样并导出到 OTLP HTTP 端点，未部署 Collector 时不要开启。
- 两者可叠加：`--spring.profiles.active=json-logs,otlp`。

## 测试与质量

```bash
./mvnw verify
```

包含 70 个单元/集成测试、Checkstyle 检查，以及 JaCoCo 覆盖率门禁（行 75%、分支 45%）。

## 数据说明

当前全部数据来自 `InMemoryDataRepository`（Mock），未引入数据库、缓存或消息队列。

## 相关文档

- [根目录 README](../README.md)
- [AGENTS.md](../AGENTS.md)：协作约定与 Skill 加载要求
- [落地实施方案](../.trae/documents/wealth-agent-落地实施方案.md)
