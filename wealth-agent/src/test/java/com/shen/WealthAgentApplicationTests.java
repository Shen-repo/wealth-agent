package com.shen;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 应用上下文加载测试，使用 local 模式避免依赖外部 MCP Server。
 *
 * @author shen
 * @since 2026-12-07
 */
@SpringBootTest(properties = {
        "mcp.client.mode=local",
        "agentscope.deepseek.api-key=test-key",
        "mcp.auth-token=test-token"
})
class WealthAgentApplicationTests {

    @Test
    void contextLoads() {
    }

}
