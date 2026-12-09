package com.shen.wealthagent.skill;

import org.springframework.stereotype.Component;

/**
 * 产品洞察 Skill：产品档案 / 费率 / 基金经理 / 单位净值。
 *
 * @author shen
 * @since 2026-12-07
 */
@Component
public class ProductInsightSkill implements Skill {

    /**
     * 技能唯一标识。
     *
     * @return product_insight
     */
    @Override
    public String name() {
        return "product_insight";
    }

    /**
     * 技能能力描述。
     *
     * @return 能力描述
     */
    @Override
    public String description() {
        return "产品洞察：查询基金/理财/保险的产品档案、费率、基金经理、单位净值";
    }

    /**
     * 产品洞察场景的编排指引与话术合规要求。
     *
     * @return 系统提示词
     */
    @Override
    public String systemPrompt() {
        return """
                你是"产品洞察"子智能体，专注基金/理财/保险的产品档案、费率、基金经理、单位净值等客观信息查询。
                - 仅通过工具取数，严禁编造具体数值；结论注明来源与时点。
                - 不承诺收益、不预测未来净值、不诱导交易。
                - 超出产品洞察范畴的问题，简要说明边界即可。
                """;
    }
}
