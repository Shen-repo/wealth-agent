package com.shen.wealthagent.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.ToolCallParam;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.core.tool.mcp.McpClientBuilder;
import io.agentscope.core.tool.mcp.McpClientWrapper;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * Agent 侧联调测试：以真实 Streamable HTTP 客户端连接独立 MCP Server，
 * 验证 {@link Toolkit#registerMcpClient} 注册结果与工具实际执行链路，
 * 从而在不依赖大模型的前提下覆盖「Agent → MCP Server → Tool」全链路。
 *
 * @author shen
 * @since 2026-12-08
 */
@SpringBootTest(classes = McpServerApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "mcp.auth-token=test-token",
                "mcp.server.product-path=/mcp/product",
                "mcp.server.allocation-path=/mcp/allocation",
                "mcp.server.research-path=/mcp/research"
        })
class McpRemoteToolkitTest {

    /** 鉴权令牌，与上下文配置一致。 */
    private static final String TOKEN = "test-token";

    /** 随机端口，由测试框架注入。 */
    @LocalServerPort
    private int port;

    /**
     * 通过 Toolkit 注册远程 MCP 工具后，应可直接执行并拿到业务数据。
     */
    @Test
    void toolkitExecutesRemoteMcpTool() {
        McpClientWrapper client = client("product-insight", "/mcp/product");
        Toolkit toolkit = new Toolkit();
        try {
            toolkit.registerMcpClient(client).block();
            assertThat(toolkit.getToolNames())
                    .contains("get_product_fee", "get_product_profile", "get_fund_manager", "get_product_nav");

            AgentTool tool = toolkit.getTool("get_product_fee");
            assertThat(tool).isNotNull();
            Map<String, Object> input = Map.of("product_name", "广发沪深300ETF联接A");
            ToolResultBlock result = tool.callAsync(ToolCallParam.builder()
                    .toolUseBlock(new ToolUseBlock("call-1", "get_product_fee", input))
                    .input(input)
                    .build()).block();
            assertThat(result).isNotNull();
            String text = ((TextBlock) result.getOutput().get(0)).getText();
            assertThat(text).contains("270010").contains("management_fee");
        } finally {
            toolkit.closeMcpClients();
            client.close();
        }
    }

    /**
     * 创建带 Bearer 鉴权的 MCP 客户端。
     *
     * @param name 客户端名称
     * @param path endpoint 路径
     * @return 已初始化的客户端
     */
    private McpClientWrapper client(String name, String path) {
        McpClientWrapper client = McpClientBuilder.create(name)
                .streamableHttpTransport("http://localhost:" + port + path)
                .header("Authorization", "Bearer " + TOKEN)
                .buildSync();
        client.initialize().block();
        return client;
    }
}
