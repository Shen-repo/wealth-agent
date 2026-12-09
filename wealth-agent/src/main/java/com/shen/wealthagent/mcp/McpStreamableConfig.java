package com.shen.wealthagent.mcp;

import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider;
import java.util.List;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MCP Streamable HTTP 服务端配置：按领域注册三个独立 endpoint。
 *
 * <p>每个 endpoint 对应一个 Servlet 与一个 {@link McpServer} 实例，只暴露本领域工具。
 * 拆成三个而不是合并为一个，是为了让子智能体只能看到自己领域的工具（避免越界调用），
 * 同时便于按域独立扩缩、限流与收敛鉴权范围。</p>
 *
 * @author shen
 * @since 2026-12-08
 */
@Configuration
public class McpStreamableConfig {

    /** MCP 服务配置，含鉴权令牌与 endpoint 路径。 */
    private final McpProperties properties;

    /** MCP 工具目录，提供三个领域的工具规格。 */
    private final McpToolCatalog catalog;

    /**
     * 构造配置并校验鉴权令牌，未配置时拒绝启动。
     *
     * <p>MCP Server 对外暴露客户持仓等敏感数据，禁止以无鉴权方式运行，缺少令牌时直接拒绝启动。</p>
     *
     * @param properties MCP 服务配置
     * @param catalog MCP 工具目录
     */
    public McpStreamableConfig(McpProperties properties, McpToolCatalog catalog) {
        if (properties.authToken() == null || properties.authToken().isBlank()) {
            throw new IllegalStateException(
                    "缺少环境变量 MCP_AUTH_TOKEN，MCP Server 拒绝以无鉴权方式启动。"
                            + "请先 export MCP_AUTH_TOKEN=<token>");
        }
        this.properties = properties;
        this.catalog = catalog;
    }

    /**
     * 产品洞察工具 endpoint，仅暴露产品档案、费率、基金经理、净值 4 个工具。
     *
     * <p>路径优先取 {@code mcp.server.product-path} 配置，缺省 {@code /mcp/product}。</p>
     *
     * @return Servlet 注册信息
     */
    @Bean
    public ServletRegistrationBean<HttpServletStreamableServerTransportProvider> productMcpEndpoint() {
        return register(path(properties.server().productPath(), "/mcp/product"),
                "wealth-mcp-product", "产品洞察工具服务：产品档案、费率、基金经理、净值",
                catalog.productTools());
    }

    /**
     * 资产配置工具 endpoint，仅暴露产品筛选、持仓明细、持仓盈亏、客户画像 4 个工具。
     *
     * <p>客户持仓等敏感能力收敛在本 endpoint，鉴权与访问范围可独立管控。</p>
     *
     * @return Servlet 注册信息
     */
    @Bean
    public ServletRegistrationBean<HttpServletStreamableServerTransportProvider> allocationMcpEndpoint() {
        return register(path(properties.server().allocationPath(), "/mcp/allocation"),
                "wealth-mcp-allocation", "资产配置工具服务：产品筛选、持仓明细、持仓盈亏、客户画像",
                catalog.allocationTools());
    }

    /**
     * 投研资讯工具 endpoint，仅暴露指数行情、资讯检索、研报解析 3 个工具。
     *
     * <p>该域工具全部为公开市场信息，不涉及客户私有数据。</p>
     *
     * @return Servlet 注册信息
     */
    @Bean
    public ServletRegistrationBean<HttpServletStreamableServerTransportProvider> researchMcpEndpoint() {
        return register(path(properties.server().researchPath(), "/mcp/research"),
                "wealth-mcp-research", "投研资讯工具服务：指数行情、资讯检索、研报解析",
                catalog.researchTools());
    }

    /**
     * 创建 Streamable HTTP Transport 与 McpServer 并注册为 Servlet。
     *
     * <p>每个 endpoint 拥有独立的 Servlet 与传输会话，互不共享状态；tools 只包含本领域规格，
     * 防止跨域工具暴露给对应的子智能体。</p>
     *
     * @param endpoint endpoint 路径
     * @param serverName 服务名
     * @param instructions 服务说明
     * @param tools 本领域工具规格
     * @return Servlet 注册信息
     */
    private ServletRegistrationBean<HttpServletStreamableServerTransportProvider> register(
            String endpoint, String serverName, String instructions,
            List<McpServerFeatures.SyncToolSpecification> tools) {
        HttpServletStreamableServerTransportProvider provider =
                HttpServletStreamableServerTransportProvider.builder()
                        .mcpEndpoint(endpoint)
                        .build();
        McpServer.sync(provider)
                .serverInfo(serverName, "1.0.0")
                .instructions(instructions)
                .tools(tools)
                .build();
        return new ServletRegistrationBean<>(provider, endpoint);
    }

    /**
     * 取配置路径，为空时回退默认路径，避免配置缺省导致服务挂到错误路径。
     *
     * @param configured 配置值
     * @param fallback 默认值
     * @return 有效路径
     */
    private static String path(String configured, String fallback) {
        return configured == null || configured.isBlank() ? fallback : configured;
    }
}
