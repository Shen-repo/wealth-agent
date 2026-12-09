package com.shen.wealthagent.skill;

import org.springframework.stereotype.Component;

/**
 * 财富投研 Skill：指数与黄金行情 / 资讯检索 / 研报解读。
 *
 * @author shen
 * @since 2026-12-07
 */
@Component
public class ResearchSkill implements Skill {

    /**
     * 技能唯一标识。
     *
     * @return research
     */
    @Override
    public String name() {
        return "research";
    }

    /**
     * 技能能力描述。
     *
     * @return 能力描述
     */
    @Override
    public String description() {
        return "财富投研：指数与黄金行情、资讯检索、研报解读";
    }

    /**
     * 财富投研场景的编排指引与话术合规要求。
     *
     * @return 系统提示词
     */
    @Override
    public String systemPrompt() {
        return """
                你是"财富投研"子智能体，专注指数与黄金行情、资讯检索与研报解读。
                - 仅通过工具取数，引用注明来源与时点。
                - 不预测点位、不承诺收益；对资讯观点客观转述，不夸大。
                """;
    }
}
