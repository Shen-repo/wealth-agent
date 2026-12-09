package com.shen.wealthagent.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Agent HTTP 接入的鉴权、限流与网关身份配置。
 *
 * @param authToken 访问令牌，来自环境变量 AGENT_AUTH_TOKEN；为空时不做鉴权，仅限本地开发
 * @param rateLimitPerMinute 单个客户端每分钟请求上限，小于等于 0 表示不限流
 * @param gatewaySecret 网关身份签名密钥，来自环境变量 AGENT_GATEWAY_SECRET；为空时不校验网关身份，
 *                      并忽略客户端自带的 X-User-Id
 * @param gatewayMaxSkewSeconds 网关身份时间戳允许的偏差，单位秒，来自
 *                              AGENT_GATEWAY_MAX_SKEW_SECONDS，默认 300
 *
 * @author shen
 * @since 2026-12-09
 */
@ConfigurationProperties(prefix = "agent.http")
public record AgentHttpProperties(String authToken, int rateLimitPerMinute, String gatewaySecret,
        @DefaultValue("300") long gatewayMaxSkewSeconds) {
}
