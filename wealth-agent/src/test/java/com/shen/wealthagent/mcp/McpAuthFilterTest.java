package com.shen.wealthagent.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * MCP 鉴权过滤器测试：覆盖合法令牌、等长错误令牌、缺失令牌与非 MCP 路径。
 *
 * @author shen
 * @since 2026-12-09
 */
class McpAuthFilterTest {

    private static final String TOKEN = "test-token-123";

    private McpAuthFilter filter;

    @BeforeEach
    void setUp() {
        filter = new McpAuthFilter(new McpProperties(TOKEN, null));
    }

    @Test
    void validToken_passesThrough() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/mcp/product");
        request.addHeader("Authorization", "Bearer " + TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean[] invoked = {false};

        filter.doFilter(request, response, markingChain(invoked));

        assertThat(invoked[0]).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void wrongTokenWithSameLength_rejectedWith401() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/mcp/product");
        request.addHeader("Authorization", "Bearer " + "x".repeat(TOKEN.length()));
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean[] invoked = {false};

        filter.doFilter(request, response, markingChain(invoked));

        assertThat(invoked[0]).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("unauthorized");
    }

    @Test
    void missingToken_rejectedWith401() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/mcp/allocation");
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean[] invoked = {false};

        filter.doFilter(request, response, markingChain(invoked));

        assertThat(invoked[0]).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void nonMcpPath_skipsAuthentication() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean[] invoked = {false};

        filter.doFilter(request, response, markingChain(invoked));

        assertThat(invoked[0]).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    private static FilterChain markingChain(boolean[] invoked) {
        return (request, response) -> invoked[0] = true;
    }
}
