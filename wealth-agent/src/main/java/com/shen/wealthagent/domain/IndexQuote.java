package com.shen.wealthagent.domain;

/**
 * 指数/黄金行情快照。
 *
 * @param code 标的代码
 * @param name 标的名称
 * @param price 最新价格/点位
 * @param changePct 涨跌幅（%）
 * @param date 行情时点
 * @param source 数据来源
 *
 * @author shen
 * @since 2026-12-07
 */
public record IndexQuote(
        String code,
        String name,
        Double price,
        Double changePct,
        String date,
        String source) {
}
