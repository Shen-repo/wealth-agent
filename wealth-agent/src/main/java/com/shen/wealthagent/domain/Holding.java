package com.shen.wealthagent.domain;

/**
 * 客户持仓记录。
 *
 * @param userId 客户ID
 * @param productCode 产品代码
 * @param productName 产品名称
 * @param productType 产品类型（FUND / WEALTH / INSURANCE）
 * @param assetClass 资产大类
 * @param riskLevel 风险等级
 * @param marketValueYuan 持仓市值（元）
 * @param costAmountYuan 持仓成本（元）
 *
 * @author shen
 * @since 2026-12-07
 */
public record Holding(
        String userId,
        String productCode,
        String productName,
        String productType,
        String assetClass,
        Integer riskLevel,
        Double marketValueYuan,
        Double costAmountYuan) {
}
