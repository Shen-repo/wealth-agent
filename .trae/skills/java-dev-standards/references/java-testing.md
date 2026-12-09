# Java 测试实现规约（详细）

> 语言相关的 Java 测试框架与项目约定，作为 SKILL.md 第六章的补充明细。语言无关的测试通用规范（金字塔、命名原则、AAA、Mock 原则、边界值、覆盖率等）见 `test-standards` skill，本文件不再重复。

## 一、测试框架

- 单元测试用 JUnit 5（jupiter）：`@Test`、`@DisplayName`、`@ParameterizedTest`、`@BeforeEach` / `@AfterEach`。
- 断言统一用 AssertJ（`org.assertj.core.api.Assertions.assertThat`），链式断言可读性好；`spring-boot-starter-test` 同时带 JUnit 原生断言与 AssertJ，当前源码只用了 AssertJ，不要在同一测试里混用两套风格。
- Mockito 由 `spring-boot-starter-test` 提供，当前未使用；需要隔离边界依赖时可用 `mock`、`when`、`verify`，配合 `@ExtendWith(MockitoExtension.class)`。

## 二、断言与 Mock 细节

- 断言具体值而非 `assertNotNull` 了事；异常断言用 `assertThrows` 校验异常类型与信息，不靠 try-catch 吞掉。
- 谨慎使用 `any()` 通配，优先 `eq()` 精确匹配；避免过度 `verify`，只验证关键副作用。
- mock 接口而非具体类；静态方法/私有方法尽量不 mock。

## 三、集成测试

- 用 `@SpringBootTest` 拉起上下文；MCP 契约测试用 `@SpringBootTest(classes = McpServerApplication.class, webEnvironment = RANDOM_PORT)` 启动本地 MCP Server，再用标准 MCP 客户端连接，不依赖外部进程。
- Agent 侧测试用 `mcp.client.mode=local` 离线模式，避免依赖独立 MCP Server。
- 外部 DeepSeek 用 `agentscope.deepseek.api-key=test-key` 隔离，测试不发起真实模型调用。
- 本项目无数据库、缓存、消息队列，不使用容器或嵌入式数据库。
- 清理测试数据保证可重复；慢测试与快测试分离，可单独运行。

## 四、本项目约定

- 测试类与源码同包路径，位于 `src/test/java`。
- 测试框架用 JUnit 5 + AssertJ；Mockito 可用但当前未用；无 Testcontainers、无 H2。
- 现有 8 个用例分布：`McpContractTest` 3（三个 endpoint 的工具清单、调用链路与 401 鉴权）、`McpRemoteToolkitTest` 1（Agent 侧 Toolkit 注册并执行远程工具）、`WealthAgentSmokeTest` 3（上下文装配、产品查询、持仓查询）、`WealthAgentApplicationTests` 1（上下文加载）。
- 测试方法名用描述性 camelCase 表达「测什么、什么条件、期望什么」，如 `productEndpointExposesToolsAndCalls`，不用 `test1`。
- 断言带失败提示文案，说明预期，便于定位。
