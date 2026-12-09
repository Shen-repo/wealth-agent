---
name: java-dev-standards
description: 存储 Java 开发规范，参考阿里巴巴 Java 开发手册的核心规约，涵盖命名、OOP、集合、并发、异常日志、注释与 Javadoc、单元测试、安全，以及 Java 生态的连接池、ORM、缓存与中间件实现选型。当用户要求遵守开发规范、编码规范、命名规范、注释规范、Javadoc 规范、阿里 Java 规范，或审查编写 Java 代码、数据库与中间件使用时使用。语言无关的数据库与中间件通用规约见 database-middleware-standards。不用于非 Java 语言的开发。
---

# Java 开发规范

本 skill 存储项目通用的 Java 开发规范，参考《阿里巴巴 Java 开发手册》。编写、审查、重构 Java 代码时按以下规约执行，冲突时以本项目既有代码风格为准。

## 适用范围与优先级

1. 本 skill 触发后，默认应用「强制」级规约。
2. 与项目现有代码风格冲突时，遵循就近一致性——与周围代码保持一致，不强行重构无关代码。
3. 只对本次改动涉及的代码应用规范，不主动大范围改动。

## 一、命名规约

### 类与接口
- 类名、接口名用 UpperCamelCase（PascalCase），如 `McpToolCatalog`、`ChatController`。
- 测试类以被测试类名 + `Test` 结尾，如 `McpContractTest`。
- 抽象类以 `Abstract` 或 `Base` 开头；异常类以 `Exception` 结尾。

### 方法与变量
- 方法名、参数名、成员变量、局部变量用 lowerCamelCase，如 `calcHoldingProfit`、`findByCode`。
- 常量（static final）全大写，单词间下划线分隔，如 `MCP_AUTH_TOKEN`、`STREAM_TIMEOUT_MS`。
- 布尔变量/方法用 `is`/`has`/`can`/`contains` 开头，避免 `flag` 这类无意义词。

### 规约细节
- 命名严禁拼音与英文混用，严禁中文字符。
- 枚举成员名全大写，单词间下划线分隔。
- POJO 布尔字段不加 `is` 前缀，否则部分框架序列化出错。
- 接口方法不加 `public` 修饰（接口方法默认 public）。

## 二、OOP 规约

- 用 `record` 表达不可变数据载体（本项目 Java 21，`Product`、`Holding`、`ChatRequest`、`ChatStreamEvent` 已用 record）。
- 优先组合优于继承。
- 方法遵循单一职责，一个方法只做一件事。
- 避免用 `Object` 作为通用参数，除非确有泛型需求。
- `equals`/`hashCode` 一起重写；record 自动实现，无需手写。

## 三、集合处理

- 判断集合为空用 `isEmpty()`，不用 `size() == 0`。
- 遍历删除用迭代器或 `removeIf`，不用 foreach 直接删除。
- 优先使用 `List.of()` / `Map.of()` 不可变集合。
- 注意 `Arrays.asList` 返回的集合不可增删。

## 四、并发处理

- 线程资源必须通过线程池提供，不允许自行 `new Thread`。
- 使用 `Executors` 时注意其无界队列风险，优先 `ThreadPoolExecutor` 显式参数。
- 简单异步优先用 Spring 的 `@Async` 或 `CompletableFuture`。
- 本项目无 WebFlux，Web 栈为 Spring MVC（`spring-boot-starter-web`）。AgentScope 的流式 API 返回 Reactor 类型（`Mono`、`Disposable`），仅用于流式事件订阅与 `Disposable.dispose()` 取消订阅，不引入响应式 Web 栈，也不要把 `Mono`/`Flux` 扩散到业务层。

## 五、异常与日志

- 异常不要用来做流程控制。
- 捕获异常后要么处理要么抛出，禁止空 `catch`。
- 日志统一用 SLF4J：`private static final Logger log = LoggerFactory.getLogger(Xxx.class)`；本项目未引入 Lombok，不使用 `@Slf4j`。
- 生产环境禁止输出 `System.out`，禁止 `e.printStackTrace()`。
- 日志信息要有意义，包含关键变量。

## 六、单元测试

语言无关的单元测试与集成测试通用规范（金字塔、AAA、Mock 原则、边界值、覆盖率等）见 `test-standards` skill，编写或评审测试时以它为准。

Java 测试框架与项目约定（JUnit 5、AssertJ、Mockito、本项目测试栈）见 [references/java-testing.md](references/java-testing.md)。

## 七、安全规约

- 用户输入必须校验，禁止直接拼接 SQL。
- 敏感信息（密钥、token）不得硬编码，走配置注入。
- 对外接口注意越权、注入、敏感信息泄露。

## 八、代码格式

- 缩进 4 空格，禁止 Tab。
- 单行不超过 120 字符。
- 空行分隔逻辑块，方法之间空一行。
- `if`/`for`/`while` 必须带大括号，即使只有一行。

## 九、注释与 Javadoc 规约

### 必须写 Javadoc
- 所有 `public` 类、接口、枚举、record：说明「职责 + 边界」，不得只复述类名。
- **类型级 Javadoc 必须包含 `@author` 与 `@since`**：`@author` 写创建者姓名或团队标识（不写邮箱、账号）；`@since` 写创建日期，格式 `YYYY-MM-DD`。
- 所有 `public` / `protected` 方法：写功能描述；有参数写 `@param`，有返回值写 `@return`，抛出异常写 `@throws`。
- 对外契约类（MCP 工具、HTTP 接口）：说明数据来源、是否只读、有无副作用。
- 配置项字段（`@Value` / `@ConfigurationProperties`）：说明来源环境变量与缺省行为。

### 私有方法与字段
- 私有方法在「为什么这样做」不直观时必须注释，不复述「做了什么」。
- 常量注释单位与取值范围，如 `/** 调用超时时间，单位秒。 */`。
- 业务口径字段必须注明口径，如「管理费率，单位 %/年」。

### 写作要求
- 中文陈述句，句号结尾；专有名词（MCP、SSE、JWT）保留英文。
- 注释解释意图与约束，禁止 `// 设置 name` 这类复述代码。
- 注释随代码同步修改，禁止保留过期注释。
- 禁止提交被注释掉的死代码；`TODO` / `FIXME` 必须带责任人与日期，如 `// TODO(xiao, 2026-12-08): MCP 工具调用审计日志`。
- 同一文件内不混用中英文注释风格。
- 新增类必须写 `@author` / `@since`；修改既有类不补造历史作者与日期，避免伪造。

### 格式
- Javadoc 用 `/** */`，`@param` 按方法签名顺序排列。
- 单行注释 `//` 与代码同缩进，`//` 后空一格。
- 注释与它所解释的代码紧邻，不空行隔断。

### 示例

```java
// 反例：复述方法名，缺参数与异常说明
/** 获取产品 */
public Product getProduct(String code) { ... }

// 正例：交代职责、数据来源、参数口径与异常
/**
 * 按产品代码查询产品档案，数据来源为本地 Mock 仓库，只读无副作用。
 *
 * @param code 产品代码，如 270010
 * @return 产品档案；代码不存在时返回空 Optional
 * @throws IllegalArgumentException 当 code 为空白时抛出
 */
public Optional<Product> findByCode(String code) { ... }

// 正例：类型级 Javadoc 带作者与创建日期
/**
 * 产品洞察类原子能力（对应 MCP 工具：产品档案 / 费率 / 基金经理 / 净值）。
 *
 * @author shen
 * @since 2026-08-15
 */
@Component
public class ProductTool { ... }
```

## 十、本项目特有约定

- Java 21 + Spring Boot 4.2.0 + AgentScope 2.0.5。
- 双启动入口：Agent（`com.shen.WealthAgentApplication`，8080）扫描 `config/compliance/domain/repository/skill/tool/trace/web`；MCP Server（`com.shen.wealthagent.mcp.McpServerApplication`，8081）扫描 `mcp/repository/tool`。
- 包职责：`domain` 数据载体、`repository` 取数、`tool` 原子能力、`skill` 场景编排、`mcp` 协议适配、`trace` 链路追溯、`compliance` 合规红线判定、`web` HTTP/SSE 接入与接口模型（Controller、Request/Response、StreamEvent）。
- 数据载体优先 `record`；工具方法即 MCP 契约，参数名就是 schema 字段名，改名必须同步 `McpToolCatalog`。
- 配置一律环境变量注入（`DEEPSEEK_API_KEY`、`MCP_AUTH_TOKEN`），禁止硬编码。
- 命名保持就近一致，参考同包现有类。

## 十一、数据库与中间件规约

> **本项目当前未启用**：无连接池、无 ORM、无缓存、无分布式锁、无调度平台，数据来自 Mock 内存仓库（`InMemoryDataRepository`）。本章仅为切换到真实存储后的选型参考，当前不得据此引入组件或改造数据访问层。

语言无关的数据库与中间件通用规约（SQL 写法、索引、事务、Redis、MQ、分库分表、国产化数据库、ES、对象存储等）见 `database-middleware-standards` skill。

Java 生态实现选型（连接池、ORM、本地缓存、分布式锁、RPC、定时任务、限流熔断、规则/工作流引擎）见 [references/java-db-middleware.md](references/java-db-middleware.md)（该文件顶部已标注未启用）。

要点速查（仅切换真实存储后参考）：
- 连接池 HikariCP / Druid；MyBatis 用 `#{}` 禁止 `${}` 拼接；JPA 指定 `Dialect`。
- 本地缓存 Caffeine；分布式锁 Redisson / Curator；RPC Dubbo / OpenFeign。
- 定时任务 XXL-Job / Elastic-Job / PowerJob；限流熔断 Sentinel / Resilience4j。

## 十二、无 Lombok 的样板约定

- 本项目不引入 Lombok，禁止为减少样板而添加 `@Data`、`@Slf4j`、`@Builder` 等注解依赖。
- 日志：每个需要日志的类手写 `private static final Logger log = LoggerFactory.getLogger(Xxx.class)`。
- 依赖注入：字段声明为 `private final`，通过构造器注入，不在字段上使用 `@Autowired`。
- 数据载体：用 Java 21 `record` 表达不可变数据，替代 Lombok `@Value` / `@Builder`；需要校验时在紧凑构造器中写。
- 简单 DTO 直接手写构造器或静态工厂，不为省样板引入第三方代码生成。

## 参考

详细规约见：
- [references/alibaba-java-rules.md](references/alibaba-java-rules.md)
- [references/java-db-middleware.md](references/java-db-middleware.md)
- [references/java-testing.md](references/java-testing.md)

语言无关的数据库与中间件通用规约见 `database-middleware-standards` skill；语言无关的测试规范见 `test-standards` skill。
