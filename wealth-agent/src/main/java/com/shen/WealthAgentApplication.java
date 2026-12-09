package com.shen;

import com.shen.wealthagent.config.AgentHttpProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * AI 财富管理智能体应用入口，负责启动 Spring Boot 应用。
 *
 * <p>显式限定扫描范围，排除 mcp 包，避免 Agent 进程加载 MCP Server 的 Servlet 与配置。</p>
 *
 * @author shen
 * @since 2026-12-07
 */
@SpringBootApplication(scanBasePackages = {
        "com.shen.wealthagent.config",
        "com.shen.wealthagent.compliance",
        "com.shen.wealthagent.domain",
        "com.shen.wealthagent.repository",
        "com.shen.wealthagent.skill",
        "com.shen.wealthagent.tool",
        "com.shen.wealthagent.trace",
        "com.shen.wealthagent.web"
})
@EnableConfigurationProperties(AgentHttpProperties.class)
public class WealthAgentApplication {

    /**
     * 应用启动入口，引导 Spring 容器并拉起整个智能体后端服务。
     *
     * @param args 命令行启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(WealthAgentApplication.class, args);
    }

}
