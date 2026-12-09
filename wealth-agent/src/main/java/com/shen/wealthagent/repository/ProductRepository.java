package com.shen.wealthagent.repository;

import com.shen.wealthagent.domain.Product;
import java.util.List;
import java.util.Optional;

/**
 * 产品档案数据访问接口。
 *
 * @author shen
 * @since 2026-12-07
 */
public interface ProductRepository {

    /**
     * 按产品代码精确查询产品档案。
     *
     * @param code 产品代码
     * @return 匹配的产品档案（不存在则为空）
     */
    Optional<Product> findByCode(String code);

    /**
     * 按产品名称模糊查询产品档案。
     *
     * @param name 产品名称
     * @return 匹配的产品档案（不存在则为空）
     */
    Optional<Product> findByName(String name);

    /**
     * 查询全部产品档案。
     *
     * @return 全部产品档案列表
     */
    List<Product> findAll();
}
