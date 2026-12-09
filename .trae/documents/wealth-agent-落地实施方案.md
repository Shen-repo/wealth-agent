# AI 财富管理智能体 — 落地实施方案与阶段总览

> 本文合并原《wealth-agent-落地实施方案》与《阶段总览》：前四章保留最初的背景、选型与架构依据，后八章为当前实际落地状态与后续规划。各阶段细节见同目录 `Phase0` ~ `Phase6` 独立文档。

## 一、背景与目标

依据评测文档《AI财富测试题1-v1205.xlsx》落地 AI 财富管理智能体，文档明确的技术约束与评测维度：

- **框架**：必须使用 AgentScope Java 版，标准 ReAct
- **实现方式**：`Skill（技能编排）+ MCP（工具取数）`，意图识别 → 命中 Skill → 调用 MCP → 模型基于返回数据生成结论，禁止硬编码答案
- **红线**：编造数据 / 承诺收益 / 诱导交易（一票否决）
- **8 大能力域**：产品洞察、资产配置、财富投研、意图识别与任务编排、多轮对话/澄清/兜底、引用可追溯、拒答与边界处理、流畅度与稳定性（含时延）

当前状态：已完成 Phase 0 ~ Phase 6，127 题全量回归均分 22.36/25（89.4%），详见第九章。

## 二、技术选型

| 项 | 选型 | 说明 |
|---|---|---|
| 智能体框架 | AgentScope Java 2.0.5 | `agentscope-core` + `agentscope-extensions-model-openai`，ReActAgent + SubAgentTool |
| 应用框架 | Spring Boot 4.2.0 / Java 21 | 提供 REST / SSE 接入层 |
| LLM | DeepSeek | OpenAI 兼容协议，`DeepSeekFormatter`，stream=true |
| 工具协议 | MCP Java SDK 0.17.2 | 服务端 Streamable HTTP，客户端 `McpClientWrapper` |
| 会话状态 | JsonFileAgentStateStore | 本地 JSON 落盘（`./data/agent-state`），后续升级 Redis/DB |
| 数据 | Mock 内存仓库 | 领域实体带 `source` 字段显式标注来源 |
| 前端 | Vue3 + Vite | 5173 端口，`fetch` + `ReadableStream` 增量渲染，展示 trace/耗时/拒答 |

## 三、总体架构

```
接入层   Spring Boot Web：POST /api/chat（同步）、POST /api/chat/stream（SSE）
   │
智能体层 Supervisor（意图识别 / 路由 / 兜底）
   ├─ product_insight   子 Agent ──┐
   ├─ asset_allocation  子 Agent ──┼─ MCP Client（Bearer 鉴权）
   └─ research          子 Agent ──┘
                                    │ Streamable HTTP :8081
工具层   MCP Server（独立进程）：/mcp/product、/mcp/allocation、/mcp/research
   │
数据层   Repository 接口 → InMemoryDataRepository（Mock）
```

Agent 与 MCP Server 为同一 jar 的双启动入口、双进程部署，共享 `domain` / `repository` / `tool` 包。

## 四、关键设计决策

1. **Supervisor-Worker 多智能体**：Supervisor 依据 `SkillRegistry` 动态生成路由提示词，通过 `SubAgentTool` 委派三个领域子 Agent，满足「多智能体协同 + 标准 ReAct」。
2. **真 MCP 协议**：工具不再是本地 `@Tool` 假 MCP，而是独立 MCP Server 提供 11 个工具，按领域拆 3 个 endpoint，Agent 以 MCP Client 接入。
3. **强制取数**：提示词约束「未调用工具不得给出数值结论」，避免模型凭记忆编造费率、收益、持仓。
4. **可解释性**：`TraceMiddleware` + `TraceCollector` 按 `sessionId` 聚合调用链，经 `trace` 字段下发，前端展示；工具返回统一带 `source`。
5. **合规前置**：`ComplianceService` 在模型调用前拦截硬红线（收益承诺/保本/诱导），`refused=true` 直接返回合规话术。
6. **密钥治理**：`DEEPSEEK_API_KEY` / `MCP_AUTH_TOKEN` 全部环境变量注入，缺失时 `EnvGuard` 启动即失败；仓库零明文密钥。
7. **权限门处理**：AgentScope 将 MCP 工具视为外部工具，无人值守时默认审批自动拒绝，子 Agent 显式设置 `permissionContext(BYPASS)`（工具集仅含只读查询），详见 Phase 6 文档 10.2。

## 五、数据模型（Mock）

| 实体 | 字段要点 |
|---|---|
| Customer | user_id、risk_level（R1~R5）、年龄、期限、资金 |
| Product | code、name、type（FUND/WEALTH/INSURANCE）、asset_class、risk_level、费率、经理、业绩基准、source |
| Holding | user_id、product_code、market_value、cost_amount |
| Nav | product_code、date、nav |
| News / Report | 标题、正文、source（研报含观点/评级） |
| IndexQuote | 标的代码、名称、点位/价格、涨跌幅、source |

## 六、工具清单（11 个）

| 工具 | 用途 | 能力域 | MCP endpoint |
|---|---|---|---|
| `get_product_profile` | 产品档案（类型/标的/策略/风格） | 产品洞察 | `/mcp/product` |
| `get_product_fee` | 管理费/托管费 | 产品洞察 | `/mcp/product` |
| `get_fund_manager` | 基金经理履历 | 产品洞察 | `/mcp/product` |
| `get_product_nav` | 净值序列 | 产品洞察 | `/mcp/product` |
| `filter_products` | 多条件筛选（风险/收益/回撤/规模等 8 参数） | 资产配置 | `/mcp/allocation` |
| `get_customer_holdings` | 客户持仓明细 | 资产配置 | `/mcp/allocation` |
| `calc_holding_profit` | 持仓盈亏计算 | 资产配置 | `/mcp/allocation` |
| `get_customer_profile` | 客户画像 | 资产配置 | `/mcp/allocation` |
| `get_index_quote` | 指数/黄金行情 | 财富投研 | `/mcp/research` |
| `search_news` | 资讯检索（含政策类） | 财富投研 | `/mcp/research` |
| `parse_report` | 研报结构化解析 | 财富投研 | `/mcp/research` |

## 七、Skill 清单

已实现：`ProductInsightSkill`、`AssetAllocationSkill`、`ResearchSkill`、`ComplianceSkill`，由 `SkillRegistry` 统一注册并生成 Supervisor 路由提示词。

基金/理财/保险三类产品洞察、持仓诊断、资产配置方案、财富投研、深度研究等场景，由上述领域 Skill 的提示词分支覆盖；新增能力域只需新增 Skill 与子 Agent。

## 八、工程结构

```
com.shen.wealthagent
├── config/       AgentScope 装配、EnvGuard
├── domain/       Product/Holding/Nav/News/Report/Customer/IndexQuote
├── mcp/          MCP Server 启动类、Streamable 配置、工具契约、鉴权、配置属性
├── repository/   查询接口 + InMemoryDataRepository
├── skill/        Skill 接口、4 个 Skill 实现、SkillRegistry
├── tool/         4 个原子能力类（11 个工具方法）
├── trace/        TraceMiddleware、TraceCollector
├── compliance/   ComplianceService（合规红线判定）
└── web/          ChatController、ChatRequest/Response/StreamEvent
```

## 九、分阶段实施与状态

| 阶段 | 主题 | 状态 | 核心产出 | 文档 |
|---|---|---|---|---|
| Phase 0 | 工程骨架 | ✅ | Spring Boot 4.2 + AgentScope 装配、Mock 仓库、`/api/chat` | [Phase0-工程骨架.md](./Phase0-工程骨架.md) |
| Phase 1 | MVP 三大能力域 | ✅ | Supervisor + 3 子 Agent、4 个 Skill、11 个工具 | [Phase1-MVP三大能力域.md](./Phase1-MVP三大能力域.md) |
| Phase 2 | 多轮对话与合规边界 | ✅ | 会话持久化、澄清/兜底、硬红线拦截 | [Phase2-多轮对话与合规边界.md](./Phase2-多轮对话与合规边界.md) |
| Phase 3 | 可解释与引用追溯 | ✅ | trace 下发、`source` 溯源字段 | [Phase3-可解释与引用追溯.md](./Phase3-可解释与引用追溯.md) |
| Phase 4 | 深度研究与统一口径 | ✅ | 多产品对比、持仓盈亏、政策解读 | [Phase4-深度研究与统一口径.md](./Phase4-深度研究与统一口径.md) |
| Phase 5 | 流式性能与评测回归 | ✅ | SSE、Vue3 前端、127 题回归（22.36/25） | [Phase5-流式性能与评测回归.md](./Phase5-流式性能与评测回归.md) |
| Phase 6 | MCP 服务化与密钥治理 | ✅ | 独立 MCP Server、Bearer 鉴权、密钥外置 | [Phase6-MCP服务化与密钥治理.md](./Phase6-MCP服务化与密钥治理.md) |

阶段划分依据：Phase 0–1 先立骨架再按域铺开，保证主链路可跑通；Phase 2–3 补齐对话体验与可解释性；Phase 4–5 提升深度能力并用全量题库形成可比基线；Phase 6 将本地工具升级为标准 MCP 服务并完成密钥治理。

## 十、后续规划（P1 / P2）

| 优先级 | 方向 | 目标 |
|---|---|---|
| P1 | RAG 知识库 | 产品说明书、研报、政策文件入库，工具层增加检索召回 |
| P1 | 评测与调优闭环 | 127 题纳入 CI 门禁（均分/红线双阈值）+ 人工抽检抽样表 |
| P1 | Trace 完整性 | 子 Agent 内部工具调用上报 trace，补充 MCP Server 侧调用审计 |
| P2 | Skill YAML 外置 | Skill 描述/提示词/路由关键词外置为配置 |
| P2 | 可观测与韧性 | 结构化日志、指标埋点、MCP 调用超时/重试/熔断 |
| P2 | 会话存储升级 | JSON 文件 → Redis/DB，支持多实例部署 |
| P2 | 工程拆分 | 单 jar 双入口 → 多 Maven module（agent / mcp-server / domain） |

## 十一、贯穿性要求（对应客户现场诉求）

| 要求 | 落地方式 |
|---|---|
| 工程化手段 | 分层包结构、接口化 Repository、契约测试、环境变量配置、Maven profile 双启动 |
| 贴合客户现场 | 真实 MCP 协议（Streamable HTTP + Bearer）、三个领域 endpoint 隔离、独立部署形态 |
| 效果可验证 | 127 题全量回归 + 5 题抽测 + 前后时延对比，评测产物可复查 |
| 生产标准（数据除外） | 密钥外置与 fail-fast、鉴权、契约测试；数据仍为 Mock 并显式标注 `source=mock` |

## 十二、验证方式

```bash
# 1. MCP Server（8081）
MCP_AUTH_TOKEN=dev-token ./mvnw spring-boot:run -Pmcp-server -Dspring-boot.run.profiles=mcp

# 2. Agent（8080，需 DEEPSEEK_API_KEY）
MCP_AUTH_TOKEN=dev-token ./mvnw spring-boot:run

# 3. 自动化测试（不依赖外部 MCP 进程）
./mvnw test

# 4. 端到端提问
curl -N -X POST http://localhost:8080/api/chat/stream \
  -H 'Content-Type: application/json' \
  -d '{"message":"广发沪深300ETF联接A的管理费是多少？","sessionId":"verify-1"}'
```

预期：回答给出管理费 0.15%/年、托管费 0.05%/年；`done` 事件含 trace 与 elapsedMs；服务端日志出现 `Executing 2 tool calls`。评测产物：`eval-report.md`、`eval-details.json`、`eval-scores.json`。
