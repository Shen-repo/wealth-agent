package com.shen.wealthagent.skill;

import java.util.List;
import java.util.Optional;

/**
 * Skill 注册表：汇总全部可用技能，供 Supervisor 意图路由。
 *
 * @author shen
 * @since 2026-12-07
 */
public interface SkillRegistry {

    /**
     * 获取全部已注册技能。
     *
     * @return 技能列表
     */
    List<Skill> all();

    /**
     * 按技能名精确查找。
     *
     * @param name 技能名
     * @return 匹配的技能（不存在则为空）
     */
    Optional<Skill> findByName(String name);
}
