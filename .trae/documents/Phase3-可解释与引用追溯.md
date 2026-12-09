# Phase 3 — 可解释与引用追溯

## 一、阶段目标

每次回答都能回答「用了哪个 Skill、调了哪些工具、入参是什么、耗时多少、数据来自哪里」，满足评测的「引用可追溯」与客户现场对可解释性的要求。

## 二、调用链追溯

| 组件 | 职责 |
|---|---|
| `trace/TraceMiddleware` | 挂载在 Supervisor 上，通过 `onModelCall` / `onActing` 钩子采集模型调用与工具调用 |
| `trace/TraceCollector` | 以 `sessionId` 为键聚合单次问答的调用链，请求开始时 `start`，结束时 `finish` |
| `ChatResponse.trace` | 同步接口下发调用链字符串列表 |
| `ChatStreamEvent.trace` | 流式 `done` 事件下发调用链，同时携带 `elapsedMs` |
| 前端（Vue3） | 在气泡下方展示 trace 列表与耗时，拒答时展示 `refused` 样式 |

典型 trace 片段：

```
product_insight(message=广发沪深300ETF联接A的管理费是多少？)
```

## 三、引用可追溯

- 领域实体 `Product` / `News` / `Report` / `IndexQuote` 均带 `source` 字段（来源与时点）。
- 工具出参统一附带 `source`，如 `ProductTool` 透传 `product.source()`，`HoldingTool` 标注 `mock`。
- 模型被要求在结论中标注数据来源；Mock 阶段全部显式标注为 mock 来源，避免被误认为真实行情。

| 工具 | source 取值 |
|---|---|
| `get_product_profile` / `get_product_fee` / `get_product_nav` / `get_fund_manager` | 产品档案中的来源标注 |
| `filter_products` | 产品档案中的来源标注 |
| `get_customer_holdings` / `calc_holding_profit` / `get_customer_profile` | `mock` |
| `get_index_quote` / `search_news` / `parse_report` | 行情/资讯/研报的来源标注 |

## 四、验收与结果

| 验收项 | 结果 |
|---|---|
| 每次回答可看到子 Agent 调用链 | 通过 |
| `done` 事件包含 `trace` 与 `elapsedMs` | 通过 |
| 工具返回含 `source` 字段 | 通过 |
| 前端可展示 trace 与耗时 | 通过 |

## 五、已知缺口（P1）

- **子 Agent 内部工具调用未进入 trace**：`TraceMiddleware` 当前只挂在 Supervisor 上，trace 仅记录到 `product_insight(...)` 这一层，看不到子 Agent 内部的 `get_product_fee` 调用。补齐方式：为三个子 Agent 也挂载中间件，或在 MCP Server 侧增加工具调用审计日志后合并展示。
- Trace 仅进程内聚合，未落库，跨实例查询需配合日志平台（P2）。

> 该缺口是在 Phase 6 端到端联调时定位「子 Agent 未执行工具」问题过程中确认的，已列入 P1 改进项。
