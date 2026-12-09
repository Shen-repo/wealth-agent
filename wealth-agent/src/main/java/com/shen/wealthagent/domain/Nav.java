package com.shen.wealthagent.domain;

/**
 * 基金单位净值。
 *
 * @param productCode 产品代码
 * @param date 净值日期（yyyy-MM-dd）
 * @param nav 单位净值
 *
 * @author shen
 * @since 2026-12-07
 */
public record Nav(
        String productCode,
        String date,
        Double nav) {
}
