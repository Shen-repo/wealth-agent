package com.shen.wealthagent.mcp;

import com.shen.wealthagent.tool.AssetAllocationTool;
import com.shen.wealthagent.tool.HoldingTool;
import com.shen.wealthagent.tool.ProductTool;
import com.shen.wealthagent.tool.ResearchTool;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * MCP 工具目录：集中维护 11 个原子能力的协议契约（名称、描述、inputSchema）与处理器。
 *
 * <p>按业务域分为三组，分别由三个独立 endpoint 暴露，便于按域隔离权限与独立扩缩：</p>
 * <ul>
 *   <li>产品洞察 4 个：产品档案、费率、基金经理、净值；</li>
 *   <li>资产配置 4 个：产品筛选、持仓明细、持仓盈亏、客户画像；</li>
 *   <li>投研资讯 3 个：指数行情、资讯检索、研报解析。</li>
 * </ul>
 *
 * <p>工具名与参数名就是对外契约，必须与 Tool 类上 {@code @Tool}/{@code @ToolParam} 的声明一致；
 * 改任一处都要同步另一处，否则模型按 schema 传参会被下游方法忽略或落到错误参数上。</p>
 *
 * <p>处理器直接复用现有 Tool Bean，业务逻辑保持不变；三个领域 endpoint
 * 通过 {@link #productTools()}、{@link #allocationTools()}、{@link #researchTools()}
 * 分别取用，实现工具服务边界隔离。</p>
 *
 * @author shen
 * @since 2026-12-08
 */
@Component
public class McpToolCatalog {

    /** 产品洞察工具。 */
    private final ProductTool productTool;

    /** 客户持仓工具。 */
    private final HoldingTool holdingTool;

    /** 资产配置筛选工具。 */
    private final AssetAllocationTool assetAllocationTool;

    /** 投研资讯工具。 */
    private final ResearchTool researchTool;

    /**
     * 构造注入四类工具 Bean。
     *
     * @param productTool 产品洞察工具
     * @param holdingTool 客户持仓工具
     * @param assetAllocationTool 资产配置工具
     * @param researchTool 投研资讯工具
     */
    public McpToolCatalog(ProductTool productTool, HoldingTool holdingTool,
            AssetAllocationTool assetAllocationTool, ResearchTool researchTool) {
        this.productTool = productTool;
        this.holdingTool = holdingTool;
        this.assetAllocationTool = assetAllocationTool;
        this.researchTool = researchTool;
    }

    /**
     * 产品洞察域工具：产品档案、费率、基金经理、净值。
     *
     * @return 4 个产品工具的 MCP 规格
     */
    public List<McpServerFeatures.SyncToolSpecification> productTools() {
        return List.of(
                spec("get_product_profile", "查询基金/理财/保险产品的档案信息：产品类型、跟踪标的、资产类别、风险等级、投资策略等",
                        Map.of("product_name", p("string", "产品名称或产品代码")),
                        List.of("product_name"),
                        a -> productTool.getProductProfile(str(a, "product_name"))),
                spec("get_product_fee", "查询基金/理财产品的管理费率和托管费率（单位：%/年）",
                        Map.of("product_name", p("string", "产品名称或产品代码")),
                        List.of("product_name"),
                        a -> productTool.getProductFee(str(a, "product_name"))),
                spec("get_fund_manager", "查询基金的基金经理及其管理该基金的基本情况",
                        Map.of("product_name", p("string", "基金名称或代码")),
                        List.of("product_name"),
                        a -> productTool.getFundManager(str(a, "product_name"))),
                spec("get_product_nav", "查询基金产品的单位净值：最新净值、近N日净值序列与区间涨跌幅（默认近30日，最大365日可覆盖近一年）",
                        Map.of("product_name", p("string", "产品名称或产品代码"),
                                "days", p("integer", "返回最近N个交易日净值（默认30，最大365）")),
                        List.of("product_name"),
                        a -> productTool.getProductNav(str(a, "product_name"), integer(a, "days"))));
    }

    /**
     * 资产配置域工具：产品筛选、持仓明细、持仓盈亏、客户画像。
     *
     * @return 4 个资产配置工具的 MCP 规格
     */
    public List<McpServerFeatures.SyncToolSpecification> allocationTools() {
        Map<String, Object> filterProps = new LinkedHashMap<>();
        filterProps.put("product_type", p("string", "产品类型：FUND(基金)/WEALTH(理财)/INSURANCE(保险)"));
        filterProps.put("asset_class", p("string", "资产大类：EQUITY(权益)/GOLD(黄金)/FIXED_INCOME(固收)/CASH(现金)/INSURANCE(保险)"));
        filterProps.put("max_risk_level", p("integer", "风险等级上限（1~5）"));
        filterProps.put("max_management_fee", p("number", "管理费率上限（%/年）"));
        filterProps.put("min_annual_return", p("number", "最低近一年年化收益率（%）"));
        filterProps.put("max_drawdown", p("number", "最大回撤上限（%，取绝对值）"));
        filterProps.put("min_scale", p("number", "最低产品规模（亿元）"));
        filterProps.put("keyword", p("string", "名称或跟踪标的的模糊匹配关键词，例如 黄金、沪深300、半导体"));

        return List.of(
                spec("filter_products",
                        "按多条件组合筛选基金/理财/保险产品：产品类型、资产大类、风险等级上限、管理费率上限、"
                                + "最低年化收益率、最大回撤上限、最低规模、名称/标的模糊关键词。所有条件均为可选，可组合使用",
                        filterProps, List.of(),
                        a -> assetAllocationTool.filterProducts(
                                str(a, "product_type"), str(a, "asset_class"), integer(a, "max_risk_level"),
                                decimal(a, "max_management_fee"), decimal(a, "min_annual_return"),
                                decimal(a, "max_drawdown"), decimal(a, "min_scale"), str(a, "keyword"))),
                spec("get_customer_holdings", "查询指定客户的全部持仓明细，含产品名称、资产类别、风险等级、市值与成本",
                        Map.of("user_id", p("string", "客户ID，例如 test-r4-02")),
                        List.of("user_id"),
                        a -> holdingTool.getCustomerHoldings(str(a, "user_id"))),
                spec("calc_holding_profit", "计算客户某类资产的持仓盈亏：市值 - 成本；不传 asset_class 则汇总全部持仓",
                        Map.of("user_id", p("string", "客户ID，例如 test-r4-02"),
                                "asset_class", p("string", "资产大类，如 GOLD/EQUITY/FIXED_INCOME/CASH/INSURANCE")),
                        List.of("user_id"),
                        a -> holdingTool.calcHoldingProfit(str(a, "user_id"), str(a, "asset_class"))),
                spec("get_customer_profile", "查询客户画像：风险等级（R1~R5）、年龄、投资期限、可投资金",
                        Map.of("user_id", p("string", "客户ID，例如 test-r4-02")),
                        List.of("user_id"),
                        a -> holdingTool.getCustomerProfile(str(a, "user_id"))));
    }

    /**
     * 投研资讯域工具：指数行情、资讯检索、研报解析。
     *
     * @return 3 个投研工具的 MCP 规格
     */
    public List<McpServerFeatures.SyncToolSpecification> researchTools() {
        return List.of(
                spec("get_index_quote", "查询指数或黄金的最新行情快照：最新点位/价格与涨跌幅。支持沪深300、上证指数、创业板指、中证500、中证白酒、国证半导体芯片、上海金Au99.99等",
                        Map.of("index_name", p("string", "指数或标的名称，例如 沪深300、上海金Au99.99、中证白酒")),
                        List.of("index_name"),
                        a -> researchTool.getIndexQuote(str(a, "index_name"))),
                spec("search_news", "按关键词检索财富投研资讯/研报，返回标题、摘要、类别、日期与来源链接",
                        Map.of("keyword", p("string", "检索关键词，例如 黄金、半导体、债券、白酒、保险")),
                        List.of("keyword"),
                        a -> researchTool.searchNews(str(a, "keyword"))),
                spec("parse_report", "解析/解读一份研报：输入研报标题关键词或编号，返回核心观点、投资评级、风险提示等结构化内容",
                        Map.of("report_keyword", p("string", "研报标题关键词或编号，例如 黄金、半导体、R001")),
                        List.of("report_keyword"),
                        a -> researchTool.parseReport(str(a, "report_keyword"))));
    }

    /**
     * 构造单个工具的 MCP 规格：把 Tool Bean 的方法签名描述成 JSON Schema，
     * 并把调用参数表适配为该方法所需的入参。
     *
     * <p>MCP 的响应载体只认文本或结构化内容，因此处理器产出的 JSON 文本被包成
     * {@link McpSchema.TextContent}；CallToolResult 的 isError 传 false 表示调用成功，
     * “未找到/无数据”属于业务结果而非协议错误，交由模型自行理解与转述。</p>
     *
     * @param name 工具名称
     * @param description 工具描述
     * @param properties JSON Schema 属性定义
     * @param required 必填参数名列表
     * @param handler 参数映射到工具返回文本的处理器
     * @return MCP 工具规格
     */
    private static McpServerFeatures.SyncToolSpecification spec(String name, String description,
            Map<String, Object> properties, List<String> required,
            Function<Map<String, Object>, String> handler) {
        McpSchema.Tool tool = McpSchema.Tool.builder()
                .name(name)
                .description(description)
                // additionalProperties=true 允许调用方携带未声明字段；defs/definitions 预留给 $ref 复用，当前为空。
                .inputSchema(new McpSchema.JsonSchema("object", properties, required, true,
                        Map.<String, Object>of(), Map.<String, Object>of()))
                .build();
        return new McpServerFeatures.SyncToolSpecification(tool,
                (exchange, arguments) -> new McpSchema.CallToolResult(
                        // arguments 为 null 表示调用方未传任何参数，用空 Map 兜底避免处理函数 NPE。
                        List.of(new McpSchema.TextContent(
                                handler.apply(arguments == null ? Map.of() : arguments))),
                        false));
    }

    /**
     * 构造 JSON Schema 的单个属性定义（类型 + 说明），供模型理解参数含义与取值范围。
     *
     * @param type JSON 类型
     * @param description 属性说明
     * @return 属性定义
     */
    private static Map<String, Object> p(String type, String description) {
        Map<String, Object> property = new LinkedHashMap<>();
        property.put("type", type);
        property.put("description", description);
        return property;
    }

    /**
     * 从参数表读取字符串并去掉首尾空白；缺失或全空白均返回 null。
     *
     * <p>返回 null 而不是空串，是为了让下游工具把“未传”和“传了空值”统一视为未提供：
     * 例如 asset_class 为 null 时按全部持仓汇总，keyword 为 null 时不做关键词过滤。</p>
     *
     * @param arguments 调用参数
     * @param key 参数名
     * @return 字符串值或 null
     */
    private static String str(Map<String, Object> arguments, String key) {
        Object value = arguments.get(key);
        if (value == null) {
            return null;
        }
        String text = value.toString().trim();
        return text.isEmpty() ? null : text;
    }

    /**
     * 从参数表读取整数：Number 直接取 intValue，字符串尝试解析，缺失、空白或解析失败均返回 null。
     *
     * <p>解析失败返回 null 而不是抛异常，模型偶发传入 {@code "30天"} 这类非法值时，
     * 下游按“未提供”处理（如净值天数回退默认 30），不会让整次工具调用失败。</p>
     *
     * @param arguments 调用参数
     * @param key 参数名
     * @return 整数值或 null
     */
    private static Integer integer(Map<String, Object> arguments, String key) {
        Object value = arguments.get(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        String text = str(arguments, key);
        if (text == null) {
            return null;
        }
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 从参数表读取浮点数：Number 直接取 doubleValue，字符串尝试解析，缺失、空白或解析失败均返回 null。
     *
     * <p>null 表示筛选条件未设置，例如 max_management_fee 为 null 时不做费率上限过滤；
     * 非法数字同样降级为“未设置”，避免一次格式错误导致整次查询为空。</p>
     *
     * @param arguments 调用参数
     * @param key 参数名
     * @return 浮点数值或 null
     */
    private static Double decimal(Map<String, Object> arguments, String key) {
        Object value = arguments.get(key);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        String text = str(arguments, key);
        if (text == null) {
            return null;
        }
        try {
            return Double.valueOf(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
