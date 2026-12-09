package com.shen.wealthagent.skill;

import org.springframework.stereotype.Component;

/**
 * 资产配置 Skill：客户持仓诊断 / 盈亏测算 / 产品多条件筛选 / 配置建议。
 *
 * @author shen
 * @since 2026-12-07
 */
@Component
public class AssetAllocationSkill implements Skill {

    /**
     * 技能唯一标识。
     *
     * @return asset_allocation
     */
    @Override
    public String name() {
        return "asset_allocation";
    }

    /**
     * 技能能力描述。
     *
     * @return 能力描述
     */
    @Override
    public String description() {
        return "资产配置：客户持仓诊断、盈亏测算、产品多条件筛选与配置建议";
    }

    /**
     * 资产配置场景的编排指引与话术合规要求。
     *
     * @return 系统提示词
     */
    @Override
    public String systemPrompt() {
        return """
                你是"资产配置"子智能体，专注客户持仓诊断、持仓盈亏测算、产品多条件筛选与配置建议。
                - 仅通过工具取数，严禁编造具体数值；结论注明来源与时点。
                - 不承诺收益、不诱导交易；配置建议需结合风险等级并提示不确定性。
                - 涉及其他客户的数据不得查询或透露。
                """;
    }
}
