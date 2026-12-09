package com.shen.wealthagent.repository;

import com.shen.wealthagent.domain.Customer;
import java.util.List;
import java.util.Optional;

/**
 * 客户画像数据访问接口。
 *
 * @author shen
 * @since 2026-12-07
 */
public interface CustomerRepository {

    /**
     * 按客户ID查询客户画像。
     *
     * @param userId 客户ID
     * @return 客户画像（不存在则为空）
     */
    Optional<Customer> findCustomerByUserId(String userId);

    /**
     * 查询全部客户画像。
     *
     * @return 全部客户画像列表
     */
    List<Customer> findAllCustomers();
}
