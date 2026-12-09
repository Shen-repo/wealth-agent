package com.shen.wealthagent;

import static org.assertj.core.api.Assertions.assertThat;

import com.shen.wealthagent.repository.HoldingRepository;
import com.shen.wealthagent.repository.ProductRepository;
import io.agentscope.core.ReActAgent;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 冒烟测试：local 模式下验证 Agent 容器装配与数据层可用性。
 *
 * <p>使用 local 模式避免单测依赖外部 MCP Server 进程。</p>
 *
 * @author shen
 * @since 2026-12-07
 */
@SpringBootTest(properties = {
        "mcp.client.mode=local",
        "agentscope.deepseek.api-key=test-key",
        "mcp.auth-token=test-token"
})
class WealthAgentSmokeTest {

    /** 顶层 Supervisor 智能体。 */
    @Autowired
    private ReActAgent wealthAgent;

    /** 产品洞察子智能体。 */
    @Autowired
    @Qualifier("productInsightAgent")
    private ReActAgent productInsightAgent;

    /** 产品仓储。 */
    @Autowired
    private ProductRepository productRepository;

    /** 持仓仓储。 */
    @Autowired
    private HoldingRepository holdingRepository;

    @Test
    void contextLoads() {
        assertThat(wealthAgent).isNotNull();
        assertThat(productInsightAgent).isNotNull();
    }

    @Test
    void productQueryWorks() {
        assertThat(productRepository.findByName("广发沪深300ETF联接A")).isPresent();
        assertThat(productRepository.findByCode("270010")).isPresent();
    }

    @Test
    void holdingQueryWorks() {
        assertThat(holdingRepository.findByUserId("test-r4-02")).hasSize(14);
        assertThat(holdingRepository.findByUserId("test-r3-01")).hasSize(12);
    }
}
