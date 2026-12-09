package com.shen.wealthagent.mcp;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * MCP 服务配置：鉴权令牌与三个领域 endpoint 的路径。
 *
 * @param authToken MCP 服务鉴权令牌，由环境变量 MCP_AUTH_TOKEN 注入
 * @param server 服务端路径配置
 *
 * @author shen
 * @since 2026-12-08
 */
@ConfigurationProperties(prefix = "mcp")
public record McpProperties(String authToken, Server server) {

    /**
     * 紧凑构造器：未配置 server 时采用默认路径，避免调用方空指针。
     */
    public McpProperties {
        if (server == null) {
            server = new Server("/mcp/product", "/mcp/allocation", "/mcp/research");
        }
    }

    /**
     * 三个领域 endpoint 的挂载路径。
     *
     * @param productPath 产品洞察工具路径
     * @param allocationPath 资产配置工具路径
     * @param researchPath 投研资讯工具路径
     */
    public record Server(String productPath, String allocationPath, String researchPath) {
    }
}
