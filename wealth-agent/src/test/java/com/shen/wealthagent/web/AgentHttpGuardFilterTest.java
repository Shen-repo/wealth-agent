package com.shen.wealthagent.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.shen.wealthagent.config.AgentHttpProperties;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Agent HTTP 守卫测试：覆盖令牌鉴权、客户端限流与路径过滤。
 *
 * @author shen
 * @since 2026-12-09
 */
class AgentHttpGuardFilterTest {

    private static final String TOKEN = "agent-secret";

    @Test
    void apiRequestWithoutToken_rejectedWith401() throws Exception {
        AgentHttpGuardFilter filter = filter(TOKEN, 60);
        MockHttpServletRequest request = apiRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean[] invoked = {false};

        filter.doFilter(request, response, markingChain(invoked));

        assertThat(invoked[0]).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("访问令牌");
    }

    @Test
    void apiRequestWithWrongToken_rejectedWith401() throws Exception {
        AgentHttpGuardFilter filter = filter(TOKEN, 60);
        MockHttpServletRequest request = apiRequest();
        request.addHeader("Authorization", "Bearer " + "x".repeat(TOKEN.length()));
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean[] invoked = {false};

        filter.doFilter(request, response, markingChain(invoked));

        assertThat(invoked[0]).isFalse();
        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void apiRequestWithValidToken_passes() throws Exception {
        AgentHttpGuardFilter filter = filter(TOKEN, 60);
        MockHttpServletRequest request = apiRequest();
        request.addHeader("Authorization", "Bearer " + TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean[] invoked = {false};

        filter.doFilter(request, response, markingChain(invoked));

        assertThat(invoked[0]).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void nonApiRequest_skipsGuard() throws Exception {
        AgentHttpGuardFilter filter = filter(TOKEN, 60);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
        request.setRemoteAddr("203.0.113.7");
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean[] invoked = {false};

        filter.doFilter(request, response, markingChain(invoked));

        assertThat(invoked[0]).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void blankToken_allowsRequestWithoutHeader() throws Exception {
        AgentHttpGuardFilter filter = filter("", 60);
        MockHttpServletRequest request = apiRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean[] invoked = {false};

        filter.doFilter(request, response, markingChain(invoked));

        assertThat(invoked[0]).isTrue();
    }

    @Test
    void exceedingRateLimit_returns429WithRetryAfter() throws Exception {
        AgentHttpGuardFilter filter = filter(TOKEN, 2);
        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest allowed = apiRequest();
            allowed.addHeader("Authorization", "Bearer " + TOKEN);
            filter.doFilter(allowed, new MockHttpServletResponse(), markingChain(new boolean[1]));
        }
        MockHttpServletRequest rejected = apiRequest();
        rejected.addHeader("Authorization", "Bearer " + TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean[] invoked = {false};

        filter.doFilter(rejected, response, markingChain(invoked));

        assertThat(invoked[0]).isFalse();
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo("60");
        assertThat(response.getContentAsString()).contains("频繁");
    }

    @Test
    void rateLimit_isIsolatedPerClient() throws Exception {
        AgentHttpGuardFilter filter = filter(TOKEN, 1);
        MockHttpServletRequest first = apiRequest();
        first.addHeader("Authorization", "Bearer " + TOKEN);
        filter.doFilter(first, new MockHttpServletResponse(), markingChain(new boolean[1]));

        MockHttpServletRequest sameClient = apiRequest();
        sameClient.addHeader("Authorization", "Bearer " + TOKEN);
        MockHttpServletResponse rejected = new MockHttpServletResponse();
        filter.doFilter(sameClient, rejected, markingChain(new boolean[1]));
        assertThat(rejected.getStatus()).isEqualTo(429);

        MockHttpServletRequest otherClient = apiRequest();
        otherClient.addHeader("Authorization", "Bearer " + TOKEN);
        otherClient.addHeader("X-Forwarded-For", "198.51.100.8");
        MockHttpServletResponse allowed = new MockHttpServletResponse();
        boolean[] invoked = {false};
        filter.doFilter(otherClient, allowed, markingChain(invoked));

        assertThat(invoked[0]).isTrue();
        assertThat(allowed.getStatus()).isEqualTo(200);
    }

    private static AgentHttpGuardFilter filter(String token, int limit) {
        return new AgentHttpGuardFilter(new AgentHttpProperties(token, limit));
    }

    private static MockHttpServletRequest apiRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/chat");
        request.setRemoteAddr("203.0.113.7");
        return request;
    }

    private static FilterChain markingChain(boolean[] invoked) {
        return (request, response) -> invoked[0] = true;
    }
}
