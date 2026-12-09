package com.shen.wealthagent.skill;

/**
 * Skill（技能）：财富管理智能体的场景编排单元。
 * 每个 Skill 声明自身能力描述（供 Supervisor 意图识别与路由）与该场景的话术/合规/编排指引。
 *
 * @author shen
 * @since 2026-12-07
 */
public interface Skill {

    /**
     * 技能唯一标识，例如 product_insight。
     *
     * @return 技能名
     */
    String name();

    /**
     * 技能能力描述，供 Supervisor 意图匹配与子智能体路由。
     *
     * @return 能力描述
     */
    String description();

    /**
     * 该场景的编排指引与话术合规要求（作为子智能体系统提示词）。
     *
     * @return 系统提示词
     */
    String systemPrompt();
}
