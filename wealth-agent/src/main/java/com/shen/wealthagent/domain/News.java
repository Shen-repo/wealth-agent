package com.shen.wealthagent.domain;

/**
 * 资讯/研报（财富投研检索用）。
 *
 * @param seq 序号
 * @param url 来源链接
 * @param title 标题
 * @param content 内容摘要
 * @param category 资讯类别
 * @param date 发布日期
 * @param source 来源
 *
 * @author shen
 * @since 2026-12-07
 */
public record News(
        String seq,
        String url,
        String title,
        String content,
        String category,
        String date,
        String source) {
}
