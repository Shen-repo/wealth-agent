# wealth-agent-frontend

财富智能体的 Vue 3 前端，提供流式对话、Markdown 渲染与调用链展示。后端启动方式见[根目录 README](../README.md)。

## 功能

- 通过 `POST /api/chat/stream` 建立 SSE 流式对话。
- `delta` 事件增量追加文本并实时渲染 Markdown。
- `done` 事件展示本轮工具调用链与耗时；`error` 事件进入失败态。
- 合规拒答单独标记，不复用正常回答样式。
- 携带 `sessionId` 续接多轮上下文。

## 技术栈

Vue 3、TypeScript、Vite、Element Plus、marked、Vitest、ESLint、Prettier。

## 开发

```bash
npm ci
npm run dev
```

开发端口 `5173`，`/api` 由 Vite 代理到 `http://localhost:8080`，需先启动后端 Agent。若 Agent 配置了 `AGENT_AUTH_TOKEN`，启动前端前导出同名环境变量，代理会自动注入 Bearer 头。

## 常用脚本

| 命令                   | 说明                                  |
| ---------------------- | ------------------------------------- |
| `npm run dev`          | 启动开发服务器                        |
| `npm run build`        | 类型检查（`vue-tsc`）并构建到 `dist/` |
| `npm run preview`      | 预览构建产物                          |
| `npm run lint`         | ESLint 检查                           |
| `npm run lint:fix`     | ESLint 自动修复                       |
| `npm run format`       | Prettier 格式化                       |
| `npm run format:check` | 校验格式                              |
| `npm run test`         | Vitest 单次运行                       |
| `npm run test:watch`   | Vitest 监听模式                       |

## 目录结构

```text
src/
  App.vue              对话主界面：发送、流式接收、Markdown 渲染、调用链展示
  App.spec.ts          组件测试：欢迎态、流式渲染、错误/拒答、重复提交、新会话
  main.ts              应用入口
  style.css            全局样式
  utils/sse.ts         SSE 帧解析（纯函数）
  utils/sse.spec.ts    SSE 解析单元测试
default.conf.template  容器部署时的 nginx 配置模板（运行时注入 Agent 令牌）
```

## 质量门禁

```bash
npm run lint && npm run test && npm run build
```

## 部署

容器化部署使用根目录的 `docker-compose.yml`。运行镜像内由 nginx 托管静态资源，并将 `/api` 反向代理到 `agent:8080`；[default.conf.template](default.conf.template) 已关闭代理缓冲并放宽读超时，保证 SSE 增量不被聚合。Agent 令牌由容器环境注入，浏览器侧不可见。

## 相关文档

- [根目录 README](../README.md)：整体架构与一键部署
- [ui-consistency-standards](../.trae/skills/ui-consistency-standards/SKILL.md)：前端 UI 约定
