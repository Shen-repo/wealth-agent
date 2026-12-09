package com.shen.wealthagent.repository;

import com.shen.wealthagent.domain.Holding;
import java.util.List;

/**
 * 客户持仓数据访问接口。
 *
 * @author shen
 * @since 2026-12-07
 */
public interface HoldingRepository {

    /**
     * 查询指定客户的全部持仓记录。
     *
     * @param userId 客户ID
     * @return 该客户的持仓记录列表
     */
    List<Holding> findByUserId(String userId);
}
