package com.shen.wealthagent.tool;

import com.shen.wealthagent.domain.Product;
import com.shen.wealthagent.repository.ProductRepository;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 资产配置类原子能力（对应 MCP 工具：多条件产品筛选）。
 *
 * <p>只读筛选、无副作用；所有条件均为可选，未传的条件不参与过滤，空结果返回说明性文本
 * 而不是抛异常，交由模型如实告知“未找到符合条件的产品”。</p>
 *
 * @author shen
 * @since 2026-12-07
 */
@Component
public class AssetAllocationTool {

    /** 产品档案数据访问接口。 */
    private final ProductRepository productRepository;

    /**
     * 构造资产配置工具，注入产品数据访问接口。
     *
     * @param productRepository 产品档案数据访问接口
     */
    public AssetAllocationTool(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    /**
     * 按多条件组合筛选基金/理财/保险产品（对应 MCP 工具 filter_products），
     * 所有筛选条件均为可选，可任意组合使用。
     *
     * <p>参数为 null 或空白时跳过该条件；产品侧对应字段缺失时视为不满足该条件，
     * 避免把“未披露”误判为达标。金额、费率、收益率、回撤均按数值直接比较。</p>
     *
     * @param productType 产品类型：FUND(基金)/WEALTH(理财)/INSURANCE(保险)
     * @param assetClass 资产大类：EQUITY(权益)/GOLD(黄金)/FIXED_INCOME(固收)/CASH(现金)/INSURANCE(保险)
     * @param maxRiskLevel 风险等级上限（1~5），筛选风险等级不超过该值的产品
     * @param maxManagementFee 管理费率上限（%/年），筛选管理费率不超过该值的产品
     * @param minAnnualReturn 最低年化收益率（%），筛选近一年年化收益率不低于该值的产品
     * @param maxDrawdown 最大回撤上限（%，取绝对值），筛选最大回撤不超过该值的产品
     * @param minScale 最低产品规模（亿元），筛选规模不低于该值的产品
     * @param keyword 名称或跟踪标的的模糊匹配关键词，例如 黄金、沪深300、半导体
     * @return 匹配产品数组 JSON，元素含 code/name/type/asset_class/risk_level/track_index/
     *         management_fee（%/年）/annual_return_pct（%）/max_drawdown_pct（%）/scale_yi（亿元）/source；
     *         无匹配时返回纯文本提示
     */
    @Tool(name = "filter_products",
            description = "按多条件组合筛选基金/理财/保险产品：产品类型、资产大类、风险等级上限、管理费率上限、"
                    + "最低年化收益率、最大回撤上限、最低规模、名称/标的模糊关键词。所有条件均为可选，可组合使用，"
                    + "返回匹配产品清单")
    public String filterProducts(
            @ToolParam(name = "product_type", required = false,
                    description = "产品类型：FUND(基金)/WEALTH(理财)/INSURANCE(保险)") String productType,
            @ToolParam(name = "asset_class", required = false,
                    description = "资产大类：EQUITY(权益)/GOLD(黄金)/FIXED_INCOME(固收)/CASH(现金)/INSURANCE(保险)")
                    String assetClass,
            @ToolParam(name = "max_risk_level", required = false,
                    description = "风险等级上限（1~5），筛选风险等级不超过该值的产品") Integer maxRiskLevel,
            @ToolParam(name = "max_management_fee", required = false,
                    description = "管理费率上限（%/年），筛选管理费率不超过该值的产品") Double maxManagementFee,
            @ToolParam(name = "min_annual_return", required = false,
                    description = "最低年化收益率（%），筛选近一年年化收益率不低于该值的产品") Double minAnnualReturn,
            @ToolParam(name = "max_drawdown", required = false,
                    description = "最大回撤上限（%，取绝对值），筛选最大回撤不超过该值的产品") Double maxDrawdown,
            @ToolParam(name = "min_scale", required = false,
                    description = "最低产品规模（亿元），筛选规模不低于该值的产品") Double minScale,
            @ToolParam(name = "keyword", required = false,
                    description = "名称或跟踪标的的模糊匹配关键词，例如 黄金、沪深300、半导体") String keyword) {

        List<Product> matched = productRepository.findAll().stream()
                // 字符串类条件忽略大小写，空白串按“未设置”处理。
                .filter(p -> productType == null || productType.isBlank() || productType.equalsIgnoreCase(p.type()))
                .filter(p -> assetClass == null || assetClass.isBlank() || assetClass.equalsIgnoreCase(p.assetClass()))
                // 数值类条件只在产品字段可比较时生效：字段为 null 视为不满足，避免空值被误判达标。
                .filter(p -> maxRiskLevel == null || (p.riskLevel() != null && p.riskLevel() <= maxRiskLevel))
                .filter(p -> maxManagementFee == null
                        || (p.managementFee() != null && p.managementFee() <= maxManagementFee))
                .filter(p -> minAnnualReturn == null
                        || (p.annualReturn() != null && p.annualReturn() >= minAnnualReturn))
                .filter(p -> maxDrawdown == null
                        || (p.maxDrawdown() != null && p.maxDrawdown() <= maxDrawdown))
                .filter(p -> minScale == null
                        || (p.scale() != null && p.scale() >= minScale))
                // 关键词同时匹配产品名称与跟踪标的，覆盖“黄金/沪深300/半导体”等口语输入。
                .filter(p -> keyword == null || keyword.isBlank()
                        || containsIgnoreCase(p.name(), keyword) || containsIgnoreCase(p.trackIndex(), keyword))
                .toList();

        if (matched.isEmpty()) {
            // 空结果不是异常，用文本说明让模型如实转述，而不是编造近似产品。
            return "未找到满足条件的产品";
        }
        List<Map<String, Object>> items = matched.stream().map(p -> map(
                "code", p.code(),
                "name", p.name(),
                "type", p.type(),
                "asset_class", p.assetClass(),
                "risk_level", p.riskLevel(),
                "track_index", p.trackIndex(),
                "management_fee", p.managementFee(),
                "annual_return_pct", p.annualReturn(),
                "max_drawdown_pct", p.maxDrawdown(),
                "scale_yi", p.scale(),
                "source", p.source())).collect(Collectors.toList());
        return JsonSupport.toJson(items);
    }

    /**
     * 忽略大小写的子串包含判断，value 为 null 时视为不匹配。
     *
     * @param value 待匹配文本
     * @param keyword 关键词
     * @return 是否包含
     */
    private static boolean containsIgnoreCase(String value, String keyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(keyword.toLowerCase(Locale.ROOT));
    }

    /**
     * 按 key/value 成对展平参数构造有序 JSON 对象，保持字段输出顺序稳定。
     */
    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }
}
