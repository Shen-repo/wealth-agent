package com.shen.wealthagent.domain;

/**
 * 产品档案（基金/理财/保险统一模型）。
 *
 * @param code 产品代码
 * @param name 产品名称
 * @param type 产品类型（FUND 基金 / WEALTH 理财 / INSURANCE 保险）
 * @param assetClass 资产大类（EQUITY 权益 / GOLD 黄金 / FIXED_INCOME 固收 / CASH 现金 / INSURANCE 保险）
 * @param riskLevel 风险等级（1~5）
 * @param trackIndex 跟踪标的指数
 * @param managementFee 管理费率（%/年）
 * @param custodyFee 托管费率（%/年）
 * @param fundManager 基金经理
 * @param inceptionDate 产品成立日期
 * @param strategy 投资策略
 * @param topIndustries 重仓行业（逗号分隔）
 * @param topHoldings 重仓个股或标的（逗号分隔）
 * @param annualReturn 近一年年化收益率（%）
 * @param maxDrawdown 最大回撤（%）
 * @param scale 产品规模（亿元）
 * @param source 数据来源
 *
 * @author shen
 * @since 2026-12-07
 */
public record Product(
        String code,
        String name,
        String type,
        String assetClass,
        Integer riskLevel,
        String trackIndex,
        Double managementFee,
        Double custodyFee,
        String fundManager,
        String inceptionDate,
        String strategy,
        String topIndustries,
        String topHoldings,
        Double annualReturn,
        Double maxDrawdown,
        Double scale,
        String source) {
}
