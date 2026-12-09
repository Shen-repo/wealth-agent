package com.shen.wealthagent.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Agent HTTP 接入的鉴权与限流配置。
 *
 * @param authToken 访问令牌，来自环境变量 AGENT_AUTH_TOKEN；为空时不做鉴权，仅限本地开发
 * @param rateLimitPerMinute 单个客户端每分钟请求上限，小于等于 0 表示不限流
 *
 * @author shen
 * @since 2026-12-09
 */
@ConfigurationProperties(prefix = "agent.http")
public record AgentHttpProperties(String authToken, int rateLimitPerMinute) {
}
