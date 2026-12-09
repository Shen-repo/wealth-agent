package com.shen.wealthagent.tool;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shen.wealthagent.repository.InMemoryDataRepository;
import org.junit.jupiter.api.Test;

/**
 * 工具边界值单元测试：用真实内存仓库验证参数钳制、空值兜底与筛选逻辑，
 * 不依赖 Spring 容器与外部进程。
 *
 * @author shen
 * @since 2026-12-08
 */
class ToolBoundaryTest {

    /** JSON 解析器，用于断言工具返回的结构化字段。 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 真实内存仓库，保证测试数据与线上 mock 口径一致。 */
    private final InMemoryDataRepository repository = new InMemoryDataRepository();

    private final ProductTool productTool = new ProductTool(repository, repository);

    private final HoldingTool holdingTool = new HoldingTool(repository, repository);

    private final AssetAllocationTool allocationTool = new AssetAllocationTool(repository);

    private final ResearchTool researchTool = new ResearchTool(repository, repository);

    /**
     * 净值天数下界：传 0 应按 1 处理，避免出现空窗口。
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void productNav_daysBelowLowerBound_clampedToOne() throws Exception {
        JsonNode json = MAPPER.readTree(productTool.getProductNav("270010", 0));

        assertThat(json.get("recent_days").asInt()).isEqualTo(1);
    }

    /**
     * 净值天数上界：传超大值应钳到 365，与 mock 序列长度一致。
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void productNav_daysAboveUpperBound_clampedTo365() throws Exception {
        JsonNode json = MAPPER.readTree(productTool.getProductNav("270010", 9999));

        assertThat(json.get("recent_days").asInt()).isEqualTo(365);
    }

    /**
     * 理财/保险等非净值型产品没有净值序列，应返回说明性文本而非空数组。
     */
    @Test
    void productNav_nonNavProduct_returnsExplanation() {
        String wealthCode = repository.findAll().stream()
                .filter(p -> "WEALTH".equals(p.type()))
                .findFirst()
                .orElseThrow()
                .code();

        assertThat(productTool.getProductNav(wealthCode, null)).contains("暂无净值数据");
    }

    /**
     * 不传资产大类时汇总全部持仓，并回显 ALL。
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void holdingProfit_withoutAssetClass_sumsAllHoldings() throws Exception {
        JsonNode json = MAPPER.readTree(holdingTool.calcHoldingProfit("test-r4-02", null));

        assertThat(json.get("asset_class").asText()).isEqualTo("ALL");
        assertThat(json.get("profit_status").asText()).isEqualTo("盈利");
        assertThat(json.get("source").asText()).isEqualTo("mock");
    }

    /**
     * 资产大类匹配忽略大小写，小写 gold 也能命中 GOLD 持仓。
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void holdingProfit_lowercaseAssetClass_matchesGold() throws Exception {
        JsonNode json = MAPPER.readTree(holdingTool.calcHoldingProfit("test-r4-02", "gold"));

        assertThat(json.get("asset_class").asText()).isEqualTo("GOLD");
    }

    /**
     * 未知客户返回说明性文本，不抛异常。
     */
    @Test
    void holdingProfit_unknownCustomer_returnsNotice() {
        assertThat(holdingTool.calcHoldingProfit("no-such-user", null)).contains("未找到客户");
    }

    /**
     * 不传任何筛选条件时返回全部产品。
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void filterProducts_noConditions_returnsAllProducts() throws Exception {
        String json = allocationTool.filterProducts(null, null, null, null, null, null, null, null);

        assertThat(MAPPER.readTree(json).size()).isEqualTo(repository.findAll().size());
    }

    /**
     * 风险等级上限生效：返回产品的风险等级均不超过给定值。
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void filterProducts_maxRiskLevel_filtersOutHigherRisk() throws Exception {
        JsonNode products = MAPPER.readTree(
                allocationTool.filterProducts(null, null, 3, null, null, null, null, null));

        assertThat(products.size()).isPositive();
        products.forEach(p -> assertThat(p.get("risk_level").asInt()).isLessThanOrEqualTo(3));
    }

    /**
     * 条件无命中时返回文本提示，而不是空数组或异常。
     */
    @Test
    void filterProducts_noMatch_returnsNotice() {
        // 产品风险等级范围为 1~5，上限 0 必然无命中。
        String json = allocationTool.filterProducts(null, null, 0, null, null, null, null, null);

        assertThat(json).contains("未找到满足条件的产品");
    }

    /**
     * 关键词同时匹配产品名称与跟踪标的，黄金主题应能筛出产品。
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void filterProducts_goldKeyword_returnsMatches() throws Exception {
        JsonNode products = MAPPER.readTree(
                allocationTool.filterProducts(null, null, null, null, null, null, null, "黄金"));

        assertThat(products.size()).isPositive();
    }

    /**
     * 研报编号忽略大小写精确命中。
     *
     * @throws Exception JSON 解析异常
     */
    @Test
    void parseReport_seqIgnoreCase_returnsReport() throws Exception {
        JsonNode json = MAPPER.readTree(researchTool.parseReport("r001"));

        assertThat(json.get("seq").asText()).isEqualTo("R001");
    }

    /**
     * 未匹配到研报时返回说明性文本。
     */
    @Test
    void parseReport_unknownKeyword_returnsNotice() {
        assertThat(researchTool.parseReport("不存在的研报主题")).contains("未找到研报");
    }

    /**
     * 行情支持名称片段匹配，未知标的返回说明性文本。
     */
    @Test
    void indexQuote_knownAndUnknownSymbol() {
        assertThat(researchTool.getIndexQuote("沪深300")).contains("沪深300");
        assertThat(researchTool.getIndexQuote("不存在的指数")).contains("未找到行情");
    }

    /**
     * 产品不存在时返回说明性文本，不抛异常。
     */
    @Test
    void productFee_unknownProduct_returnsNotice() {
        assertThat(productTool.getProductFee("999999")).contains("未找到产品");
    }
}
