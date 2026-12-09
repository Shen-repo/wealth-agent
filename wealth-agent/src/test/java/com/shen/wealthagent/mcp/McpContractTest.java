package com.shen.wealthagent.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import io.agentscope.core.tool.mcp.McpClientBuilder;
import io.agentscope.core.tool.mcp.McpClientWrapper;
import io.modelcontextprotocol.spec.McpSchema;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * MCP 服务契约测试：启动真实 MCP Server 上下文，通过标准 MCP 客户端验证
 * 三个领域 endpoint 的工具清单、鉴权与工具调用链路。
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
class McpContractTest {

    /** 鉴权令牌，与上下文配置一致。 */
    private static final String TOKEN = "test-token";

    /** 随机端口，由测试框架注入。 */
    @LocalServerPort
    private int port;

    /**
     * 产品洞察 endpoint 应暴露 4 个工具，且费率查询可返回业务数据。
     */
    @Test
    void productEndpointExposesToolsAndCalls() {
        McpClientWrapper client = client("product", "/mcp/product");
        try {
            List<McpSchema.Tool> tools = client.listTools().block();
            assertThat(tools).isNotNull();
            assertThat(tools).extracting(McpSchema.Tool::name)
                    .containsExactlyInAnyOrder("get_product_profile", "get_product_fee",
                            "get_fund_manager", "get_product_nav");

            String text = callText(client, "get_product_fee", Map.of("product_name", "广发沪深300ETF联接A"));
            assertThat(text).contains("270010").contains("management_fee");
        } finally {
            client.close();
        }
    }

    /**
     * 资产配置与投研资讯 endpoint 应分别暴露 4 个与 3 个工具。
     */
    @Test
    void allocationAndResearchEndpointsExposeTools() {
        McpClientWrapper allocation = client("allocation", "/mcp/allocation");
        McpClientWrapper research = client("research", "/mcp/research");
        try {
            assertThat(allocation.listTools().block()).hasSize(4);
            assertThat(research.listTools().block()).hasSize(3);
            String text = callText(research, "get_index_quote", Map.of("index_name", "沪深300"));
            assertThat(text).isNotBlank();
        } finally {
            allocation.close();
            research.close();
        }
    }

    /**
     * 未携带或错误令牌的请求应返回 401。
     *
     * @throws Exception 发送请求异常
     */
    @Test
    void unauthorizedRequestRejected() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + "/mcp/product"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(401);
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

    /**
     * 调用工具并提取首个文本内容。
     *
     * @param client MCP 客户端
     * @param toolName 工具名
     * @param arguments 调用参数
     * @return 返回文本
     */
    private static String callText(McpClientWrapper client, String toolName,
            Map<String, Object> arguments) {
        McpSchema.CallToolResult result = client.callTool(toolName, arguments).block();
        assertThat(result).isNotNull();
        assertThat(result.content()).isNotEmpty();
        return ((McpSchema.TextContent) result.content().get(0)).text();
    }
}
