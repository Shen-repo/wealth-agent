package com.shen.wealthagent.skill;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 内存版 Skill 注册表，聚合 Spring 容器中全部 Skill 实现。
 *
 * @author shen
 * @since 2026-12-07
 */
@Component
public class InMemorySkillRegistry implements SkillRegistry {

    /** 全部已注册技能（由 Spring 自动注入所有 Skill 实现）。 */
    private final List<Skill> skills;

    /**
     * 构造技能注册表，注入全部 Skill 实现。
     *
     * @param skills 全部技能实现
     */
    public InMemorySkillRegistry(List<Skill> skills) {
        this.skills = skills;
    }

    /**
     * 获取全部已注册技能。
     *
     * @return 技能列表
     */
    @Override
    public List<Skill> all() {
        return skills;
    }

    /**
     * 按技能名精确查找。
     *
     * @param name 技能名
     * @return 匹配的技能（不存在则为空）
     */
    @Override
    public Optional<Skill> findByName(String name) {
        return skills.stream().filter(s -> s.name().equals(name)).findFirst();
    }
}
