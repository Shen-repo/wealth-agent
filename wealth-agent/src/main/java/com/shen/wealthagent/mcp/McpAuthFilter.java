package com.shen.wealthagent.mcp;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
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
            String expected = "Bearer " + properties.authToken();
            if (header == null || !header.equals(expected)) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"error\":\"unauthorized\"}");
                return;
            }
        }
        filterChain.doFilter(request, response);
    }
}
