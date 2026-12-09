---
name: api-design-standards
description: 存储 API 设计规范，涵盖 RESTful 契约、资源命名、HTTP 方法、状态码、错误码、分页、幂等、版本与安全。当用户要求设计接口、评审 API 或遵守接口规范时使用。不用于非接口的普通业务编码。
---

# API 设计规范

## 一、资源命名
- 用名词复数表示资源，如 `/users`、`/products`，不用动词（`/getUser`）。
- 层级关系用嵌套：`/users/{id}/holdings`；避免过深（不超过两级）。
- 小写 + 连字符（`/order-items`），不用下划线或驼峰。
- 动作型接口用子资源或动词后缀，如 `/api/chat`、`/api/chat/stream`。

## 二、HTTP 方法语义
- GET 查询、POST 创建、PUT 全量更新、PATCH 局部更新、DELETE 删除。
- GET/PUT/DELETE 必须幂等；POST 创建不保证幂等（需要时用幂等键）。
- 不滥用 POST 代替语义化方法。

## 三、状态码
- 2xx：200 成功、201 创建、204 无内容（删除成功）。
- 3xx：资源重定向。
- 4xx：400 参数错误、401 未认证、403 无权限、404 不存在、409 冲突、422 语义错误、429 限流。
- 5xx：500 服务内部错误、503 不可用；业务异常不要返回 500。

## 四、错误响应统一
- 成功响应一律返回**扁平对象**，直接放业务字段，不套 `data` 包裹。以 `POST /api/chat` 为例：`{reply, sessionId, refused, trace, elapsedMs}`。
- 当前错误表达：同步接口用 HTTP 状态码 + 中文提示（异常在 Controller 内兜底），流式接口用 SSE `error` 事件；项目暂无 `@RestControllerAdvice` 全局异常处理。
- 不额外引入调用链标识字段；调用链通过 `trace` 数组表达，排查时结合日志。
- 若后续引入业务错误码，采用「域前缀 + 4 位数字」（如 `CHAT4001`），并单独定义错误对象；禁止与现有扁平成功结构混用，禁止把错误码塞进成功响应的业务字段。

## 五、分页、排序、过滤
- 分页：`?page=1&size=20`，或游标分页 `?cursor=xxx&limit=20`（大数据量用游标）。
- 返回统一结构：`{ items, total, page, size }` 或 `{ items, nextCursor }`。
- 排序：`?sort=createdAt,desc`；过滤：`?status=active&type=xxx`。

## 六、幂等
- 本项目无写交易接口，幂等关注点在流式交互：同一 `sessionId` 的重连与重复提交应被识别，避免重复触发工具调用或重复推送。
- 客户端重连时携带原 `sessionId`，服务端据此关联同一会话；只读工具调用本身无副作用，可安全重试。
- 若后续引入有副作用的工具或写接口，再引入幂等键（`Idempotency-Key` 或请求体 `requestId`），服务端按幂等键去重，重复请求返回首次结果。

## 七、版本
- 本项目为单版本应用，统一 `/api` 前缀，不引入 `/v1`。
- 破坏性变更通过新路径（如 `/api/chat/v2`）或新增版本段承接，不原地修改既有契约。
- 新增字段向后兼容；废弃字段保留过渡期，前端不再依赖后再删除。

## 八、安全
- 鉴权：MCP endpoint 统一 Bearer Token（`MCP_AUTH_TOKEN` 环境变量注入），缺失时拒绝启动；HTTP 接口按需鉴权。
- 限流：对外接口限流防刷。
- 输入校验：服务端必须校验，不信任客户端；防注入、防超长。
- 敏感信息（密钥、token）不返回到响应，不打日志。

## 九、响应结构
- 成功响应一律为扁平对象：单个资源直接返回业务字段，列表统一包 `items`；禁止再包一层 `data`。
- 时间统一 ISO 8601（UTC）字符串，金额统一单位或分，避免浮点。
- 命名风格前后端统一 camelCase（如 `sessionId`、`elapsedMs`）。

## 十、MCP 工具契约
- 工具名用 snake_case，语义为「动词_名词」，如 `get_product_fee`、`calc_holding_profit`。
- 参数名即 JSON Schema 字段名（如 `product_name`、`user_id`），改名视为契约破坏性变更，必须同步 `McpToolCatalog`、子 Agent 提示词与 `McpContractTest`。
- 只读工具须在描述中声明（如「查询…，只读无副作用」），有副作用的工具必须显式说明。
- 按领域拆分 endpoint，每个 endpoint 只暴露本领域工具，避免子 Agent 越界调用：`/mcp/product`、`/mcp/allocation`、`/mcp/research`。
- Bearer 鉴权：请求头 `Authorization: Bearer <MCP_AUTH_TOKEN>`，缺失或错误返回 401。
- 错误以 `CallToolResult.isError = true` 表达，错误信息放文本内容；不要在成功结果里混入错误标识。

## 十一、SSE 契约
- 事件名固定三种：`delta`（文本增量）、`done`（正常结束）、`error`（异常）。
- payload 统一字段：`{type, content, sessionId, refused, trace, elapsedMs}`；`delta` 的 `content` 为增量片段，`done` 的 `content` 为空串，`error` 的 `content` 为中文错误提示。
- 超时：服务端 `SseEmitter` 超时 120s（`STREAM_TIMEOUT_MS`），超时后释放底层订阅。
- 客户端断流处理：客户端主动断开时，服务端在 `onCompletion` / `onTimeout` / `onError` 中取消订阅（`Disposable.dispose()`），不继续推送。
- 拒答场景：先推 `delta`（拒答话术）、再推 `done`，两者 `refused` 均为 `true`。
- 异常场景：统一推 `error` 事件后结束，禁止复用 `done` 承载错误。
