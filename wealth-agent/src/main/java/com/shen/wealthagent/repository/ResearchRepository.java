package com.shen.wealthagent.repository;

import com.shen.wealthagent.domain.IndexQuote;
import com.shen.wealthagent.domain.News;
import java.util.List;
import java.util.Optional;

/**
 * 财富投研数据访问：资讯检索 + 指数/黄金行情。
 *
 * @author shen
 * @since 2026-12-07
 */
public interface ResearchRepository {

    /**
     * 按关键词检索财富投研资讯/研报。
     *
     * @param keyword 检索关键词
     * @return 匹配的资讯/研报列表
     */
    List<News> searchNews(String keyword);

    /**
     * 查询指定指数或黄金的最新行情快照。
     *
     * @param name 指数或标的名称/代码
     * @return 匹配的行情快照（不存在则为空）
     */
    Optional<IndexQuote> getIndexQuote(String name);
}
