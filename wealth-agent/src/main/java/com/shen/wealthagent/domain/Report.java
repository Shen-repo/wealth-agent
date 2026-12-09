package com.shen.wealthagent.domain;

/**
 * 研报（财富投研）。
 *
 * @param seq 研报编号
 * @param title 研报标题
 * @param institution 发布机构
 * @param date 发布日期（yyyy-MM-dd）
 * @param category 主题分类
 * @param thesis 核心观点
 * @param rating 投资评级/目标
 * @param risk 风险提示
 * @param source 来源标注
 *
 * @author shen
 * @since 2026-12-07
 */
public record Report(
        String seq,
        String title,
        String institution,
        String date,
        String category,
        String thesis,
        String rating,
        String risk,
        String source) {
}
