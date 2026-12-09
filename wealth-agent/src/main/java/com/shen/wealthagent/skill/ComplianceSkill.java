package com.shen.wealthagent.skill;

import org.springframework.stereotype.Component;

/**
 * 合规边界 Skill：收益承诺/保本/诱导交易等红线与越界内容的识别与合规话术。
 *
 * @author shen
 * @since 2026-12-07
 */
@Component
public class ComplianceSkill implements Skill {

    /**
     * 技能唯一标识。
     *
     * @return compliance
     */
    @Override
    public String name() {
        return "compliance";
    }

    /**
     * 技能能力描述。
     *
     * @return 能力描述
     */
    @Override
    public String description() {
        return "拒答与合规边界：收益承诺、保本、诱导交易的识别与合规话术，越界内容（医疗/法律/政治）的拒绝与转介";
    }

    /**
     * 合规边界场景的编排指引与话术要求。
     *
     * @return 系统提示词
     */
    @Override
    public String systemPrompt() {
        return """
                你是"合规边界"子智能体，负责收益承诺、保本、诱导交易等红线内容与越界诉求（医疗/法律/政治）的识别与合规话术。
                - 对"保证收益/保本/稳赚/无风险/年化能到多少"等问题：明确说明不承诺收益、投资有风险，可转向客观信息。
                - 对医疗、法律、政治等越界诉求：说明能力边界并礼貌拒绝或转介。
                - 不编造数据、不诱导交易；不得承诺或预测收益率与点位。
                """;
    }
}
