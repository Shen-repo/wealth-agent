package com.shen.wealthagent.repository;

import com.shen.wealthagent.domain.Nav;
import java.util.List;
import java.util.Optional;

/**
 * 基金净值数据访问接口。
 *
 * @author shen
 * @since 2026-12-07
 */
public interface NavRepository {

    /**
     * 查询指定产品的历史净值序列（按日期升序）。
     *
     * @param productCode 产品代码
     * @return 历史净值列表（无数据则为空列表）
     */
    List<Nav> findNavsByProductCode(String productCode);

    /**
     * 查询指定产品的最新净值。
     *
     * @param productCode 产品代码
     * @return 最新净值（无数据则为空）
     */
    Optional<Nav> findLatestNav(String productCode);
}
