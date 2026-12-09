package com.shen.wealthagent.config;

import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 必需环境变量守卫：应用启动时校验密钥类配置，缺失则立即失败（fail-fast），
 * 避免带病启动后在上游调用时才暴露配置问题。
 *
 * @author shen
 * @since 2026-12-08
 */
@Component
public class EnvGuard implements InitializingBean {

    /** DeepSeek API Key，由环境变量 DEEPSEEK_API_KEY 注入。 */
    @Value("${agentscope.deepseek.api-key:}")
    private String deepseekApiKey;

    /** MCP 鉴权令牌，由环境变量 MCP_AUTH_TOKEN 注入。 */
    @Value("${mcp.auth-token:}")
    private String mcpAuthToken;

    /**
     * 在 Bean 属性注入完成后校验必需配置，缺失时抛出异常终止启动。
     */
    @Override
    public void afterPropertiesSet() {
        List<String> missing = new ArrayList<>();
        if (deepseekApiKey == null || deepseekApiKey.isBlank()) {
            missing.add("DEEPSEEK_API_KEY（大模型 API Key）");
        }
        if (mcpAuthToken == null || mcpAuthToken.isBlank()) {
            missing.add("MCP_AUTH_TOKEN（MCP 服务鉴权令牌）");
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "缺少必需环境变量：" + String.join("、", missing)
                            + "。请先 export 后再启动，例如："
                            + "export DEEPSEEK_API_KEY=<key> MCP_AUTH_TOKEN=<token>");
        }
    }
}
