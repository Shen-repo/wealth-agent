package com.shen.wealthagent.web;

import com.shen.wealthagent.config.AgentHttpProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Agent HTTP 接口的鉴权与限流守卫。
 *
 * <p>只拦截 {@code /api/} 前缀：配置了 {@code AGENT_AUTH_TOKEN} 时要求
 * {@code Authorization: Bearer <token>}；随后按客户端做每分钟固定窗口限流，
 * 超限返回 429。未配置令牌时跳过鉴权并打印一次告警，仅供本地开发，生产环境必须配置。</p>
 *
 * @author shen
 * @since 2026-12-09
 */
@Component
public class AgentHttpGuardFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AgentHttpGuardFilter.class);
    /** 需要守卫的接口前缀。 */
    private static final String API_PREFIX = "/api/";
    /** Bearer 认证方案前缀。 */
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String HEADER_AUTHORIZATION = "Authorization";
    /** 代理转发后真实客户端地址所在的请求头。 */
    private static final String HEADER_FORWARDED_FOR = "X-Forwarded-For";
    /** 限流窗口长度，单位毫秒。 */
    private static final long WINDOW_MILLIS = 60_000L;
    /** 每处理多少次请求执行一次过期窗口清理。 */
    private static final long CLEANUP_INTERVAL = 1_000L;

    private final AgentHttpProperties properties;
    /** 各客户端的当前窗口计数；键为客户端地址。 */
    private final ConcurrentHashMap<String, ClientWindow> windows = new ConcurrentHashMap<>();
    /** 累计请求数，用于触发周期性清理。 */
    private final AtomicLong requestCount = new AtomicLong();

    /**
     * 构造守卫；未配置令牌时打印一次告警，提示当前处于无鉴权模式。
     *
     * @param properties HTTP 鉴权与限流配置
     */
    public AgentHttpGuardFilter(AgentHttpProperties properties) {
        this.properties = properties;
        if (!hasToken()) {
            log.warn("未配置 AGENT_AUTH_TOKEN，/api 接口以无鉴权模式运行，仅限本地开发");
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String uri = request.getRequestURI();
        if (uri == null || !uri.startsWith(API_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }
        if (!isAuthorized(request)) {
            writeError(response, HttpStatus.UNAUTHORIZED, "缺少或无效的访问令牌");
            return;
        }
        if (!tryAcquire(clientKey(request))) {
            response.setHeader("Retry-After", "60");
            writeError(response, HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁，请稍后重试");
            return;
        }
        filterChain.doFilter(request, response);
    }

    /**
     * 是否已配置访问令牌。
     *
     * @return 令牌非空白时为 true
     */
    private boolean hasToken() {
        return properties.authToken() != null && !properties.authToken().isBlank();
    }

    /**
     * 校验请求令牌；未配置令牌时直接放行。
     *
     * @param request HTTP 请求
     * @return 是否通过鉴权
     */
    private boolean isAuthorized(HttpServletRequest request) {
        if (!hasToken()) {
            return true;
        }
        String header = request.getHeader(HEADER_AUTHORIZATION);
        if (header == null) {
            return false;
        }
        return constantTimeEquals(header, BEARER_PREFIX + properties.authToken());
    }

    /**
     * 按客户端申请一次配额，固定窗口内计数超过上限即拒绝。
     *
     * @param clientKey 客户端标识
     * @return 是否放行
     */
    private boolean tryAcquire(String clientKey) {
        int limit = properties.rateLimitPerMinute();
        if (limit <= 0) {
            return true;
        }
        long currentMinute = System.currentTimeMillis() / WINDOW_MILLIS;
        ClientWindow window = windows.computeIfAbsent(clientKey, key -> new ClientWindow());
        boolean allowed;
        synchronized (window) {
            if (window.minute != currentMinute) {
                window.minute = currentMinute;
                window.count.set(0);
            }
            allowed = window.count.incrementAndGet() <= limit;
        }
        if (requestCount.incrementAndGet() % CLEANUP_INTERVAL == 0) {
            cleanup(currentMinute);
        }
        return allowed;
    }

    /**
     * 移除两个窗口之前的客户端计数，避免地址集合无限增长。
     *
     * @param currentMinute 当前分钟序号
     */
    private void cleanup(long currentMinute) {
        windows.entrySet().removeIf(entry -> entry.getValue().minute < currentMinute - 1);
    }

    /**
     * 取客户端标识：优先代理写入的 X-Forwarded-For 首个地址，否则用连接地址。
     *
     * @param request HTTP 请求
     * @return 客户端标识
     */
    private static String clientKey(HttpServletRequest request) {
        String forwarded = request.getHeader(HEADER_FORWARDED_FOR);
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    /**
     * 以常量时间比较认证头，避免通过响应耗时推断令牌内容。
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

    /**
     * 输出固定结构的 JSON 错误响应；错误消息为常量，不包含用户输入。
     *
     * @param response HTTP 响应
     * @param status HTTP 状态
     * @param message 中文错误提示
     * @throws IOException 写响应失败时抛出
     */
    private static void writeError(HttpServletResponse response, HttpStatus status, String message)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("{\"message\":\"" + message + "\"}");
    }

    /** 单个客户端在当前分钟窗口内的请求计数。 */
    private static final class ClientWindow {

        /** 当前窗口的分钟序号。 */
        private volatile long minute = -1;

        /** 窗口内已处理的请求数。 */
        private final AtomicInteger count = new AtomicInteger();
    }
}
