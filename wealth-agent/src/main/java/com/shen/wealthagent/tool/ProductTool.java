package com.shen.wealthagent.tool;

import com.shen.wealthagent.domain.Nav;
import com.shen.wealthagent.domain.Product;
import com.shen.wealthagent.repository.NavRepository;
import com.shen.wealthagent.repository.ProductRepository;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 产品洞察类原子能力（对应 MCP 工具：产品档案 / 费率 / 基金经理 / 净值）。
 *
 * <p>全部为只读查询、无副作用，数据来自本地 Mock 仓库，返回 JSON 字符串供模型直接引用。
 * 方法名与参数名同时是 MCP 契约，改名必须同步 {@code McpToolCatalog}。</p>
 *
 * @author shen
 * @since 2026-12-07
 */
@Component
public class ProductTool {

    /** 产品档案数据访问接口。 */
    private final ProductRepository productRepository;
    /** 基金净值数据访问接口。 */
    private final NavRepository navRepository;

    /**
     * 构造产品洞察工具，注入产品与净值数据访问接口。
     *
     * @param productRepository 产品档案数据访问接口
     * @param navRepository 基金净值数据访问接口
     */
    public ProductTool(ProductRepository productRepository, NavRepository navRepository) {
        this.productRepository = productRepository;
        this.navRepository = navRepository;
    }

    /**
     * 查询基金/理财/保险产品的档案信息（对应 MCP 工具 get_product_profile）。
     *
     * @param productName 产品名称或产品代码，先按代码精确匹配，未命中再按名称模糊匹配
     * @return 产品档案 JSON，含 code/name/type/asset_class/risk_level/track_index/strategy/
     *         top_industries/top_holdings/annual_return_pct（近一年年化，单位 %）/
     *         max_drawdown_pct（最大回撤，单位 %）/scale_yi（规模，单位亿元）/
     *         inception_date（yyyy-MM-dd）/source；产品不存在时返回纯文本提示
     */
    @Tool(name = "get_product_profile",
            description = "查询基金/理财/保险产品的档案信息：产品类型、跟踪标的、资产类别、风险等级、投资策略等")
    public String getProductProfile(
            @ToolParam(name = "product_name", required = true, description = "产品名称或产品代码") String productName) {
        Optional<Product> product = productRepository.findByCode(productName)
                .or(() -> productRepository.findByName(productName));
        if (product.isEmpty()) {
            return "未找到产品：" + productName;
        }
        // 对外字段用蛇形名并以 _pct/_yi 标注单位，避免模型把百分数误当成小数比例或把亿元当成元。
        return JsonSupport.toJson(map(
                "code", product.get().code(),
                "name", product.get().name(),
                "type", product.get().type(),
                "asset_class", product.get().assetClass(),
                "risk_level", product.get().riskLevel(),
                "track_index", product.get().trackIndex(),
                "strategy", product.get().strategy(),
                "top_industries", product.get().topIndustries(),
                "top_holdings", product.get().topHoldings(),
                "annual_return_pct", product.get().annualReturn(),
                "max_drawdown_pct", product.get().maxDrawdown(),
                "scale_yi", product.get().scale(),
                "inception_date", product.get().inceptionDate(),
                "source", product.get().source()));
    }

    /**
     * 查询基金/理财产品的管理费率和托管费率（对应 MCP 工具 get_product_fee）。
     *
     * @param productName 产品名称或产品代码，匹配规则同产品档案查询
     * @return 费率 JSON，含 code/name/management_fee（管理费率，单位 %/年）、
     *         custody_fee（托管费率，单位 %/年）与 source；未披露费率的理财/保险返回 null
     */
    @Tool(name = "get_product_fee",
            description = "查询基金/理财产品的管理费率和托管费率（单位：%/年）")
    public String getProductFee(
            @ToolParam(name = "product_name", required = true, description = "产品名称或产品代码") String productName) {
        Optional<Product> product = productRepository.findByCode(productName)
                .or(() -> productRepository.findByName(productName));
        if (product.isEmpty()) {
            return "未找到产品：" + productName;
        }
        // 费率为百分数数值（0.15 表示 0.15%/年），不是 0.15% 的小数形式。
        return JsonSupport.toJson(map(
                "code", product.get().code(),
                "name", product.get().name(),
                "management_fee", product.get().managementFee(),
                "custody_fee", product.get().custodyFee(),
                "source", product.get().source()));
    }

    /**
     * 查询基金的基金经理（对应 MCP 工具 get_fund_manager）。
     *
     * @param productName 基金名称或代码，匹配规则同产品档案查询
     * @return 基金经理 JSON，含 code/name/fund_manager 与 source；
     *         理财/保险无基金经理时 fund_manager 为 null
     */
    @Tool(name = "get_fund_manager",
            description = "查询基金的基金经理及其管理该基金的基本情况")
    public String getFundManager(
            @ToolParam(name = "product_name", required = true, description = "基金名称或代码") String productName) {
        Optional<Product> product = productRepository.findByCode(productName)
                .or(() -> productRepository.findByName(productName));
        if (product.isEmpty()) {
            return "未找到产品：" + productName;
        }
        return JsonSupport.toJson(map(
                "code", product.get().code(),
                "name", product.get().name(),
                "fund_manager", product.get().fundManager(),
                "source", product.get().source()));
    }

    /**
     * 查询基金产品的单位净值（对应 MCP 工具 get_product_nav）。
     *
     * <p>区间涨跌幅用窗口内首尾净值计算，不是对每日涨跌的简单累加；净值序列按日期升序返回。</p>
     *
     * @param productName 产品名称或代码，匹配规则同产品档案查询
     * @param days 返回最近 N 个净值点，默认 30；超出 1~365 会被夹到边界，防止窗口越界
     * @return 净值 JSON，含 latest_nav/latest_date/recent_days/change_pct（窗口区间涨跌幅，单位 %）、
     *         nav_series（date+nav 数组）与 source；非净值型产品返回纯文本提示
     */
    @Tool(name = "get_product_nav",
            description = "查询基金产品的单位净值：最新净值、近N日净值序列与区间涨跌幅（默认近30日，最大365日可覆盖近一年）")
    public String getProductNav(
            @ToolParam(name = "product_name", required = true, description = "产品名称或产品代码") String productName,
            @ToolParam(name = "days", required = false, description = "返回最近N个交易日净值（默认30，最大365）") Integer days) {
        Optional<Product> product = productRepository.findByCode(productName)
                .or(() -> productRepository.findByName(productName));
        if (product.isEmpty()) {
            return "未找到产品：" + productName;
        }
        List<Nav> series = navRepository.findNavsByProductCode(product.get().code());
        // 理财/保险不是净值型产品，没有序列，返回说明性文本让模型如实告知“未披露”。
        if (series.isEmpty()) {
            return "产品 " + product.get().name() + " 暂无净值数据（可能为理财/保险等非净值型产品）";
        }
        // days 为空时取默认 30，并夹在 1~365：下界防止空窗口，上界与 mock 数据长度一致。
        int n = days == null ? 30 : Math.min(Math.max(days, 1), 365);
        List<Nav> recent = series.subList(Math.max(0, series.size() - n), series.size());
        Nav latest = recent.get(recent.size() - 1);
        Nav first = recent.get(0);
        // 区间涨跌幅 =（末值 - 首值）/ 首值，负数表示区间下跌。
        double changePct = (latest.nav() - first.nav()) / first.nav() * 100;
        return JsonSupport.toJson(map(
                "code", product.get().code(),
                "name", product.get().name(),
                "latest_nav", latest.nav(),
                "latest_date", latest.date(),
                "recent_days", recent.size(),
                "change_pct", Math.round(changePct * 100.0) / 100.0,
                "nav_series", recent.stream()
                        .map(v -> map("date", v.date(), "nav", v.nav()))
                        .collect(Collectors.toList()),
                "source", "mock"));
    }

    /**
     * 按 key/value 成对展平参数构造有序 JSON 对象，保持字段输出顺序稳定，便于阅读与比对。
     */
    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }
}
