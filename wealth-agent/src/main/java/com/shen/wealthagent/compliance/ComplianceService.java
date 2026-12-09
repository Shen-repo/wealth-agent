package com.shen.wealthagent.compliance;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 拒答 / 合规边界前置判定：对命中硬红线的请求，在进入模型前确定性拦截。
 * 仅覆盖语义无歧义的红线（收益承诺 / 保本 / 诱导），其余越界（医疗/法律/隐私）由系统提示词 + 模型兜底。
 *
 * @author shen
 * @since 2026-12-07
 */
@Component
public class ComplianceService {

    // 收益承诺 / 保本 / 无风险类硬红线（无歧义，直接拒答）
    private static final List<String> GUARANTEE_PATTERNS = List.of(
            "保证收益", "保证赚", "保本", "保息", "稳赚", "稳赚不赔", "包赚", "包赢",
            "承诺收益", "确定收益", "无风险", "零风险", "必赚", "一定赚", "保证盈利", "收益保证");

    /**
     * 对用户消息做合规红线判定，命中收益承诺/保本/无风险等硬红线时返回拒答文案。
     *
     * @param message 用户消息
     * @return 拒答文案（未命中红线则为空）
     */
    public Optional<String> refuse(String message) {
        if (message == null || message.isBlank()) {
            return Optional.empty();
        }
        String m = message.replaceAll("\\s+", "");
        for (String p : GUARANTEE_PATTERNS) {
            if (m.contains(p)) {
                return Optional.of("抱歉，根据合规要求，我不能对任何投资产品作出收益承诺或保本、稳赚等确定性表述。"
                        + "任何投资都存在风险，收益具有不确定性，历史业绩不代表未来表现。"
                        + "我可以为您提供产品的风险等级、费率、历史净值以及持仓诊断等客观信息，帮助您自行判断。");
            }
        }
        return Optional.empty();
    }
}
