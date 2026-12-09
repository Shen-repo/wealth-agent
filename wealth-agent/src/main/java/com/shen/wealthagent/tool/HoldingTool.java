package com.shen.wealthagent.tool;

import com.shen.wealthagent.domain.Customer;
import com.shen.wealthagent.domain.Holding;
import com.shen.wealthagent.repository.CustomerRepository;
import com.shen.wealthagent.repository.HoldingRepository;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 客户持仓类原子能力（对应 MCP 工具：客户画像 / 客户持仓 / 收益计算）。
 *
 * <p>全部为只读查询、无副作用，数据来自本地 Mock 仓库；金额字段统一以“元”为单位并在
 * 字段名中标注 _yuan，避免模型把万元与元混用。</p>
 *
 * @author shen
 * @since 2026-12-07
 */
@Component
public class HoldingTool {

    /** 客户持仓数据访问接口。 */
    private final HoldingRepository holdingRepository;
    /** 客户画像数据访问接口。 */
    private final CustomerRepository customerRepository;

    /**
     * 构造客户持仓工具，注入持仓与画像数据访问接口。
     *
     * @param holdingRepository 客户持仓数据访问接口
     * @param customerRepository 客户画像数据访问接口
     */
    public HoldingTool(HoldingRepository holdingRepository, CustomerRepository customerRepository) {
        this.holdingRepository = holdingRepository;
        this.customerRepository = customerRepository;
    }

    /**
     * 查询指定客户的全部持仓明细（对应 MCP 工具 get_customer_holdings）。
     *
     * @param userId 客户ID，mock 数据形如 test-r4-02（r 后为风险等级）
     * @return 持仓数组 JSON，元素含 product_code/product_name/asset_class/risk_level/
     *         market_value_yuan（持仓市值，元）/cost_amount_yuan（持仓成本，元）；
     *         无持仓时返回纯文本提示
     */
    @Tool(name = "get_customer_holdings",
            description = "查询指定客户(user_id)的全部持仓明细，含产品名称、资产类别、风险等级、市值与成本")
    public String getCustomerHoldings(
            @ToolParam(name = "user_id", required = true, description = "客户ID，例如 test-r4-02") String userId) {
        List<Holding> holdings = holdingRepository.findByUserId(userId);
        if (holdings.isEmpty()) {
            return "未找到客户 " + userId + " 的持仓记录";
        }
        return JsonSupport.toJson(holdings.stream().map(h -> map(
                "product_code", h.productCode(),
                "product_name", h.productName(),
                "asset_class", h.assetClass(),
                "risk_level", h.riskLevel(),
                "market_value_yuan", h.marketValueYuan(),
                "cost_amount_yuan", h.costAmountYuan())).collect(Collectors.toList()));
    }

    /**
     * 计算客户某类资产的持仓盈亏（对应 MCP 工具 calc_holding_profit）。
     *
     * <p>盈亏 = 市值合计 - 成本合计，正数表示浮盈、负数表示浮亏；只做算术汇总，不推断收益率，
     * 以免把历史成本口径包装成收益承诺。</p>
     *
     * @param userId 客户ID，mock 数据形如 test-r4-02
     * @param assetClass 资产大类，如 GOLD/EQUITY/FIXED_INCOME/CASH/INSURANCE；
     *                   传 null 或空白表示汇总该客户全部持仓，大小写不敏感
     * @return 盈亏 JSON，含 market_value_yuan/cost_amount_yuan/profit_yuan（元）、
     *         profit_status（盈利/亏损）与 source；无持仓时返回纯文本提示
     */
    @Tool(name = "calc_holding_profit",
            description = "计算客户某类资产(asset_class，可选)的持仓盈亏：市值 - 成本。"
                    + "asset_class 取值如 GOLD/EQUITY/FIXED_INCOME/CASH/INSURANCE")
    public String calcHoldingProfit(
            @ToolParam(name = "user_id", required = true, description = "客户ID，例如 test-r4-02") String userId,
            @ToolParam(name = "asset_class", required = false,
                    description = "资产大类，如 GOLD；不传则汇总全部持仓") String assetClass) {
        List<Holding> holdings = holdingRepository.findByUserId(userId).stream()
                // asset_class 为空或空白时不过滤，等价于“全部资产”；比较忽略大小写以容忍模型输出小写。
                .filter(h -> assetClass == null || assetClass.isBlank() || assetClass.equalsIgnoreCase(h.assetClass()))
                .toList();
        if (holdings.isEmpty()) {
            return "未找到客户 " + userId + " 的持仓记录";
        }
        double market = holdings.stream().mapToDouble(Holding::marketValueYuan).sum();
        double cost = holdings.stream().mapToDouble(Holding::costAmountYuan).sum();
        double profit = market - cost;
        return JsonSupport.toJson(map(
                "user_id", userId,
                // 未指定资产大类时回显 ALL，表示本次统计覆盖全部持仓。
                "asset_class", assetClass == null ? "ALL" : assetClass.toUpperCase(),
                "market_value_yuan", market,
                "cost_amount_yuan", cost,
                "profit_yuan", profit,
                // 盈亏为零归入“盈利”，仅用于展示分档，不代表任何收益承诺。
                "profit_status", profit >= 0 ? "盈利" : "亏损",
                "source", "mock"));
    }

    /**
     * 查询客户画像（对应 MCP 工具 get_customer_profile）。
     *
     * @param userId 客户ID，mock 数据形如 test-r4-02
     * @return 画像 JSON，含 user_id/risk_level（R1~R5 形式）/age/horizon（投资期限文本）、
     *         capital_yuan（可投资金，元）与 source；客户不存在时返回纯文本提示
     */
    @Tool(name = "get_customer_profile",
            description = "查询客户画像：风险等级（R1~R5）、年龄、投资期限、可投资金")
    public String getCustomerProfile(
            @ToolParam(name = "user_id", required = true, description = "客户ID，例如 test-r4-02") String userId) {
        Optional<Customer> customer = customerRepository.findCustomerByUserId(userId);
        if (customer.isEmpty()) {
            return "未找到客户：" + userId;
        }
        Customer c = customer.get();
        return JsonSupport.toJson(map(
                "user_id", c.userId(),
                "risk_level", "R" + c.riskLevel(),
                "age", c.age(),
                "horizon", c.horizon(),
                "capital_yuan", c.capital(),
                "source", "mock"));
    }

    /**
     * 按 key/value 成对展平参数构造有序 JSON 对象，保持字段输出顺序稳定。
     */
    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }
}
