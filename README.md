# Wealth Agent

AI 财富管理智能体。后端以 Supervisor 编排产品洞察、资产配置、投研资讯三类场景，通过 MCP 协议调用独立部署的工具服务；前端提供 SSE 流式对话与调用链溯源。

## 架构

```text
浏览器 (5173)
   │  /api 代理
   ▼
Agent (8080) ──── MCP Streamable HTTP ────► MCP Server (8081)
   │                                        ├─ /mcp/product
   ├─ Supervisor 路由 Skill                 ├─ /mcp/allocation
   ├─ 合规前置拦截                          └─ /mcp/research
   └─ 调用链采集
```

- **Agent**：`com.shen.WealthAgentApplication`，端口 8080，负责对话编排、合规拦截与调用链采集。
- **MCP Server**：`com.shen.wealthagent.mcp.McpServerApplication`，端口 8081，按领域注册三个独立 endpoint，各自拥有独立的 Servlet 与工具集。
- **数据**：当前全部来自 `InMemoryDataRepository`（Mock），未引入数据库、缓存或消息队列。

## 技术栈

| 层 | 技术 |
|---|---|
| 后端 | Java 21、Spring Boot 4.2.0、AgentScope 2.0.5、MCP Java SDK 0.17.2（Streamable HTTP） |
| 前端 | Vue 3、Vite、TypeScript、Element Plus、marked |
| 测试 | JUnit 5、AssertJ、Mockito、Vitest |
| 质量 | Checkstyle、JaCoCo、ESLint、Prettier |
| CI | GitHub Actions |

## 目录结构

```text
wealth-agent/                    Spring Boot 后端（Agent 与 MCP Server 双入口）
  src/main/java/com/shen/wealthagent/
    config/                      智能体与 MCP 客户端装配
    compliance/                  合规红线判定
    domain/                      数据载体（record）
    repository/                  Mock 数据仓库
    tool/                        原子工具（同时是 MCP 工具 schema 来源）
    skill/                       场景编排
    mcp/                         MCP 协议适配与服务端
    trace/                       调用链采集
    web/                         HTTP / SSE 接入
wealth-agent-frontend/           Vue 3 前端
.trae/documents/                 分阶段落地文档
.trae/skills/                    项目级开发规范 Skill
.github/workflows/ci.yml         CI 流水线
```

## 快速开始

前置条件：JDK 21、Node.js 22+。Maven 使用仓库自带的 `mvnw`，无需单独安装。

### 1. 环境变量

| 变量 | 必填 | 默认值 | 说明 |
|---|---|---|---|
| `DEEPSEEK_API_KEY` | Agent 必填 | 无 | DeepSeek API Key，缺失时启动失败 |
| `MCP_AUTH_TOKEN` | MCP Server 必填 | 无 | MCP 鉴权令牌，缺失时服务拒绝启动；Agent 远程模式需与之一致 |
| `AGENT_AUTH_TOKEN` | 生产必填 | 无 | Agent HTTP 鉴权令牌；为空时不做鉴权，仅限本地开发 |
| `AGENT_RATE_LIMIT_PER_MINUTE` | 否 | `60` | 单客户端每分钟请求上限，小于等于 0 表示不限流 |
| `AGENT_GATEWAY_SECRET` | 生产推荐 | 无 | 网关身份签名密钥；配置后校验网关注入的用户标识，未配置时忽略客户端 `X-User-Id` |
| `AGENT_GATEWAY_MAX_SKEW_SECONDS` | 否 | `300` | 网关身份时间戳允许偏差，单位秒 |
| `OTEL_TRACES_SAMPLE_RATE` | 否 | `0.1` | 启用 `otlp` profile 后的追踪采样率 |
| `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT` | 否 | `http://localhost:4318/v1/traces` | OTLP 追踪上报地址 |
| `MCP_CLIENT_MODE` | 否 | `remote` | `remote` 调用 MCP Server；`local` 直接注册本地工具，供离线调试 |
| `DEEPSEEK_MODEL` | 否 | `deepseek-chat` | 模型名称 |
| `DEEPSEEK_BASE_URL` | 否 | `https://api.deepseek.com` | 模型服务地址 |
| `MCP_SERVER_PORT` | 否 | `8081` | MCP Server 端口 |
| `AGENT_STATE_DIR` | 否 | `./data/agent-state` | 多轮会话状态目录 |

密钥只经环境变量注入，禁止写入配置文件或提交仓库。完整变量清单见 [.env.example](.env.example)。

### 2. 启动 MCP Server（8081）

```bash
cd wealth-agent
export MCP_AUTH_TOKEN=<token>
./mvnw -Pmcp-server spring-boot:run -Dspring-boot.run.profiles=mcp
```

### 3. 启动 Agent（8080）

```bash
cd wealth-agent
export DEEPSEEK_API_KEY=<key>
export MCP_AUTH_TOKEN=<与上一步一致>
export AGENT_AUTH_TOKEN=<token>   # 不设置则以无鉴权模式运行，仅限本地开发
./mvnw spring-boot:run
```

如只需本地调试，可设置 `MCP_CLIENT_MODE=local`，此时无需启动 MCP Server；启动校验仍要求 `MCP_AUTH_TOKEN` 非空，可设为任意占位值。

### 4. 启动前端（5173）

```bash
cd wealth-agent-frontend
npm ci
npm run dev
```

前端已将 `/api` 代理到 `http://localhost:8080`。

### 5. Docker Compose 部署

```bash
export MCP_AUTH_TOKEN=<token>
export DEEPSEEK_API_KEY=<key>
export AGENT_AUTH_TOKEN=<token>
docker compose up -d --build
```

| 服务 | 地址 |
|---|---|
| 前端 | http://localhost:5173 |
| Agent | http://localhost:8080 |
| MCP Server | http://localhost:8081 |

- 三个服务均通过 `/actuator/health` 探活，启动顺序由健康检查控制：`mcp` → `agent` → `frontend`。
- 前端 nginx 已关闭 SSE 代理缓冲，流式响应不会被聚合。
- Agent 会话状态保存在 `agent-state` 卷中。
- 停止服务：`docker compose down`；同时删除卷：`docker compose down -v`。

健康检查：

```bash
curl http://localhost:8080/actuator/health   # Agent
curl http://localhost:8081/actuator/health   # MCP Server
```

指标（Prometheus 文本格式，含 JVM 指标与 `http.server.requests` 延迟直方图，统一带 `application` 标签）：

```bash
curl http://localhost:8080/actuator/prometheus   # Agent
curl http://localhost:8081/actuator/prometheus   # MCP Server
```

### 日志与追踪

- 默认输出控制台文本日志；叠加 `json-logs` profile 后输出 ECS 结构化 JSON，便于日志平台按字段检索：
  `--spring.profiles.active=json-logs`。
- 分布式追踪默认关闭；叠加 `otlp` profile 后开启 OpenTelemetry 追踪并按采样率导出到 OTLP HTTP 端点：
  `--spring.profiles.active=otlp`。未部署 OpenTelemetry Collector 时不要开启，否则导出器会持续重试上报。
- 两个 profile 可组合：`--spring.profiles.active=json-logs,otlp`。

## 接口

`/api` 接口支持 Bearer 鉴权、网关身份校验与按客户端限流：

- 配置 `AGENT_AUTH_TOKEN` 后，请求需携带 `Authorization: Bearer <AGENT_AUTH_TOKEN>`，否则返回 `401`。
- 单客户端每分钟超过 `AGENT_RATE_LIMIT_PER_MINUTE` 次返回 `429`，并带 `Retry-After: 60`。该限流为单实例内存兜底，多实例部署时须在网关按用户维度限流。
- 未配置令牌时不做鉴权，仅用于本地开发；生产环境必须配置。
- 容器部署时由 nginx 代理注入令牌，浏览器侧不保存令牌。

### 网关注入用户身份

配置 `AGENT_GATEWAY_SECRET` 后，网关需为每个请求注入以下请求头，服务端校验通过后才把 `X-User-Id` 作为可信身份：

| 请求头 | 说明 |
|---|---|
| `X-User-Id` | 网关认证后的用户标识 |
| `X-User-Timestamp` | Unix 秒级时间戳，与服务端偏差不得超过 `AGENT_GATEWAY_MAX_SKEW_SECONDS` |
| `X-User-Signature` | `HMAC-SHA256(secret, userId + "\n" + timestamp)` 的小写十六进制 |

- 缺失、时间戳过期或签名不符均返回 `401`，响应体 `{"message":"缺少或无效的用户身份"}`。
- 未配置 `AGENT_GATEWAY_SECRET` 时，服务端一律忽略客户端自带的 `X-User-Id`，避免绕过网关伪造身份。
- 客户ID解析优先级：网关身份 > 请求体 `userId` > `sessionId`。

### POST /api/chat

同步返回完整回复，适合脚本调用。

请求：

```json
{
  "message": "介绍一下沪深300指数基金",
  "sessionId": "可选，用于续接多轮上下文",
  "userId": "可选，用于按客户维度取数"
}
```

响应：

```json
{
  "reply": "……",
  "sessionId": "……",
  "refused": false,
  "trace": ["get_product_profile(product_name=沪深300ETF)"],
  "elapsedMs": 1234
}
```

### POST /api/chat/stream

SSE 流式返回，事件名为 `delta`、`done`、`error`，`data` 为 `ChatStreamEvent` JSON：

```json
{
  "type": "delta",
  "content": "文本增量",
  "sessionId": "……",
  "refused": false,
  "trace": [],
  "elapsedMs": 0
}
```

- `delta`：文本增量，前端追加渲染。
- `done`：本轮正常结束，携带完整调用链与总耗时。
- `error`：服务异常，前端进入失败态。
- 命中合规红线时直接返回 `delta` + `done`，不调用模型。

### MCP endpoints

| 路径 | 工具范围 |
|---|---|
| `/mcp/product` | 产品档案、费率、基金经理、净值 |
| `/mcp/allocation` | 产品筛选、持仓明细、持仓盈亏、客户画像 |
| `/mcp/research` | 指数行情、资讯检索、研报解析 |

## 质量门禁

```bash
# 后端：70 个用例 + Checkstyle + JaCoCo（行 75%、分支 45% 下限）
cd wealth-agent && ./mvnw verify

# 前端：lint + 单测 + 类型检查与构建
cd wealth-agent-frontend && npm run lint && npm run test && npm run build
```

CI 配置见 [.github/workflows/ci.yml](.github/workflows/ci.yml)，push 与 PR 到 `main` 时触发 `backend`、`frontend` 两个 job。建议在 GitHub 分支保护中将这两个 job 设为必需检查。

## 评测

127 题题库入库于 [eval/questions.json](eval/questions.json)，评测报告见 [eval-report.md](eval-report.md)。评分按工作簿「测试题评价说明」的五维加权口径（总分 5 分），当前均分基线 4.49/5，编造数据、承诺收益、诱导交易三类红线 0 容忍。

- **自动评测**：[.github/workflows/eval.yml](.github/workflows/eval.yml) 支持手动触发（可传 `baseline`）与每周一 02:00 UTC 定时执行，需在仓库 Secret 中配置 `DEEPSEEK_API_KEY`；评测不阻塞日常合并。
- **手动运行**：启动 Agent 后执行 `python3 scripts/eval.py --base-url http://localhost:8080 --token <AGENT_AUTH_TOKEN> --out eval/eval-run.json`，经 SSE 逐题采集，结果含逐题回答、调用链、首 token 与总耗时、五维评分。
- **门禁**：均分不低于 `EVAL_BASELINE`（默认 4.49）、红线数为 0，且「响应时延实测」四题首 token 不超预算（5/8/15 秒）才通过；未达标时脚本以非 0 退出。
- 仅采集回答、不判分可加 `--skip-judge`，用于快速冒烟。

## 文档

- [wealth-agent 落地实施方案](.trae/documents/wealth-agent-落地实施方案.md)
- Phase 0–6 分阶段文档（`.trae/documents/`）
- [AGENTS.md](AGENTS.md)：协作约定，改动前需按任务类型加载对应 Skill

## 说明

除业务数据为 Mock 外，接口契约、鉴权、合规拦截、调用链追溯与质量门禁均按生产标准实现。
