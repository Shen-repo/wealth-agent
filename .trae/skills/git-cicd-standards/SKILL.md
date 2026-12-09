---
name: git-cicd-standards
description: 存储 Git 提交规范、分支策略、PR 评审与 CI/CD 流水线规范。当用户要求规范提交、制定分支策略、配置 CI/CD 或评审工程化配置时使用。不用于业务功能编码。
---

# Git 与 CI/CD 规范

## 适用前提

本仓库尚未初始化 Git（2026-12-08 核实），根目录无 `.gitignore`。本 skill 在 `git init` 之后适用；未初始化时不得套用提交、分支与 PR 规则，只能用于规划。

## 一、提交规范（Conventional Commits）
- 格式：`<type>(<scope>): <subject>`。
- type：feat（新功能）、fix（修复）、docs、style、refactor、perf、test、build、ci、chore。
- subject 用祈使句、小写开头、不加句号、不超过 50 字符。
- 破坏性变更加 `!` 或 `BREAKING CHANGE`；关联 issue 可加 `Closes #123`。
- 一次提交只做一件事，不把无关改动混在一个 commit。

## 二、分支策略
- 默认 Trunk-Based：单人/小团队在主干开发，短生命周期分支频繁合并回主干，适合本项目快速迭代。
- 分支命名：`feature/xxx`、`fix/xxx`、`hotfix/xxx`、`chore/xxx`。
- 分支存活越短越好，避免长期游离分支。
- Git Flow（master + develop + feature/release/hotfix）仅在多版本并行发布时启用，不作为默认。

## 三、PR 评审
- 一次 PR 聚焦单一目标，改动量适中（核心改动建议 < 400 行）。
- PR 描述：背景、改动点、测试方式、影响范围。
- 评审关注：正确性、边界、安全、性能、可维护性，而非个人风格。
- 未通过 CI 或评审不合并；合并用 squash 或 rebase 保持历史清晰。

## 四、CI/CD 流水线阶段
- 构建：依赖安装、编译、静态检查（lint、格式）。
- 测试：单元测试必跑，集成测试按需；任一失败阻断合并。
- 安全：依赖漏洞扫描、SAST；关键分支强制。
- 产物：构建制品（jar/image）并版本化、可追溯。
- 部署：自动部署到开发/测试环境，生产用审批或渐进发布。

## 五、自动化门禁
- 主分支保护：禁止直接 push，强制 PR + 评审 + CI 通过。
- 质量门禁：覆盖率阈值、代码规范检查、安全扫描不通过则拦截。
- 门禁应快速反馈（分钟级），失败信息明确可复现。

## 六、部署策略
- 蓝绿：两套环境切换，快速回滚，成本翻倍。
- 金丝雀：小流量灰度，逐步放量，观察指标。
- 滚动：逐批替换实例，无额外环境，回滚较慢。
- 回滚：制品可回退；引入数据库迁移时需向前兼容（先加列后删列）。

## 七、环境与配置
- 环境隔离：dev/test/staging/prod 独立，配置不硬编码、不入库不入镜像。
- 密钥管理：用密钥管理系统，不入代码库、不进日志。
- 数据库迁移：引入数据库迁移时适用，迁移脚本版本化（Flyway/Liquibase）随发布执行；当前 Mock 阶段无迁移。

## 八、.gitignore 基线清单
仅给出清单，不在本次改动中创建文件。初始化仓库后应包含：
- `target/`
- `node_modules/`
- `dist/`
- `data/agent-state/`
- `.env` 与 `.env.*`
- `eval-*.json`
- `.DS_Store`
- `.screenshots/`

## 九、本项目流水线
- JDK 21，使用 Maven Wrapper。
- 合并门禁：`./mvnw test`（当前 70 个用例，覆盖 Web 鉴权与流式、MCP 契约、合规、工具边界与 Actuator 指标），失败即阻断。
- 后端打包：`./mvnw -Pmcp-server package`（MCP Server 入口）。
- 前端构建：`npm ci && npm run build`（含 `vue-tsc` 类型检查）。
- 启动冒烟：双入口各做一次健康检查——Agent 8080、MCP Server 8081。

## 十、评测回归门禁
- 涉及提示词、工具、Skill 的变更必须跑 127 题评测。
- 均分不得低于基线 4.49/5（五维加权口径）。
- 「响应时延实测」四题首 token 不超过 5/8/15 秒预算（简单问答/产品洞察/资产配置/深度研究）。
- 红线 0 容忍：编造、承诺收益、诱导交易任一出现即阻断合并。
