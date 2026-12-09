package com.shen.wealthagent.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.shen.wealthagent.domain.Nav;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 内存仓库单元测试：验证查询命中、空值保护与只读副本语义。
 *
 * @author shen
 * @since 2026-12-08
 */
class InMemoryDataRepositoryTest {

    /** 被测仓库，数据在构造时全量初始化，无外部依赖。 */
    private final InMemoryDataRepository repository = new InMemoryDataRepository();

    /**
     * 产品代码与名称均可查到同一条档案。
     */
    @Test
    void findByCodeAndName_existingProduct_returnsSameRecord() {
        assertThat(repository.findByCode("270010").orElseThrow().name()).isEqualTo("广发沪深300ETF联接A");
        assertThat(repository.findByName("广发沪深300ETF联接A").orElseThrow().code()).isEqualTo("270010");
    }

    /**
     * 不存在的产品代码返回空，不抛异常。
     */
    @Test
    void findByCode_unknownCode_returnsEmpty() {
        assertThat(repository.findByCode("999999")).isEmpty();
    }

    /**
     * 净值序列长度固定为 365 且按日期升序，保证区间涨跌幅计算口径稳定。
     */
    @Test
    void findNavsByProductCode_fund_returnsSortedYearSeries() {
        List<Nav> navs = repository.findNavsByProductCode("270010");

        assertThat(navs).hasSize(365);
        assertThat(navs).extracting(Nav::date).isSorted();
    }

    /**
     * 净值序列是只读副本，调用方无法回写内部数据。
     */
    @Test
    void findNavsByProductCode_mutation_rejected() {
        List<Nav> navs = repository.findNavsByProductCode("270010");

        assertThatThrownBy(() -> navs.add(navs.get(0)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    /**
     * 客户持仓按客户ID查询，未知客户返回空列表而非 null。
     */
    @Test
    void findByUserId_knownAndUnknownCustomer() {
        assertThat(repository.findByUserId("test-r4-02")).hasSize(14);
        assertThat(repository.findByUserId("edge-missing-rating")).hasSize(3);
        assertThat(repository.findByUserId("no-such-user")).isEmpty();
    }

    /**
     * 研报编号忽略大小写；null 或空白编号返回空，避免 NPE。
     */
    @Test
    void findBySeq_handlesCaseAndBlankInput() {
        assertThat(repository.findBySeq("R001")).isPresent();
        assertThat(repository.findBySeq("r001")).isPresent();
        assertThat(repository.findBySeq(null)).isEmpty();
        assertThat(repository.findBySeq("  ")).isEmpty();
    }

    /**
     * 行情支持名称片段匹配，未知或空白输入返回空。
     */
    @Test
    void getIndexQuote_supportsNameFragmentAndBlankGuard() {
        assertThat(repository.getIndexQuote("沪深300")).isPresent();
        assertThat(repository.getIndexQuote("不存在的指数")).isEmpty();
        assertThat(repository.getIndexQuote(" ")).isEmpty();
    }

    /**
     * 空关键词检索资讯时返回全量列表，供资讯列表场景兜底。
     */
    @Test
    void searchNews_blankKeyword_returnsAll() {
        assertThat(repository.searchNews("")).isNotEmpty();
    }
}
