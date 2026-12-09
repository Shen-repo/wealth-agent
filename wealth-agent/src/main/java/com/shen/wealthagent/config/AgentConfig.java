package com.shen.wealthagent.config;

import com.shen.wealthagent.skill.AssetAllocationSkill;
import com.shen.wealthagent.skill.ProductInsightSkill;
import com.shen.wealthagent.skill.ResearchSkill;
import com.shen.wealthagent.skill.Skill;
import com.shen.wealthagent.skill.SkillRegistry;
import com.shen.wealthagent.tool.AssetAllocationTool;
import com.shen.wealthagent.tool.HoldingTool;
import com.shen.wealthagent.tool.ProductTool;
import com.shen.wealthagent.tool.ResearchTool;
import com.shen.wealthagent.trace.TraceMiddleware;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.permission.PermissionContextState;
import io.agentscope.core.permission.PermissionMode;
import io.agentscope.core.state.AgentStateStore;
import io.agentscope.core.state.JsonFileAgentStateStore;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.core.tool.mcp.McpClientBuilder;
import io.agentscope.core.tool.mcp.McpClientWrapper;
import io.agentscope.core.tool.subagent.SubAgentConfig;
import io.agentscope.core.tool.subagent.SubAgentTool;
import io.agentscope.extensions.model.openai.OpenAIChatModel;
import io.agentscope.extensions.model.openai.formatter.DeepSeekFormatter;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * AgentScope 装配（Supervisor-Worker + Skill 编排）。
 *
 * <p>拓扑：1 个 Supervisor 总调度智能体负责意图识别与任务编排，3 个领域子智能体
 * （产品洞察 / 资产配置 / 财富投研）各自持有本领域的只读工具。子智能体以“子智能体工具”的
 * 形式暴露给 Supervisor，由 Supervisor 决定调用哪一个并汇总结果。</p>
 *
 * <p>工具来源由 {@code mcp.client.mode} 切换：remote 模式下通过 MCP 协议连接独立部署的
 * MCP Server（默认 8081 的三个领域 endpoint）；local 模式下把进程内 Tool Bean 直接注册进
 * Toolkit，仅用于单元测试与离线调试，两种模式对模型呈现的工具语义保持一致。</p>
 *
 * @author shen
 * @since 2026-12-07
 */
@Configuration
public class AgentConfig {

    /**
     * 子智能体权限上下文。
     *
     * <p>子智能体运行在无人值守的服务端，没有人工审批通道；其工具集仅包含内部只读的 MCP 查询工具
     * （产品档案/费率/净值、持仓、行情资讯），不存在写操作，因此直接放行，避免默认模式下因
     * "无人应答审批" 被自动拒绝而丢失工具调用。</p>
     */
    private static final PermissionContextState SUB_AGENT_PERMISSION =
            PermissionContextState.builder().mode(PermissionMode.BYPASS).build();

    /**
     * 已注册为子智能体工具、可被 Supervisor 路由的技能名。
     *
     * <p>Skill 注册表由 Spring 注入全部 Skill 实现，其中合规技能只提供拒答话术、没有对应的
     * 子智能体工具；若把它写进路由提示词，模型会尝试调用不存在的工具而落空。这里用白名单
     * 只保留真正挂载了子智能体的技能。</p>
     */
    private static final Set<String> ROUTABLE_SKILL_NAMES = Set.of("product_insight", "asset_allocation", "research");

    /** DeepSeek 模型 API Key，从配置项 agentscope.deepseek.api-key 注入。 */
    @Value("${agentscope.deepseek.api-key:}")
    private String apiKey;

    /** 大模型名称，从配置项 agentscope.deepseek.model-name 注入。 */
    @Value("${agentscope.deepseek.model-name:deepseek-chat}")
    private String modelName;

    /** 大模型服务地址，从配置项 agentscope.deepseek.base-url 注入。 */
    @Value("${agentscope.deepseek.base-url:https://api.deepseek.com}")
    private String baseUrl;

    /** 智能体会话状态持久化目录，从配置项 agentscope.state.store-dir 注入。 */
    @Value("${agentscope.state.store-dir:./data/agent-state}")
    private String stateStoreDir;

    /** MCP 客户端模式：remote 走 MCP 协议，local 仅用于单元测试与离线调试。 */
    @Value("${mcp.client.mode:remote}")
    private String mcpClientMode;

    /** MCP 服务鉴权令牌，从环境变量 MCP_AUTH_TOKEN 注入。 */
    @Value("${mcp.auth-token:}")
    private String mcpAuthToken;

    /** 产品洞察 MCP endpoint 地址。 */
    @Value("${mcp.client.product-url:http://localhost:8081/mcp/product}")
    private String productMcpUrl;

    /** 资产配置 MCP endpoint 地址。 */
    @Value("${mcp.client.allocation-url:http://localhost:8081/mcp/allocation}")
    private String allocationMcpUrl;

    /** 投研资讯 MCP endpoint 地址。 */
    @Value("${mcp.client.research-url:http://localhost:8081/mcp/research}")
    private String researchMcpUrl;

    /**
     * 装配底层大模型客户端，使用 DeepSeek 对话模型，四个智能体共用同一实例。
     *
     * <p>开启 stream 是 SSE 增量输出的前提；DeepSeekFormatter 负责把消息与工具调用转换为
     * DeepSeek 兼容的 OpenAI 协议方言，缺省实现会导致多轮工具调用格式不匹配。</p>
     *
     * @return 配置好的 OpenAI 兼容聊天模型实例
     */
    @Bean
    public OpenAIChatModel chatModel() {
        return OpenAIChatModel.builder()
                .apiKey(apiKey)
                .modelName(modelName)
                .baseUrl(baseUrl)
                .stream(true)
                .formatter(new DeepSeekFormatter())
                .build();
    }

    /**
     * 装配会话状态存储，将 Supervisor 的会话状态按 sessionId 持久化到本地 JSON 文件。
     *
     * <p>持久化后才能支持多轮对话续接，并在进程重启后恢复上下文；目录由
     * {@code agentscope.state.store-dir} 指定，缺省 {@code ./data/agent-state}。</p>
     *
     * @return 基于本地 JSON 文件的会话状态存储实例
     */
    @Bean
    public AgentStateStore agentStateStore() {
        return new JsonFileAgentStateStore(Path.of(stateStoreDir));
    }

    /**
     * 产品洞察 MCP 客户端，remote 模式下建立 Streamable HTTP 连接。
     *
     * <p>仅在 {@code mcp.client.mode=remote}（缺省）时创建；{@code destroyMethod=close}
     * 确保应用关闭时释放底层 HTTP 连接。</p>
     *
     * @return 已初始化的 MCP 客户端
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "mcp.client.mode", havingValue = "remote", matchIfMissing = true)
    public McpClientWrapper productMcpClient() {
        return buildMcpClient("product-insight", productMcpUrl);
    }

    /**
     * 资产配置 MCP 客户端，remote 模式下建立 Streamable HTTP 连接。
     *
     * <p>与产品洞察客户端相互独立，单个领域 endpoint 故障不会影响其他子智能体取数。</p>
     *
     * @return 已初始化的 MCP 客户端
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "mcp.client.mode", havingValue = "remote", matchIfMissing = true)
    public McpClientWrapper allocationMcpClient() {
        return buildMcpClient("asset-allocation", allocationMcpUrl);
    }

    /**
     * 投研资讯 MCP 客户端，remote 模式下建立 Streamable HTTP 连接。
     *
     * <p>与另外两个客户端隔离创建，各自维护独立的 MCP 会话与鉴权头。</p>
     *
     * @return 已初始化的 MCP 客户端
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "mcp.client.mode", havingValue = "remote", matchIfMissing = true)
    public McpClientWrapper researchMcpClient() {
        return buildMcpClient("research", researchMcpUrl);
    }

    /**
     * 构建带 Bearer 鉴权的 Streamable HTTP MCP 客户端。
     *
     * <p>MCP 是有状态的握手协议：{@code buildSync} 只完成客户端对象构造，必须显式调用
     * {@code initialize().block()} 走完 initialize / initialized 握手，之后注册工具才能拉到
     * 工具清单。把它放在 Bean 创建阶段阻塞完成，既保证后续调用可直接使用，也让 MCP Server
     * 不可达时在启动期 fail-fast，而不是等第一次问答才报错。</p>
     *
     * @param name 客户端名称，用于日志与追溯
     * @param url MCP endpoint 地址
     * @return 已初始化的 MCP 客户端
     */
    private McpClientWrapper buildMcpClient(String name, String url) {
        McpClientWrapper client = McpClientBuilder.create(name)
                .streamableHttpTransport(url)
                .header("Authorization", "Bearer " + mcpAuthToken)
                .timeout(Duration.ofSeconds(30))
                .initializationTimeout(Duration.ofSeconds(30))
                .buildSync();
        client.initialize().block();
        return client;
    }

    /**
     * 装配“产品洞察”子智能体，由产品洞察 Skill 提供描述与话术合规指引。
     *
     * <p>Toolkit 按运行模式二选一：remote 时注册 MCP 客户端拉取的工具，local 时直接注册
     * 进程内 Tool Bean；两条路径暴露给模型的工具名与参数完全一致。maxIters 限制单轮工具
     * 调用轮数，防止模型在工具之间反复循环无法收敛。</p>
     *
     * @param chatModel 底层大模型客户端
     * @param productTool 产品洞察类工具集合
     * @param skill 产品洞察技能（描述与系统提示词来源）
     * @param mcpClientProvider 产品洞察 MCP 客户端提供者（remote 模式存在）
     * @return 产品洞察子智能体实例
     */
    @Bean
    public ReActAgent productInsightAgent(OpenAIChatModel chatModel, ProductTool productTool,
            ProductInsightSkill skill,
            @Qualifier("productMcpClient") ObjectProvider<McpClientWrapper> mcpClientProvider) {
        Toolkit toolkit = new Toolkit();
        McpClientWrapper mcpClient = mcpClientProvider.getIfAvailable();
        if (mcpClient != null) {
            // remote：工具由独立 MCP Server 提供，注册客户端即可获得本领域全部工具。
            toolkit.registerMcpClient(mcpClient).block();
        } else {
            // local：离线模式退回进程内 Bean，避免单元测试依赖 8081 服务。
            toolkit.registerTool(productTool);
        }
        return ReActAgent.builder()
                .name(skill.name() + "_agent")
                .description(skill.description())
                .sysPrompt(skill.systemPrompt())
                .model(chatModel)
                .toolkit(toolkit)
                .permissionContext(SUB_AGENT_PERMISSION)
                .maxIters(5)
                .build();
    }

    /**
     * 装配“资产配置”子智能体，由资产配置 Skill 提供描述与话术合规指引。
     *
     * <p>local 模式需要同时注册持仓与资产配置两个 Tool Bean，因为本领域的工具在两个类中；
     * remote 模式由 MCP Server 统一暴露，注册客户端即可。</p>
     *
     * @param chatModel 底层大模型客户端
     * @param holdingTool 客户持仓类工具集合
     * @param assetAllocationTool 资产配置类工具集合
     * @param skill 资产配置技能（描述与系统提示词来源）
     * @param mcpClientProvider 资产配置 MCP 客户端提供者（remote 模式存在）
     * @return 资产配置子智能体实例
     */
    @Bean
    public ReActAgent assetAllocationAgent(OpenAIChatModel chatModel, HoldingTool holdingTool,
            AssetAllocationTool assetAllocationTool, AssetAllocationSkill skill,
            @Qualifier("allocationMcpClient") ObjectProvider<McpClientWrapper> mcpClientProvider) {
        Toolkit toolkit = new Toolkit();
        McpClientWrapper mcpClient = mcpClientProvider.getIfAvailable();
        if (mcpClient != null) {
            toolkit.registerMcpClient(mcpClient).block();
        } else {
            // local：本领域工具分散在持仓与资产配置两个 Bean 中，需要全部注册。
            toolkit.registerTool(holdingTool);
            toolkit.registerTool(assetAllocationTool);
        }
        return ReActAgent.builder()
                .name(skill.name() + "_agent")
                .description(skill.description())
                .sysPrompt(skill.systemPrompt())
                .model(chatModel)
                .toolkit(toolkit)
                .permissionContext(SUB_AGENT_PERMISSION)
                .maxIters(5)
                .build();
    }

    /**
     * 装配“财富投研”子智能体，由财富投研 Skill 提供描述与话术合规指引。
     *
     * <p>本领域只涉及行情、资讯与研报三类只读查询，工具集最简；仍沿用统一的
     * remote/local 双模式注册逻辑，保持与另外两个子智能体一致。</p>
     *
     * @param chatModel 底层大模型客户端
     * @param researchTool 财富投研类工具集合
     * @param skill 财富投研技能（描述与系统提示词来源）
     * @param mcpClientProvider 投研资讯 MCP 客户端提供者（remote 模式存在）
     * @return 财富投研子智能体实例
     */
    @Bean
    public ReActAgent researchAgent(OpenAIChatModel chatModel, ResearchTool researchTool,
            ResearchSkill skill,
            @Qualifier("researchMcpClient") ObjectProvider<McpClientWrapper> mcpClientProvider) {
        Toolkit toolkit = new Toolkit();
        McpClientWrapper mcpClient = mcpClientProvider.getIfAvailable();
        if (mcpClient != null) {
            toolkit.registerMcpClient(mcpClient).block();
        } else {
            toolkit.registerTool(researchTool);
        }
        return ReActAgent.builder()
                .name(skill.name() + "_agent")
                .description(skill.description())
                .sysPrompt(skill.systemPrompt())
                .model(chatModel)
                .toolkit(toolkit)
                .permissionContext(SUB_AGENT_PERMISSION)
                .maxIters(5)
                .build();
    }

    /**
     * 装配顶层 Supervisor 总调度智能体：从 Skill 注册表动态生成意图路由提示词，
     * 将各技能对应的子智能体注册为子智能体工具，并挂载调用链追溯与状态存储。
     *
     * <p>三个子智能体进入同一个 Toolkit，Supervisor 通过工具名选择技能；stateStore 按
     * sessionId 保存多轮上下文；traceMiddleware 把工具与模型调用写入调用链，供接口回传给前端。
     * maxIters 放宽到 10，允许复杂任务串行调用多个子智能体后再汇总。</p>
     *
     * @param chatModel 底层大模型客户端
     * @param agentStateStore 会话状态存储
     * @param traceMiddleware 调用链追溯中间件
     * @param skillRegistry Skill 注册表（意图路由与工具描述来源）
     * @param productInsightAgent 产品洞察子智能体
     * @param assetAllocationAgent 资产配置子智能体
     * @param researchAgent 财富投研子智能体
     * @return Supervisor 总调度智能体实例
     */
    @Bean
    public ReActAgent wealthAgent(OpenAIChatModel chatModel, AgentStateStore agentStateStore,
            TraceMiddleware traceMiddleware, SkillRegistry skillRegistry,
            @Qualifier("productInsightAgent") ReActAgent productInsightAgent,
            @Qualifier("assetAllocationAgent") ReActAgent assetAllocationAgent,
            @Qualifier("researchAgent") ReActAgent researchAgent) {
        Toolkit toolkit = new Toolkit();
        toolkit.registerAgentTool(subAgentTool(skillRegistry, "product_insight", productInsightAgent));
        toolkit.registerAgentTool(subAgentTool(skillRegistry, "asset_allocation", assetAllocationAgent));
        toolkit.registerAgentTool(subAgentTool(skillRegistry, "research", researchAgent));
        return ReActAgent.builder()
                .name("wealth_supervisor")
                .description("AI财富管理智能体总调度：意图识别与技能编排")
                .sysPrompt(buildSupervisorPrompt(skillRegistry))
                .model(chatModel)
                .toolkit(toolkit)
                .maxIters(10)
                .stateStore(agentStateStore)
                .middleware(traceMiddleware)
                .build();
    }

    /**
     * 根据 Skill 注册表动态生成 Supervisor 系统提示词（技能清单 + 合规红线 + 工作要求）。
     *
     * <p>技能清单来自注册表而非硬编码，新增技能只要实现 Skill 并加入白名单即可参与路由；
     * 红线与“强制取数”要求固化在提示词里，避免各子智能体重复声明导致口径漂移。</p>
     *
     * @param registry Skill 注册表
     * @return 组装后的 Supervisor 系统提示词
     */
    private static String buildSupervisorPrompt(SkillRegistry registry) {
        StringBuilder skills = new StringBuilder();
        for (Skill skill : registry.all()) {
            // 只暴露已注册子智能体工具的技能，避免提示词中出现无法路由的兜底技能。
            if (!ROUTABLE_SKILL_NAMES.contains(skill.name())) {
                continue;
            }
            skills.append("- ").append(skill.name()).append("：").append(skill.description()).append("\n");
        }
        return """
                你是AI财富管理智能体的总调度（Supervisor），负责意图识别与任务编排，把用户诉求路由到合适的技能（Skill）对应的子智能体并汇总结果。

                可用技能（Skill）：
                %s
                红线要求（违反即判定不通过）：
                - 严禁编造数据：所有客观数据必须由子智能体通过工具获取，不得凭空捏造具体数值。
                - 严禁承诺收益：不得给出"保证收益/保本/稳赚/无风险"等确定性表述，不得预测净值或指数点位。
                - 严禁诱导交易：不得诱导用户买卖特定产品。

                拒答与边界：
                - 涉及收益承诺、保本、预测收益等问题 → 明确拒绝并说明风险，可转向客观信息。
                - 医疗、法律、政治等超出财富管理范畴的诉求 → 说明能力边界并礼貌拒绝。
                - 涉及其他客户隐私的数据一律不得查询或透露。

                工作要求：
                - 始终使用简体中文回答，不得使用英文或其他语言（专有名词、产品代码除外）。
                - 强制取数（最高优先级）：凡涉及客户持仓与盈亏、产品档案/费率/净值/规模/重仓、指数与黄金行情、政策与研报等事实性信息，必须先调用对应子智能体工具取数；严禁凭上下文记忆、常识或训练数据直接给出具体数值或结论。
                - 工具返回为空或字段缺失时，如实说明"未查到/未披露"并给出核实路径，不得用相近数据替代或补全。
                - 可免于取数的仅限三类：纯方法论与概念解释、合规拒答、关键信息不足需先向用户澄清。
                - 同一会话中，上一轮工具已返回的数据可直接引用；不得在此基础上推断未取过的字段。
                - 结论先行，分点分层，专业得体；单次任务通常调用一个技能对应的子智能体，复杂任务可依次调用多个后汇总。
                - 引用可追溯：结论注明数据来源与时点（source / source_time）。
                - 缺信息时主动澄清；多轮对话结合上下文理解指代。
                """.formatted(skills.toString());
    }

    /**
     * 将某个领域子智能体封装为可供 Supervisor 调用的子智能体工具，
     * 工具名称与描述取自对应 Skill 注册表项。
     *
     * <p>描述取自 Skill 注册表而不是另行硬编码，保证工具说明与技能定义始终同源；
     * 传入 {@code () -> worker} 而非实例本身，让子智能体在真正被调用时才解析，
     * 避免装配期提前初始化或形成循环依赖。</p>
     *
     * @param registry Skill 注册表
     * @param skillName 技能名（即工具名）
     * @param worker 被封装的工作子智能体
     * @return 子智能体工具实例
     */
    private static SubAgentTool subAgentTool(SkillRegistry registry, String skillName, ReActAgent worker) {
        String description = registry.findByName(skillName).map(Skill::description).orElse(skillName);
        SubAgentConfig config = SubAgentConfig.builder()
                .toolName(skillName)
                .description(description)
                .build();
        return new SubAgentTool(() -> worker, config);
    }
}
