package com.shen.wealthagent.tool;

import com.shen.wealthagent.domain.IndexQuote;
import com.shen.wealthagent.domain.News;
import com.shen.wealthagent.domain.Report;
import com.shen.wealthagent.repository.ReportRepository;
import com.shen.wealthagent.repository.ResearchRepository;
import io.agentscope.core.tool.Tool;
import io.agentscope.core.tool.ToolParam;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 财富投研类原子能力（对应 MCP 工具：指数行情 / 资讯检索 / 研报解析）。
 *
 * <p>全部为只读查询、无副作用，数据来自本地 Mock 仓库；返回内容保留 source 与 source_time，
 * 便于模型在结论中标注数据来源与时点。</p>
 *
 * @author shen
 * @since 2026-12-07
 */
@Component
public class ResearchTool {

    /** 财富投研数据访问接口。 */
    private final ResearchRepository researchRepository;
    /** 研报数据访问接口。 */
    private final ReportRepository reportRepository;

    /**
     * 构造财富投研工具，注入投研与研报数据访问接口。
     *
     * @param researchRepository 财富投研数据访问接口
     * @param reportRepository 研报数据访问接口
     */
    public ResearchTool(ResearchRepository researchRepository, ReportRepository reportRepository) {
        this.researchRepository = researchRepository;
        this.reportRepository = reportRepository;
    }

    /**
     * 查询指数或黄金的最新行情快照（对应 MCP 工具 get_index_quote）。
     *
     * @param indexName 指数或标的名称/代码，支持完整名称、名称片段与代码三种输入
     * @return 行情 JSON，含 code/name/price（点位或价格）/change_pct（当日涨跌幅，单位 %）/
     *         source/source_time（行情时点）；未匹配时返回纯文本提示
     */
    @Tool(name = "get_index_quote",
            description = "查询指数或黄金的最新行情快照：最新点位/价格与涨跌幅。支持的标的包括沪深300、上证指数、创业板指、中证500、中证白酒、国证半导体芯片、上海金Au99.99等")
    public String getIndexQuote(
            @ToolParam(name = "index_name", required = true,
                    description = "指数或标的名称，例如 沪深300、上海金Au99.99、中证白酒") String indexName) {
        Optional<IndexQuote> quote = researchRepository.getIndexQuote(indexName);
        if (quote.isEmpty()) {
            return "未找到行情：" + indexName;
        }
        IndexQuote q = quote.get();
        // change_pct 为当日涨跌幅百分数，负数表示下跌；source_time 是行情时点而非查询时间。
        return JsonSupport.toJson(map(
                "code", q.code(),
                "name", q.name(),
                "price", q.price(),
                "change_pct", q.changePct(),
                "source", q.source(),
                "source_time", q.date()));
    }

    /**
     * 按关键词检索财富投研资讯/研报（对应 MCP 工具 search_news）。
     *
     * @param keyword 检索关键词，匹配标题或正文，忽略大小写；空关键词返回全部资讯
     * @return 资讯数组 JSON，元素含 title/summary（正文摘要）/category/date/url/source；
     *         无匹配时返回纯文本提示
     */
    @Tool(name = "search_news",
            description = "按关键词检索财富投研资讯/研报，返回标题、摘要、类别、日期与来源链接")
    public String searchNews(
            @ToolParam(name = "keyword", required = true, description = "检索关键词，例如 黄金、半导体、债券、白酒、保险") String keyword) {
        List<News> news = researchRepository.searchNews(keyword);
        if (news.isEmpty()) {
            return "未找到与「" + keyword + "」相关的资讯";
        }
        // summary 直接取 content 字段，避免模型再自行拼接一遍摘要。
        List<Map<String, Object>> items = news.stream().map(n -> map(
                "title", n.title(),
                "summary", n.content(),
                "category", n.category(),
                "date", n.date(),
                "url", n.url(),
                "source", n.source())).collect(Collectors.toList());
        return JsonSupport.toJson(items);
    }

    /**
     * 解析/解读一份研报（对应 MCP 工具 parse_report）。
     *
     * <p>先按研报编号精确匹配（如 R001），未命中再按标题/观点/分类关键词模糊检索并取首条。</p>
     *
     * @param reportKeyword 研报编号或标题关键词，例如 R001、黄金、半导体
     * @return 研报结构化 JSON，含 seq/title/institution/date/category/thesis（核心观点）/
     *         rating（评级与目标）/risk（风险提示）/source；未匹配时返回纯文本提示
     */
    @Tool(name = "parse_report",
            description = "解析/解读一份研报：输入研报标题关键词或编号，返回核心观点、投资评级、风险提示等结构化内容")
    public String parseReport(
            @ToolParam(name = "report_keyword", required = true,
                    description = "研报标题关键词或编号，例如 黄金、半导体、R001") String reportKeyword) {
        Report report = reportRepository.findBySeq(reportKeyword)
                // 编号未命中时退回关键词检索，兼容用户只记得主题、不记得编号的提问方式。
                .orElseGet(() -> reportRepository.searchByKeyword(reportKeyword).stream().findFirst().orElse(null));
        if (report == null) {
            return "未找到研报：" + reportKeyword;
        }
        return JsonSupport.toJson(map(
                "seq", report.seq(),
                "title", report.title(),
                "institution", report.institution(),
                "date", report.date(),
                "category", report.category(),
                "thesis", report.thesis(),
                "rating", report.rating(),
                "risk", report.risk(),
                "source", report.source()));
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
