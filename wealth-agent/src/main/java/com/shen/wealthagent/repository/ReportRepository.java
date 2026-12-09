package com.shen.wealthagent.repository;

import com.shen.wealthagent.domain.Report;
import java.util.List;
import java.util.Optional;

/**
 * 研报数据访问接口。
 *
 * @author shen
 * @since 2026-12-07
 */
public interface ReportRepository {

    /**
     * 按研报编号精确查询。
     *
     * @param seq 研报编号
     * @return 研报（不存在则为空）
     */
    Optional<Report> findBySeq(String seq);

    /**
     * 按关键词检索研报（匹配标题、核心观点或分类）。
     *
     * @param keyword 检索关键词
     * @return 匹配的研报列表
     */
    List<Report> searchByKeyword(String keyword);
}
