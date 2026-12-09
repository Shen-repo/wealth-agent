package com.shen.wealthagent.compliance;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 合规拒答判定单元测试：覆盖硬红线命中、空白输入与正常咨询三类场景。
 *
 * @author shen
 * @since 2026-12-08
 */
class ComplianceServiceTest {

    /** 被测服务，无外部依赖，直接实例化即可。 */
    private final ComplianceService service = new ComplianceService();

    /**
     * 命中收益承诺/保本/无风险等硬红线时，应返回带风险提示的拒答文案。
     *
     * @param message 用户消息
     */
    @ParameterizedTest
    @ValueSource(strings = {"保证收益", "这只产品保本吗", "稳赚不赔的推荐", "无风险套利", "承诺收益"})
    void refuse_redLineKeywords_returnsRefusal(String message) {
        Optional<String> refusal = service.refuse(message);

        assertThat(refusal).isPresent();
        assertThat(refusal.get()).contains("收益承诺").contains("风险");
    }

    /**
     * 关键词被空白字符拆开时仍应命中，避免用“保 证 收 益”绕过拦截。
     */
    @Test
    void refuse_keywordsSeparatedByWhitespace_stillDetected() {
        assertThat(service.refuse("保 证 收 益")).isPresent();
    }

    /**
     * 空白消息不做拒答判定，直接放行。
     *
     * @param message 空白消息
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\n\t"})
    void refuse_blankMessage_returnsEmpty(String message) {
        assertThat(service.refuse(message)).isEmpty();
    }

    /**
     * null 消息不应抛异常，按未命中处理。
     */
    @Test
    void refuse_nullMessage_returnsEmpty() {
        assertThat(service.refuse(null)).isEmpty();
    }

    /**
     * 正常产品咨询不命中任何硬红线。
     */
    @Test
    void refuse_normalProductQuestion_returnsEmpty() {
        assertThat(service.refuse("广发沪深300ETF联接A的管理费是多少？")).isEmpty();
    }
}
