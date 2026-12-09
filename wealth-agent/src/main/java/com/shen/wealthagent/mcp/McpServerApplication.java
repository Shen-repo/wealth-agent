package com.shen.wealthagent.mcp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * MCP Server 独立启动入口。
 *
 * <p>仅扫描 mcp / repository / tool 三个包，不加载 Agent 编排、Skill 与 Web 层，
 * 因此本进程不依赖 DeepSeek 配置，可独立部署为工具服务。</p>
 *
 * @author shen
 * @since 2026-12-08
 */
@SpringBootApplication(scanBasePackages = {
        "com.shen.wealthagent.mcp",
        "com.shen.wealthagent.repository",
        "com.shen.wealthagent.tool"
})
@EnableConfigurationProperties(McpProperties.class)
public class McpServerApplication {

    /**
     * 启动 MCP Server 进程。
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        SpringApplication.run(McpServerApplication.class, args);
    }
}
