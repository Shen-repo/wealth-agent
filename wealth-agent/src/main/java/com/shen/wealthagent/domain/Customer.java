package com.shen.wealthagent.domain;

/**
 * 客户画像。
 *
 * @param userId 客户ID
 * @param riskLevel 风险等级（1~5，对应 R1~R5）
 * @param age 年龄
 * @param horizon 投资期限
 * @param capital 可投资金（元）
 *
 * @author shen
 * @since 2026-12-07
 */
public record Customer(
        String userId,
        Integer riskLevel,
        Integer age,
        String horizon,
        Double capital) {
}
