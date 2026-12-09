package com.shen.wealthagent.mcp;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * MCP 服务鉴权过滤器：校验 {@code Authorization: Bearer <token>}，
 * 未授权请求返回 401，拒绝进入工具执行链路。
 *
 * @author shen
 * @since 2026-12-08
 */
@Component
public class McpAuthFilter extends OncePerRequestFilter {

    /** MCP endpoint 统一前缀。 */
    private static final String MCP_PREFIX = "/mcp/";

    /** Bearer 认证方案前缀。 */
    private static final String BEARER_PREFIX = "Bearer ";

    /** MCP 服务配置，提供期望的鉴权令牌。 */
    private final McpProperties properties;

    /**
     * 构造注入配置。
     *
     * @param properties MCP 服务配置
     */
    public McpAuthFilter(McpProperties properties) {
        this.properties = properties;
    }

    /**
     * 校验 MCP 请求的 Bearer 令牌。
     *
     * @param request 当前请求
     * @param response 当前响应
     * @param filterChain 过滤器链
     * @throws ServletException Servlet 处理异常
     * @throws IOException 响应写出异常
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String uri = request.getRequestURI();
        if (uri != null && uri.startsWith(MCP_PREFIX)) {
            String header = request.getHeader("Authorization");
            String expected = BEARER_PREFIX + properties.authToken();
            if (header == null || !constantTimeEquals(header, expected)) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"error\":\"unauthorized\"}");
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    /**
     * 以常量时间比较认证头，避免通过响应耗时逐字节推断令牌内容。
     *
     * @param actual 请求携带的认证头
     * @param expected 期望的认证头
     * @return 是否一致
     */
    private static boolean constantTimeEquals(String actual, String expected) {
        return MessageDigest.isEqual(
                actual.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }
}
