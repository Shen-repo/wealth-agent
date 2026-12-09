# Phase 1 — MVP 三大能力域

## 一、阶段目标

按能力域拆分出「产品洞察 / 资产配置 / 财富投研」三个子 Agent，由 Supervisor 统一做意图识别与委派；原子能力封装为 11 个工具，全程禁止硬编码答案。

## 二、总体链路

```
用户提问
  → Supervisor（意图识别 / 路由 / 兜底）
  → SubAgentTool 委派到领域子 Agent
  → 子 Agent 调用原子工具取数（@Tool）
  → Repository 返回 Mock 数据
  → 模型基于返回数据生成结论
```

## 三、交付物

| 层次 | 内容 |
|---|---|
| 编排 | `config/AgentConfig.java`：1 个 Supervisor + 3 个子 Agent（`product_insight` / `asset_allocation` / `research`），通过 `SubAgentTool` 注册为工具 |
| Skill | `Skill`、`SkillRegistry`、`InMemorySkillRegistry`；`ProductInsightSkill`、`AssetAllocationSkill`、`ResearchSkill`、`ComplianceSkill`（描述 + 系统提示词来源） |
| 工具 | `ProductTool`（产品档案/费率/基金经理/净值）、`HoldingTool`（持仓明细/持仓收益）、`AssetAllocationTool`（条件筛选/客户画像）、`ResearchTool`（指数行情/资讯检索/研报解析），共 11 个 |
| 数据 | 产品档案、客户画像、持仓、净值序列、指数行情、资讯、研报（Mock） |
| 接口 | `POST /api/chat`（同步）、`GET /` 内置演示页 |

11 个工具：`get_product_profile`、`get_product_fee`、`get_fund_manager`、`get_product_nav`、`filter_products`、`get_customer_holdings`、`calc_holding_profit`、`get_customer_profile`、`get_index_quote`、`search_news`、`parse_report`。

## 四、关键设计

1. **意图路由**：Supervisor 的提示词由 `SkillRegistry` 动态生成，每个 Skill 的描述即路由依据，新增能力域只需新增 Skill 与子 Agent。
2. **强制取数约束**：Supervisor 提示词明确「未调用工具不得给出数值型结论」，避免模型凭记忆编造费率、收益、持仓等数据。
3. **统一出口**：子 Agent 只负责本域取数与作答，跨域问题由 Supervisor 二次委派，避免单 Agent 工具集过大导致选择错误。
4. **中文与话术**：所有 Agent 系统提示词要求简体中文、不承诺收益、不做投资建议式承诺。
5. **工具粒度**：一个工具对应一个取数意图（如 `get_product_fee` 只返回费率），参数与返回字段稳定，便于后续直接映射为 MCP 工具。

## 五、验收与结果

| 验收项 | 结果 |
|---|---|
| 三类典型问题（产品/持仓/资讯）可作答并给出数据 | 通过 |
| 数值来自工具返回，无编造 | 通过（抽查 trace 与工具返回一致） |
| 跨域问题可被 Supervisor 正确拆解 | 通过 |
| 首轮 127 题基线 | 完成，暴露出部分 Mock 数据缺口（Phase 5 补齐） |

## 六、遗留项

- 工具与服务同进程，无法独立部署、无法被其他系统复用 → Phase 6
- 缺流式输出，长回答感知时延偏高 → Phase 5
- 部分产品深度字段（重仓、规模、区间收益）缺失 → Phase 5 补数
