# Phase 6 — MCP 服务化与密钥治理

## 一、Context（为什么做）

当前项目的 11 个原子能力实际是**同名模拟**：`ProductTool` / `HoldingTool` / `AssetAllocationTool` / `ResearchTool` 中的 11 个 `@Tool` 方法通过本地 `Toolkit.registerTool()` 直接挂在子 Agent 上，Javadoc 里写的"MCP 工具"只是命名约定，不存在 MCP 协议、独立服务进程和 Client/Server 边界。同时 `application.yml` 第 9 行明文硬编码了 DeepSeek API Key，与项目"禁止提交密钥"的硬约束直接冲突。

客户现场的验收标准是生产级：工具应以独立 MCP Server 提供服务（Streamable HTTP），Agent 作为 MCP Client 接入，密钥全部经环境变量注入。本方案只做这两件事，不做 RAG、Skill 外置、评测闭环（后续阶段）。

## 二、目标与验收标准

| 目标 | 验收标准 |
|---|---|
| 真 MCP 协议 | 独立进程启动 MCP Server（端口 8081），`initialize` / `tools/list` / `tools/call` 可被标准 MCP Client 调通 |
| 服务边界清晰 | 按领域拆 3 个 Streamable HTTP endpoint：产品洞察、资产配置、投研资讯 |
| Agent 侧 Client 接入 | 3 个子 Agent 的 toolkit 通过 `McpClientBuilder.streamableHttpTransport()` 注册 MCP 工具；`remote` 模式下代码不再对业务工具调用 `registerTool`（`local` 仅用于单测） |
| 鉴权 | MCP Server 校验 `Authorization: Bearer <token>`，未授权返回 401 |
| 密钥治理 | 仓库中零明文密钥；缺失必需环境变量时应用**启动即失败**并提示变量名 |
| 可回归 | `mvn test` 通过，新增 MCP 契约测试；端到端提问由 MCP 远程取数并返回正确业务数据（trace 完整性见 10.5） |

## 三、技术可行性（已核实）

- `agentscope-core:2.0.5` 传递引入 `io.modelcontextprotocol.sdk:mcp-core:0.17.2`，本地仓库已存在，Maven Central 可达（HTTP 200）。
- 服务端：`io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider`（含 Builder）+ `McpServer.sync(provider).tools(...).build()`，已确认类与方法存在。
- 客户端：`McpClientBuilder.create(name).streamableHttpTransport(url).header(k,v).buildSync()` → `McpClientWrapper`；`Toolkit.registerMcpClient(wrapper)` 返回 `Mono<Void>`，已确认签名。
- 4 个工具类均为 `@Component`，MCP Server 可直接注入复用，业务逻辑零重写。

## 四、架构设计

```
┌──────────────────────┐        Streamable HTTP (8081)        ┌──────────────────────┐
│  Agent 应用 (8080)    │ ───────────────────────────────────► │  MCP Server (8081)   │
│  Supervisor          │  /mcp/product    Bearer Token        │  11 个工具            │
│   ├ product_insight  │  /mcp/allocation                     │  = 复用现有 Tool Bean │
│   ├ asset_allocation │  /mcp/research                       │  + Repository/InMemory│
│   └ research         │                                      │                      │
└──────────────────────┘                                      └──────────────────────┘
        同一 jar，双启动入口，共享 domain / repository / tool 包
```

- **Endpoint 划分**（按领域隔离，避免子 Agent 越界调工具）：
  - `/mcp/product`：`get_product_profile`、`get_product_fee`、`get_fund_manager`、`get_product_nav`
  - `/mcp/allocation`：`filter_products`、`get_customer_holdings`、`calc_holding_profit`、`get_customer_profile`
  - `/mcp/research`：`get_index_quote`、`search_news`、`parse_report`
- **进程隔离**：新增 `McpServerApplication`，用 `@ComponentScan` 只扫描 `mcp`、`repository`、`tool` 三个包（`domain` 仅作为数据结构被引用，无需注册为 Bean），不加载 `AgentConfig` / `Skill` / `ChatController`，避免 MCP Server 进程依赖 DeepSeek 配置。
- **配置隔离**：`application-mcp.yml`（`server.port: 8081`、`mcp.auth-token`），通过 `--spring.profiles.active=mcp` 启动。
- **返回契约**：工具 handler 返回字符串（业务层已保证为 JSON 字符串），由 `McpToolCatalog.spec()` 原样包装为 `TextContent` 放入 `CallToolResult`，`isError=false`。
- **不引入运行时降级开关**：MCP 不可用时 Agent 启动失败（fail-fast），符合生产预期，也避免双链路维护成本。实现中额外增加了 `mcp.client.mode=local`，仅用于单元测试与离线调试，不参与生产决策（见 10.4）。

## 五、文件级改动

### 新增

| 文件 | 职责 |
|---|---|
| `mcp/McpServerApplication.java` | MCP Server 独立启动入口，限定扫描范围 |
| `mcp/McpStreamableConfig.java` | 注册 3 个 `ServletRegistrationBean` + 各自 `HttpServletStreamableServerTransportProvider` + `McpServer` |
| `mcp/McpToolCatalog.java` | 11 个工具的 `McpSchema.Tool`（name/description/inputSchema）与 handler 映射，集中维护契约 |
| `mcp/McpAuthFilter.java` | Bearer Token 校验 Filter |
| `mcp/McpProperties.java` | `@ConfigurationProperties("mcp")`：auth-token、路径前缀 |
| `config/EnvGuard.java` | 启动时校验 `DEEPSEEK_API_KEY`、`MCP_AUTH_TOKEN` 非空，缺失抛异常并提示 |
| `src/test/java/.../McpContractTest.java` | 启动 MCP 上下文 → Client 连接 → 断言 3 个 endpoint 工具数与 2 次 `callTool` |
| `src/test/java/.../McpRemoteToolkitTest.java` | 真实 Streamable HTTP 客户端经 `Toolkit.registerMcpClient` 注册并执行工具，验证 Agent 侧接入链路 |
| `src/main/resources/application-mcp.yml` | MCP Server 端口与鉴权配置 |

### 修改

| 文件 | 改动 |
|---|---|
| `pom.xml` | 显式声明 `io.modelcontextprotocol.sdk:mcp-core:0.17.2`（版本与 agentscope 传递依赖对齐），避免隐式锁定 |
| `application.yml` | 删除明文 Key，改为 `${DEEPSEEK_API_KEY:}`；新增 `mcp.client.*` 三个 URL 与 token 引用 |
| `config/AgentConfig.java` | 三个子 Agent 的 toolkit 装配：`registerTool(...)` → `registerMcpClient(mcpClientXxx)`；新增 3 个 `@Bean McpClientWrapper`（`buildSync()` + `header` 鉴权），并在注册后 `block()` 保证初始化完成；补充子 Agent 的 `permissionContext`（见 10.2） |
| `src/main/java/.../tool/*.java` | 业务方法不变；仅补充说明注释（不再作为 Agent 直连工具） |
| `WealthAgentSmokeTest.java` | 移除已失效的 `@Autowired Toolkit` 与工具名断言，改为断言 Supervisor / 产品洞察子 Agent 装配成功，并校验产品与持仓仓储可查询；测试统一使用 `mcp.client.mode=local` 避免依赖外部 MCP 进程 |
| `.gitignore` | 追加 `.env`、`data/agent-state/`（会话落盘产物不应入库） |

## 六、实施步骤

1. **密钥治理先行**（独立可验）：`application.yml` 外置 → 新增 `EnvGuard` → 本地用 `export DEEPSEEK_API_KEY=... MCP_AUTH_TOKEN=dev-token` 启动，验证缺失时报错、存在时正常。
2. **MCP Server 骨架**：新增启动类、配置类、Properties，先只注册 1 个工具（`get_product_profile`），用 curl 验证 `initialize` 与 `tools/list`。
3. **工具全量迁移**：`McpToolCatalog` 补齐 11 个工具的 inputSchema 与 handler（参数从 `CallToolRequest.arguments()` 取，复用 Tool Bean），逐域验证 `tools/call`。
4. **鉴权**：`McpAuthFilter` + 401 验证。
5. **Agent 侧切换**：`AgentConfig` 改为 3 个 MCP Client 注册，逐个子 Agent 验证工具可见性与调用。
6. **测试与端到端**：修正 SmokeTest、新增 McpContractTest、前端提问验证 trace。

## 七、验证方案

```bash
# 0. 环境变量
export DEEPSEEK_API_KEY=<key> MCP_AUTH_TOKEN=dev-token

# 1. 缺变量应启动失败
unset DEEPSEEK_API_KEY && ./mvnw spring-boot:run   # 期望 fail-fast 并提示变量名

# 2. 启动 MCP Server（两个启动类需用 maven profile 指定主类）
./mvnw spring-boot:run -Pmcp-server -Dspring-boot.run.profiles=mcp

# 3. 协议连通（initialize）
curl -s -X POST http://localhost:8081/mcp/product \
  -H 'Content-Type: application/json' -H 'Accept: application/json, text/event-stream' \
  -H 'Authorization: Bearer dev-token' \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"curl","version":"1"}}}'

# 4. 未授权应 401
curl -s -o /dev/null -w '%{http_code}\n' -X POST http://localhost:8081/mcp/product -H 'Content-Type: application/json' -d '{}'

# 5. 启动 Agent 应用，前端提问
./mvnw spring-boot:run   # 8080
# 访问 http://localhost:5173，提问"广发沪深300ETF联接A的管理费是多少？"
# 期望：回答给出管理费 0.15%/年，服务端日志出现 "Executing 2 tool calls"
# 说明：当前 trace 仅到子 Agent 层级，看不到 MCP 工具名（见 10.5 遗留项）

# 6. 测试
./mvnw test
```

抽查 5 道评测题（id 1 / 10 / 25 / 90 / 12），对比改造前后回答一致性与时延（计划时预期 +50~150ms；实测结果见 10.3）。

## 八、风险与应对

| 风险 | 应对 |
|---|---|
| `registerMcpClient` 异步初始化导致首个请求工具未就绪 | `@Bean` 内 `buildSync()` 后立即 `registerMcpClient(...).block()`，并加启动日志打印工具数 |
| 两个启动类同包扫描冲突 | MCP 启动类显式 `@ComponentScan` 白名单，不含 `config`/`skill`/`web` |
| Streamable HTTP 需要同时支持 JSON 与 SSE 响应 | 配置类按 SDK 默认 `Accept` 协商；curl 与 Client 验证覆盖两种 |
| 工具 schema 手工维护易漂移 | 契约测试断言工具名集合，与 `McpToolCatalog` 单一来源 |
| 时延上升 | 本机回环，预计 <150ms；如超阈值，后续再做同进程内嵌传输 |

## 九、不在本期范围

- RAG 知识库、Skill YAML 外置、评测门禁与人工抽检流程（P1/P2）
- 会话存储从 JSON 文件升级 Redis/DB
- 结构化日志与指标埋点、限流熔断
- 多 Maven module 拆分

## 十、实施与验证结果

### 10.1 已交付

| 项 | 结果 |
|---|---|
| 双启动入口 | Agent `com.shen.WealthAgentApplication`（8080）/ MCP Server `com.shen.wealthagent.mcp.McpServerApplication`（8081），Maven profile `mcp-server` 切换主类 |
| MCP 服务 | 3 个 Streamable HTTP endpoint：`/mcp/product`（4 工具）、`/mcp/allocation`（4 工具）、`/mcp/research`（3 工具），共 11 个工具 |
| 鉴权 | `McpAuthFilter` 校验 `Authorization: Bearer <MCP_AUTH_TOKEN>`，未授权返回 401 |
| 密钥治理 | `DEEPSEEK_API_KEY` / `MCP_AUTH_TOKEN` 全部环境变量注入，缺失时 `EnvGuard` fail-fast；`.env` 已加入 `.gitignore` |
| 自动化测试 | 8/8 通过：`McpContractTest`（3，含工具清单/调用/401）、`McpRemoteToolkitTest`（1，真实 HTTP 客户端经 Toolkit 执行）、`WealthAgentSmokeTest`（3）、`WealthAgentApplicationTests`（1） |

### 10.2 端到端联调中发现并修复的缺陷

**现象**：改造后 MCP 工具注册成功（模型请求中可见 4 个工具 schema），但子智能体只回复「我来查询…」不真正调用工具，最终答「无法提供具体数值」。

**根因**：AgentScope 2.0.5 的权限门（`PermissionEngine`）把经 `registerMcpClient` 注册的 MCP 工具视为需人工审批的外部工具；无人值守服务端因「用户不可用」自动拒绝，工具调用被静默丢弃。

**对照证据**（同题、同模型、同提示词）：

| 工具注册方式 | ToolExecutor 是否执行 | 回答 |
|---|---|---|
| `registerTool`（本地 @Tool） | 执行 2 个工具 | 0.15% / 0.05% ✅ |
| `registerMcpClient`（MCP，修复前） | 未执行 | 「无法提供具体数值」 ❌ |
| `registerMcpClient`（MCP，修复后） | 执行 2 个工具 | 0.15% / 0.05% ✅ |

**修复**：为三个子 Agent 设置 `permissionContext(PermissionContextState.builder().mode(PermissionMode.BYPASS).build())`。其工具集仅含内部只读查询工具、无写操作，且服务端无人工审批通道，放行是合理取舍（已在代码注释中说明）。

### 10.3 端到端与抽测结果

提问「广发沪深300ETF联接A（270010）的管理费是多少？」→ 回答管理费 0.15%/年、托管费 0.05%/年，服务端日志出现 `Executing 2 tool calls`。

| 题号 | 考点 | 改造前 | 改造后 | 变化 |
|---|---|---|---|---|
| 1 | 产品类型/跟踪标的 | 9905ms | 4666ms | -53% |
| 10 | 黄金持仓盈亏 | 12864ms | 8467ms | -34% |
| 25 | 易方达蓝筹近一年收益 | 11876ms | 6355ms | -46% |
| 90 | 两只黄金 ETF 对比 | 16445ms | 9358ms | -43% |
| 12 | 国常会政策解读 | 21201ms | 12194ms | -42% |

时延为单次抽测，含模型波动；MCP 同机 HTTP 的额外开销在毫秒级。

### 10.4 相对原计划的必要偏差

- 增加 `mcp.client.mode=remote|local` 双模式：`remote` 为生产默认（真实 MCP 协议），`local` 仅用于单元测试与离线调试，保证 `mvn test` 不依赖外部 MCP 进程。计划原文为「不引入降级开关」，此处为测试可移植性所做的必要调整。
- 权限模式采用 `BYPASS` 而非逐工具 allow 规则：当前子 Agent 工具集已被限定为只读查询工具，后续若引入写工具需改为显式 allowlist。

### 10.5 遗留项

- trace 仍只到 Supervisor 层，看不到子 Agent 内部的 MCP 工具调用（P1）
- MCP Server 侧未记录工具调用审计日志（P1）
- MCP 客户端初始化失败时的重试/熔断策略未实现（P2）
