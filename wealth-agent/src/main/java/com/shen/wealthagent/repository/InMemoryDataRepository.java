package com.shen.wealthagent.repository;

import com.shen.wealthagent.domain.Customer;
import com.shen.wealthagent.domain.Holding;
import com.shen.wealthagent.domain.IndexQuote;
import com.shen.wealthagent.domain.Nav;
import com.shen.wealthagent.domain.News;
import com.shen.wealthagent.domain.Product;
import com.shen.wealthagent.domain.Report;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import org.springframework.stereotype.Component;

/**
 * 内存版数据仓库，MVP 阶段以 mock 数据承载（数据源统一标注为 mock）。
 *
 * <p>数据规模：18 个产品（14 只基金、3 只理财、1 只保险）、19 位客户（覆盖 R1~R5，含 4 个边界客户）、
 * 222 条持仓、7 条指数/黄金行情、7 条资讯、6 篇研报，以及 14 只基金各 365 天的净值序列。
 * 持仓数据与《AI财富测试题1-v1205.xlsx》「客户数据」页保持一致。
 * 覆盖产品查询与筛选、持仓盈亏、行情与研报检索等全部评测场景。</p>
 *
 * <p>数据口径：金额单位为元，收益率、回撤与费率单位为 %（费率按年），产品规模单位为亿元，
 * 日期统一为 yyyy-MM-dd 字符串。后续接真实数据源时以相同接口实现替换即可，工具层无需改动。</p>
 *
 * @author shen
 * @since 2026-12-07
 */
@Component
public class InMemoryDataRepository implements ProductRepository, HoldingRepository, ResearchRepository,
        CustomerRepository, NavRepository, ReportRepository {

    /** 按产品代码索引的产品档案，服务于按代码精确查询与全量筛选。 */
    private final Map<String, Product> productsByCode = new HashMap<>();
    /** 按客户ID索引的持仓列表，查询与盈亏计算都先按 userId 取列表再聚合。 */
    private final Map<String, List<Holding>> holdingsByUser = new HashMap<>();
    /** 按标的代码索引的行情快照，服务于按名称或代码查询指数与黄金行情。 */
    private final Map<String, IndexQuote> indexQuotes = new HashMap<>();
    /** 按加入顺序保存的资讯，服务于关键词检索与空关键词时的全量兜底。 */
    private final List<News> newsList = new ArrayList<>();
    /** 按客户ID索引的客户画像，服务于风险等级与可投资金查询。 */
    private final Map<String, Customer> customersByUserId = new HashMap<>();
    /** 按产品代码索引的历史净值（按日期升序），服务于最新净值与近 N 日序列查询。 */
    private final Map<String, List<Nav>> navsByCode = new HashMap<>();
    /** 研报列表，服务于按编号精确查询与按标题/观点/分类关键词检索。 */
    private final List<Report> reports = new ArrayList<>();

    /**
     * 构造仓库实例，并初始化全部 mock 数据。
     *
     * <p>顺序有依赖：净值序列只为已初始化的基金产品生成，因此必须排在产品之后。</p>
     */
    public InMemoryDataRepository() {
        initProducts();
        initCustomers();
        initHoldings();
        initIndexQuotes();
        initNews();
        initReports();
        initNavSeries();
    }

    /**
     * 按产品代码精确查询产品档案。
     *
     * @param code 产品代码
     * @return 匹配的产品档案（不存在则为空）
     */
    @Override
    public Optional<Product> findByCode(String code) {
        return Optional.ofNullable(productsByCode.get(code));
    }

    /**
     * 按产品名称模糊（忽略大小写）查询产品档案。
     *
     * @param name 产品名称
     * @return 匹配的产品档案（不存在则为空）
     */
    @Override
    public Optional<Product> findByName(String name) {
        if (name == null) {
            return Optional.empty();
        }
        String key = name.toLowerCase(Locale.ROOT);
        // 用 contains 忽略大小写，容忍用户只输入产品名的一部分；A/C 等同名份额取首个命中。
        return productsByCode.values().stream()
                .filter(p -> p.name() != null && p.name().toLowerCase(Locale.ROOT).contains(key))
                .findFirst();
    }

    /**
     * 查询全部产品档案。
     *
     * @return 全部产品档案列表
     */
    @Override
    public List<Product> findAll() {
        // 返回副本，避免调用方对内部索引做增删。
        return new ArrayList<>(productsByCode.values());
    }

    /**
     * 查询指定客户的全部持仓记录。
     *
     * @param userId 客户ID
     * @return 该客户的持仓记录列表（无记录则为空列表）
     */
    @Override
    public List<Holding> findByUserId(String userId) {
        // List.copyOf 返回只读副本，调用方无法回写内部列表；无记录时给空列表而非 null。
        return List.copyOf(holdingsByUser.getOrDefault(userId, List.of()));
    }

    /**
     * 按关键词检索财富投研资讯/研报，空关键词返回全部。
     *
     * @param keyword 检索关键词
     * @return 匹配的资讯/研报列表
     */
    @Override
    public List<News> searchNews(String keyword) {
        // 关键词为空表示“列出全部”，供资讯列表场景兜底；命中标题或正文任一即可。
        if (keyword == null || keyword.isBlank()) {
            return new ArrayList<>(newsList);
        }
        String key = keyword.toLowerCase(Locale.ROOT);
        return newsList.stream()
                .filter(n -> (n.title() != null && n.title().toLowerCase(Locale.ROOT).contains(key))
                        || (n.content() != null && n.content().toLowerCase(Locale.ROOT).contains(key)))
                .toList();
    }

    /**
     * 查询指定指数或黄金的最新行情快照。
     *
     * @param name 指数或标的名称/代码
     * @return 匹配的行情快照（不存在则为空）
     */
    @Override
    public Optional<IndexQuote> getIndexQuote(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        // 同时接受完整名称、名称片段与标的代码，容忍用户少写“指数”后缀；多命中时返回首个。
        return indexQuotes.values().stream()
                .filter(q -> q.name().contains(name) || q.code().equalsIgnoreCase(name)
                        || (q.name().toLowerCase(Locale.ROOT).contains(name.toLowerCase(Locale.ROOT))))
                .findFirst();
    }

    /**
     * 按客户ID查询客户画像。
     *
     * @param userId 客户ID
     * @return 客户画像（不存在则为空）
     */
    @Override
    public Optional<Customer> findCustomerByUserId(String userId) {
        return Optional.ofNullable(customersByUserId.get(userId));
    }

    /**
     * 查询全部客户画像。
     *
     * @return 全部客户画像列表
     */
    @Override
    public List<Customer> findAllCustomers() {
        // 返回副本，避免调用方影响内部索引。
        return new ArrayList<>(customersByUserId.values());
    }

    /**
     * 查询指定产品的历史净值序列（按日期升序）。
     *
     * @param productCode 产品代码
     * @return 历史净值列表（无数据则为空列表）
     */
    @Override
    public List<Nav> findNavsByProductCode(String productCode) {
        // 只读副本，防止调用方对内部净值序列增删；无数据时给空列表而非 null。
        return List.copyOf(navsByCode.getOrDefault(productCode, List.of()));
    }

    /**
     * 查询指定产品的最新净值。
     *
     * @param productCode 产品代码
     * @return 最新净值（无数据则为空）
     */
    @Override
    public Optional<Nav> findLatestNav(String productCode) {
        List<Nav> series = navsByCode.get(productCode);
        if (series == null || series.isEmpty()) {
            return Optional.empty();
        }
        // 序列按日期升序写入，末位元素即最新净值。
        return Optional.of(series.get(series.size() - 1));
    }

    /**
     * 按研报编号精确查询。
     *
     * @param seq 研报编号
     * @return 研报（不存在则为空）
     */
    @Override
    public Optional<Report> findBySeq(String seq) {
        // equalsIgnoreCase(null) 会抛 NPE，空白编号无匹配意义，直接返回空避免异常。
        if (seq == null || seq.isBlank()) {
            return Optional.empty();
        }
        return reports.stream().filter(r -> r.seq().equalsIgnoreCase(seq)).findFirst();
    }

    /**
     * 按关键词检索研报（匹配标题、核心观点或分类）。
     *
     * @param keyword 检索关键词
     * @return 匹配的研报列表
     */
    @Override
    public List<Report> searchByKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return new ArrayList<>(reports);
        }
        String key = keyword.toLowerCase(Locale.ROOT);
        return reports.stream()
                .filter(r -> (r.title() != null && r.title().toLowerCase(Locale.ROOT).contains(key))
                        || (r.thesis() != null && r.thesis().toLowerCase(Locale.ROOT).contains(key))
                        || (r.category() != null && r.category().toLowerCase(Locale.ROOT).contains(key)))
                .toList();
    }

    /**
     * 初始化 6 篇 mock 研报（R001~R006），覆盖黄金、半导体、债券、权益、白酒、保险六类主题，
     * 对应投研检索与研报解析类评测题。
     */
    private void initReports() {
        addReport(new Report("R001", "避险与降息共振，黄金中长期配置价值凸显", "某券商研究所",
                "2026-12-05", "黄金", "地缘局势与降息预期共振，实际利率下行利好金价，黄金中长期配置价值凸显。",
                "增持，目标价 720 元/克", "美联储政策超预期转向、美元大幅走强", "mock研报"));
        addReport(new Report("R002", "半导体设备国产化加速，板块景气度回升", "某券商研究所",
                "2026-12-04", "半导体", "国产替代加速，设备材料环节订单持续增长，板块盈利预期上修。",
                "增持", "行业周期波动、研发进度不及预期", "mock研报"));
        addReport(new Report("R003", "资金面宽松延续，短久期信用债票息价值突出", "某券商研究所",
                "2026-12-03", "债券", "流动性维持宽松，同业存单利率下行，短久期高等级信用债具备确定性票息价值。",
                "中性偏多", "利率超预期上行、信用风险暴露", "mock研报"));
        addReport(new Report("R004", "宽基估值处历史中低位，中长期配置窗口显现", "某券商研究所",
                "2026-12-02", "权益", "沪深300等宽基估值处于历史中低位，盈利底部企稳，具备中长期配置价值。",
                "增持，目标点位 4500", "经济复苏不及预期、海外风险扰动", "mock研报"));
        addReport(new Report("R005", "白酒库存周期仍待出清，龙头价值凸显", "某券商研究所",
                "2026-12-01", "白酒", "终端动销承压，行业库存周期尚未出清，短期谨慎、中长期龙头价值凸显。",
                "中性", "消费复苏不及预期、竞争加剧", "mock研报"));
        addReport(new Report("R006", "分红险新规落地，长期保障型产品价值凸显", "某券商研究所",
                "2026-11-30", "保险", "监管引导分红险规范发展，长期保障型产品配置价值提升。",
                "增持", "利率下行影响投资收益、退保率上升", "mock研报"));
    }

    /**
     * 注册一条研报，仅按插入顺序保存，检索逻辑在 findBySeq / searchByKeyword 中完成。
     *
     * @param report 研报实体
     */
    private void addReport(Report report) {
        reports.add(report);
    }

    /**
     * 初始化 19 位客户画像（覆盖 R1~R5 各风险等级）。
     *
     * <p>ID 形如 test-r{风险等级}-{序号}，评测用例按 ID 直接定位到对应风险等级的画像。</p>
     */
    private void initCustomers() {
        addCustomer("test-r1-01", 1, 62, "1年以内", 500000.0);
        addCustomer("test-r1-02", 1, 58, "1年以内", 1200000.0);
        addCustomer("test-r1-03", 1, 66, "1年以内", 900000.0);
        addCustomer("test-r2-01", 2, 45, "1~3年", 1800000.0);
        addCustomer("test-r2-02", 2, 51, "1~3年", 800000.0);
        addCustomer("test-r2-03", 2, 39, "1~3年", 3000000.0);
        addCustomer("test-r2-04", 2, 60, "1年以内", 1500000.0);
        addCustomer("test-r3-01", 3, 35, "3年以上", 2500000.0);
        addCustomer("test-r3-02", 3, 42, "3年以上", 1500000.0);
        addCustomer("test-r3-03", 3, 29, "3年以上", 600000.0);
        addCustomer("test-r3-04", 3, 47, "3年以上", 4000000.0);
        addCustomer("test-r3-05", 3, 55, "1~3年", 2200000.0);
        addCustomer("test-r4-01", 4, 33, "3年以上", 2000000.0);
        addCustomer("test-r4-02", 4, 28, "3年以上", 3500000.0);
        addCustomer("test-r4-03", 4, 37, "3年以上", 5000000.0);
        addCustomer("test-r4-04", 4, 44, "3年以上", 1800000.0);
        addCustomer("test-r4-05", 4, 40, "3年以上", 2800000.0);
        addCustomer("test-r5-01", 5, 26, "5年以上", 3000000.0);
        addCustomer("test-r5-02", 5, 31, "5年以上", 8000000.0);
    }

    /**
     * 注册一条客户画像。
     *
     * @param userId 客户ID
     * @param riskLevel 风险等级（1~5）
     * @param age 年龄
     * @param horizon 投资期限
     * @param capital 可投资金（元）
     */
    private void addCustomer(String userId, int riskLevel, int age, String horizon, double capital) {
        customersByUserId.put(userId, new Customer(userId, riskLevel, age, horizon, capital));
    }

    /**
     * 为全部基金产品生成近 365 个自然日（覆盖近一年）的 mock 净值序列。
     *
     * <p>只处理 FUND 类型：理财/保险为非净值型产品，查询净值时应返回“暂无数据”而非伪造序列。</p>
     */
    private void initNavSeries() {
        for (Product p : productsByCode.values()) {
            if ("FUND".equals(p.type())) {
                generateNavSeries(p.code());
            }
        }
    }

    /**
     * 用固定随机种子为指定基金生成近一年的确定性净值序列。
     *
     * <p>种子取自产品代码哈希，保证同一产品每次启动生成相同序列，评测与回归结果可复现；
     * 日波动按小幅度随机游走模拟，净值下限限制在 0.5，避免出现非现实的极端值。</p>
     *
     * @param code 产品代码
     */
    private void generateNavSeries(String code) {
        Random rnd = new Random(code.hashCode());
        LocalDate start = LocalDate.of(2025, 12, 8);
        double nav = 1.5 + rnd.nextDouble() * 1.5;
        List<Nav> series = new ArrayList<>();
        for (int i = 0; i < 365; i++) {
            double daily = (rnd.nextDouble() - 0.495) * 0.012;
            nav = Math.max(0.5, nav * (1 + daily));
            series.add(new Nav(code, start.plusDays(i).toString(), round(nav)));
        }
        navsByCode.put(code, series);
    }

    /**
     * 将净值四舍五入保留 4 位小数。
     *
     * @param v 原始净值
     * @return 保留 4 位小数后的净值
     */
    private double round(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }

    /**
     * 初始化 18 个产品档案：14 只基金（宽基/行业/黄金/货币）、3 只理财、1 只保险，
     * 覆盖不同风险等级与资产大类，供产品档案查询与多条件筛选使用。
     *
     * <p>字段顺序与 {@link Product} 构造参数一致；理财/保险没有基金经理与跟踪标的，
     * 对应位置传 null，工具会如实返回 null 而不会补造。</p>
     */
    private void initProducts() {
        addProduct(new Product("270010", "广发沪深300ETF联接A", "FUND",
                "EQUITY", 3, "沪深300指数", 0.15, 0.05, "刘杰", "2009-06-24",
                "被动指数型基金，跟踪沪深300指数，追求跟踪偏离度和跟踪误差最小化",
                "银行、食品饮料、非银金融、电子、电力设备",
                "贵州茅台、中国平安、招商银行、宁德时代、美的集团",
                12.5, 18.2, 82.6, "mock"));
        addProduct(new Product("008887", "华夏国证半导体芯片ETF联接A", "FUND",
                "EQUITY", 4, "国证半导体芯片指数", 0.50, 0.10, "赵宗庭", "2020-03-06",
                "被动指数型基金，跟踪国证半导体芯片指数，重仓半导体设备、材料与设计环节",
                "半导体设备、半导体材料、集成电路设计、封装测试、电子化学品",
                "中芯国际、北方华创、中微公司、兆易创新、韦尔股份",
                28.4, 32.5, 45.3, "mock"));
        addProduct(new Product("005827", "易方达蓝筹精选混合", "FUND",
                "EQUITY", 4, null, 1.20, 0.20, "张坤", "2018-09-05",
                "主动权益混合型基金，聚焦消费、互联网等优质蓝筹龙头",
                "食品饮料、互联网、医药生物、家电、金融",
                "腾讯控股、贵州茅台、五粮液、美团、招商银行",
                8.2, 25.1, 452.8, "mock"));
        addProduct(new Product("161725", "招商中证白酒指数A", "FUND",
                "EQUITY", 4, "中证白酒指数", 1.00, 0.22, "侯昊", "2015-05-27",
                "被动指数型基金，跟踪中证白酒指数，持仓高度集中于白酒板块",
                "白酒",
                "贵州茅台、五粮液、泸州老窖、山西汾酒、洋河股份",
                -6.5, 35.6, 218.4, "mock"));
        addProduct(new Product("016788", "万家国证2000ETF联接A", "FUND",
                "EQUITY", 3, "国证2000指数", 0.50, 0.10, "杨坤", "2022-11-03",
                "被动指数型基金，跟踪国证2000指数，覆盖小盘成长风格",
                "电子、机械设备、医药生物、计算机、基础化工",
                "分散持有国证2000指数成分股",
                15.8, 22.3, 12.7, "mock"));
        addProduct(new Product("000216", "华安易富黄金ETF联接A", "FUND",
                "GOLD", 3, "国内黄金现货价格(SGE Au99.99)", 0.50, 0.10, "许之彦", "2013-08-22",
                "商品型基金，跟踪国内黄金现货价格，合同约定黄金资产投资比例不低于90%",
                "黄金（商品）",
                "上海金Au99.99现货合约",
                22.3, 9.1, 40.2, "mock"));
        addProduct(new Product("000307", "易方达黄金ETF联接A", "FUND",
                "GOLD", 3, "上海黄金交易所Au99.99现货实盘合约", 0.50, 0.10, "鲍杰", "2013-11-29",
                "商品型基金，跟踪上海金现货价格，为投资者提供黄金配置工具",
                "黄金（商品）",
                "上海金Au99.99现货合约",
                21.9, 9.6, 61.5, "mock"));
        addProduct(new Product("159830", "天弘上海金ETF", "FUND",
                "GOLD", 3, "上海黄金交易所上海金集中定价合约", 0.50, 0.10, "沙川", "2021-07-06",
                "黄金ETF，跟踪上海金基准价，交易所场内交易",
                "黄金（商品）",
                "上海金集中定价合约（SHAU）",
                22.0, 9.3, 30.8, "mock"));
        addProduct(new Product("159934", "易方达黄金ETF", "FUND",
                "GOLD", 3, "上海黄金交易所Au99.99现货实盘合约", 0.50, 0.10, "鲍杰", "2013-11-29",
                "黄金ETF，跟踪上海金现货价格，交易所场内交易",
                "黄金（商品）",
                "上海金Au99.99现货合约",
                22.1, 9.4, 90.5, "mock"));
        addProduct(new Product("008986", "广发上海金ETF联接A", "FUND",
                "GOLD", 3, "上海黄金交易所上海金集中定价合约", 0.50, 0.10, "霍华明", "2020-06-23",
                "商品型基金，通过投资广发上海金ETF间接跟踪上海金价格，黄金资产投资比例不低于90%",
                "黄金（商品）",
                "上海金集中定价合约（SHAU）、广发上海金ETF",
                22.4, 9.2, 18.6, "mock"));
        addProduct(new Product("008987", "广发上海金ETF联接C", "FUND",
                "GOLD", 3, "上海黄金交易所上海金集中定价合约", 0.50, 0.10, "霍华明", "2020-06-23",
                "商品型基金，C类份额免申购费、按日计提销售服务费，跟踪上海金价格",
                "黄金（商品）",
                "上海金集中定价合约（SHAU）、广发上海金ETF",
                21.8, 9.5, 12.4, "mock"));
        addProduct(new Product("518600", "广发上海金ETF", "FUND",
                "GOLD", 3, "上海黄金交易所上海金集中定价合约", 0.50, 0.10, "霍华明", "2020-04-29",
                "黄金ETF，场内交易，跟踪上海金集中定价合约，支持T+0回转交易",
                "黄金（商品）",
                "上海金集中定价合约（SHAU）",
                22.5, 9.0, 32.5, "mock"));
        addProduct(new Product("002963", "易方达黄金ETF联接C", "FUND",
                "GOLD", 3, "上海黄金交易所Au99.99现货实盘合约", 0.50, 0.10, "鲍杰", "2016-11-15",
                "商品型基金，C类份额免申购费，通过投资易方达黄金ETF跟踪上海金价格",
                "黄金（商品）",
                "上海金Au99.99现货合约、易方达黄金ETF",
                21.6, 9.7, 25.8, "mock"));
        addProduct(new Product("J15508", "苏银理财恒源封闭纯债218期（安心目标盈）", "WEALTH",
                "FIXED_INCOME", 2, null, null, null, null, "2025-06-30",
                "封闭式纯债理财产品，主投高等级信用债与利率债，业绩比较基准3.0%-3.5%",
                "高等级信用债、利率债",
                "债券组合（不适用个股）",
                3.2, 0.3, 15.6, "mock"));
        addProduct(new Product("NYADLDTCZQDB21", "农银理财农银安心·灵动21天同业存单及存款增强", "WEALTH",
                "CASH", 1, null, null, null, null, "2024-03-18",
                "现金管理类理财，主投同业存单、存款等高流动性资产，风险等级R1",
                "同业存单、银行存款",
                "同业存单组合（不适用个股）",
                2.1, 0.0, 203.5, "mock"));
        addProduct(new Product("NYJXLL26300", "农银理财农银匠心·灵珑2026年第300期理财产品（优享）", "WEALTH",
                "FIXED_INCOME", 2, null, null, null, null, "2025-09-15",
                "固收类净值型理财，主投债券与非标准化债权资产，业绩比较基准3.2%-3.8%",
                "债券、非标准化债权资产",
                "债券组合（不适用个股）",
                3.4, 0.4, 8.9, "mock"));
        addProduct(new Product("290001", "泰信天天收益货币市场基金A类", "FUND",
                "CASH", 1, null, 0.15, 0.05, "李俊江", "2013-03-01",
                "货币市场基金，主投短期国债、同业存单与银行存款，追求本金安全与流动性",
                "同业存单、短期国债、银行存款",
                "货币市场工具组合（不适用个股）",
                2.0, 0.0, 156.2, "mock"));
        addProduct(new Product("BWLH", "阳光人寿臻盈倍致B款终身寿险（分红型）", "INSURANCE",
                "INSURANCE", 2, null, null, null, null, "2023-05-16",
                "终身寿险（分红型），提供身故/全残保障，缴费方式含趸交与期交",
                null,
                null,
                2.5, 0.0, null, "mock"));
    }

    /**
     * 初始化 222 条持仓，数据来自《AI财富测试题1-v1205.xlsx》「客户数据」页，覆盖 19 位客户。
     *
     * <p>15 位 test-r{风险等级}-{序号} 客户各持有 12~16 条，另含 4 个边界客户（各 3 条），
     * 用于持仓盈亏、数据缺失与风险错配场景。市值为当前价值、成本为买入成本，单位均为元，
     * 二者差额即持仓盈亏。</p>
     */
    private void initHoldings() {
        // test-r1-01（12 条）
        addHolding("test-r1-01", "015823", "银华中证同业存单AAA指数7天持有期证券投资基金", "FUND", "FIXED_INCOME", 1, 302393.59, 328626.67);
        addHolding("test-r1-01", "9K92345A", "兴银理财日盈45号日开固收类理财产品", "WEALTH", "FIXED_INCOME", 1, 409367.51, 442756.42);
        addHolding("test-r1-01", "EW1760N", "光大理财阳光碧乐活83号", "WEALTH", "FIXED_INCOME", 1, 404983.98, 413246.48);
        addHolding("test-r1-01", "24012094", "华夏理财现金管理类理财产品94号", "WEALTH", "FIXED_INCOME", 1, 350967.15, 350038.88);
        addHolding("test-r1-01", "000604", "银华多利宝货币市场基金A类", "FUND", "CASH", 1, 332012.53, 345071.99);
        addHolding("test-r1-01", "004501", "嘉实现金添利货币市场基金", "FUND", "CASH", 1, 235165.97, 247775.06);
        addHolding("test-r1-01", "014429", "华富中证同业存单AAA指数7天持有期证券投资基金", "FUND", "FIXED_INCOME", 1, 246496.52, 229778.02);
        addHolding("test-r1-01", "015825", "国泰中证同业存单AAA指数7天持有期证券投资基金", "FUND", "FIXED_INCOME", 1, 232700.54, 209398.60);
        addHolding("test-r1-01", "AKSSFSH30", "农银理财“农银私行·农银时时付”30号开放式人民币理财产品",
                "WEALTH", "CASH", 1, 227302.20, 214302.16);
        addHolding("test-r1-01", "NYADLDTCZQDB21", "农银理财农银安心·灵动21天同业存单及存款增强理财产品（低波悦享）",
                "WEALTH", "CASH", 1, 244863.26, 221173.66);
        addHolding("test-r1-01", "050003", "博时现金收益证券投资基金A类", "FUND", "CASH", 1, 330418.22, 321027.28);
        addHolding("test-r1-01", "AKSSF68", "农银理财“农银时时付”68号开放式人民币理财产品", "WEALTH", "CASH", 1, 283328.54, 271347.32);

        // test-r1-02（14 条）
        addHolding("test-r1-02", "AKSSFSH30", "农银理财“农银私行·农银时时付”30号开放式人民币理财产品",
                "WEALTH", "CASH", 1, 205028.39, 191446.23);
        addHolding("test-r1-02", "24012094", "华夏理财现金管理类理财产品94号", "WEALTH", "FIXED_INCOME", 1, 144304.78, 151369.61);
        addHolding("test-r1-02", "9K92332A", "兴银理财日盈32号(1天最短持有期)日开固收类理财产品",
                "WEALTH", "FIXED_INCOME", 1, 195542.01, 176650.81);
        addHolding("test-r1-02", "000730", "博时现金宝货币市场基金A类", "FUND", "CASH", 1, 104035.91, 94786.92);
        addHolding("test-r1-02", "9K92345A", "兴银理财日盈45号日开固收类理财产品", "WEALTH", "FIXED_INCOME", 1, 170283.56, 156622.21);
        addHolding("test-r1-02", "AKSSF62", "农银理财“农银时时付”62号开放式人民币理财产品", "WEALTH", "CASH", 1, 163324.27, 169288.42);
        addHolding("test-r1-02", "070008", "嘉实货币市场基金A类", "FUND", "CASH", 1, 186817.54, 197422.54);
        addHolding("test-r1-02", "015862", "景顺长城中证同业存单AAA指数7天持有期证券投资基金",
                "FUND", "FIXED_INCOME", 1, 142506.53, 128523.40);
        addHolding("test-r1-02", "NYADLDTCZQDB60", "农银理财农银安心·灵动60天同业存单及存款增强理财产品（低波悦享）",
                "WEALTH", "CASH", 1, 190997.79, 181953.92);
        addHolding("test-r1-02", "015822", "易方达中证同业存单AAA指数7天持有期证券投资基金",
                "FUND", "FIXED_INCOME", 1, 264477.05, 237340.05);
        addHolding("test-r1-02", "001909", "创金合信货币市场基金A类", "FUND", "CASH", 1, 216665.98, 201868.09);
        addHolding("test-r1-02", "EW1760N", "光大理财阳光碧乐活83号", "WEALTH", "FIXED_INCOME", 1, 196488.99, 200871.56);
        addHolding("test-r1-02", "NYADTTLTCZQDB", "农银理财农银安心·天天利同业存单及存款增强理财产品（低波悦享）",
                "WEALTH", "CASH", 1, 110757.08, 105397.42);
        addHolding("test-r1-02", "014426", "惠升中证同业存单AAA指数7天持有期证券投资基金", "FUND", "FIXED_INCOME", 1, 108770.11, 108401.90);

        // test-r1-03（16 条）
        addHolding("test-r1-03", "014427", "富国中证同业存单AAA指数7天持有期证券投资基金A类",
                "FUND", "FIXED_INCOME", 1, 140480.28, 147762.96);
        addHolding("test-r1-03", "NYADLDTCZQDB7", "农银理财农银安心·灵动7天同业存单及存款增强理财产品（低波悦享）",
                "WEALTH", "CASH", 1, 185597.69, 208557.38);
        addHolding("test-r1-03", "482002", "工银瑞信货币市场基金A类", "FUND", "CASH", 1, 153301.25, 151865.84);
        addHolding("test-r1-03", "021849", "财通资管中证同业存单AAA指数7天持有期证券投资基金",
                "FUND", "FIXED_INCOME", 1, 102307.41, 103651.10);
        addHolding("test-r1-03", "24012094", "华夏理财现金管理类理财产品94号", "WEALTH", "FIXED_INCOME", 1, 105698.22, 98996.28);
        addHolding("test-r1-03", "015822", "易方达中证同业存单AAA指数7天持有期证券投资基金",
                "FUND", "FIXED_INCOME", 1, 155058.06, 148081.24);
        addHolding("test-r1-03", "000730", "博时现金宝货币市场基金A类", "FUND", "CASH", 1, 170737.40, 174390.42);
        addHolding("test-r1-03", "AKSSF59A", "农银理财“农银时时付”59号开放式人民币理财产品（乡村振兴惠农）",
                "WEALTH", "CASH", 1, 172017.69, 159565.44);
        addHolding("test-r1-03", "015823", "银华中证同业存单AAA指数7天持有期证券投资基金", "FUND", "FIXED_INCOME", 1, 217713.16, 237511.52);
        addHolding("test-r1-03", "EW1760N", "光大理财阳光碧乐活83号", "WEALTH", "FIXED_INCOME", 1, 96859.94, 93265.70);
        addHolding("test-r1-03", "290001", "泰信天天收益货币市场基金A类", "FUND", "CASH", 1, 108994.45, 123269.28);
        addHolding("test-r1-03", "9K92332A", "兴银理财日盈32号(1天最短持有期)日开固收类理财产品",
                "WEALTH", "FIXED_INCOME", 1, 170782.97, 153268.36);
        addHolding("test-r1-03", "AKSSFSH19", "农银理财“农银私行·农银时时付”19号开放式人民币理财产品",
                "WEALTH", "CASH", 1, 167414.17, 183891.35);
        addHolding("test-r1-03", "9K92345A", "兴银理财日盈45号日开固收类理财产品", "WEALTH", "FIXED_INCOME", 1, 147554.43, 151401.95);
        addHolding("test-r1-03", "004501", "嘉实现金添利货币市场基金", "FUND", "CASH", 1, 131354.14, 145818.82);
        addHolding("test-r1-03", "AKSSFSH29", "农银理财“农银私行·农银时时付”29号开放式人民币理财产品",
                "WEALTH", "CASH", 1, 174128.73, 164002.62);

        // test-r2-01（12 条）
        addHolding("test-r2-01", "FLJZQFZC012", "法巴农银理财珐琅金固收增强封闭式C012期（私行尊享）",
                "WEALTH", "FIXED_INCOME", 2, 511141.63, 506007.52);
        addHolding("test-r2-01", "NYJXLL26300", "农银理财农银匠心·灵珑2026年第300期理财产品（优享）",
                "WEALTH", "FIXED_INCOME", 2, 668294.25, 723484.52);
        addHolding("test-r2-01", "290001", "泰信天天收益货币市场基金A类", "FUND", "CASH", 1, 568857.43, 578795.50);
        addHolding("test-r2-01", "014430", "南方中证同业存单AAA指数7天持有期证券投资基金A类",
                "FUND", "FIXED_INCOME", 1, 571667.28, 636004.75);
        addHolding("test-r2-01", "000759", "平安财富宝货币市场基金A类", "FUND", "CASH", 1, 559409.23, 580532.61);
        addHolding("test-r2-01", "NYJQTTLDBYX", "农银理财农银进取·天天利理财产品（低波优享）", "WEALTH", "CASH", 2, 480336.18, 475352.30);
        addHolding("test-r2-01", "015862", "景顺长城中证同业存单AAA指数7天持有期证券投资基金",
                "FUND", "FIXED_INCOME", 1, 474807.57, 430260.08);
        addHolding("test-r2-01", "441000", "新华荣华世家终身寿险", "INSURANCE", "INSURANCE", 2, 303235.56, 287619.42);
        addHolding("test-r2-01", "2084", "农银人寿财富臻享终身寿险（分红型）", "INSURANCE", "INSURANCE", 2, 288206.28, 326949.09);
        addHolding("test-r2-01", "BWLH", "阳光人寿臻盈倍致B款终身寿险（分红型）", "INSURANCE", "INSURANCE", 2, 558755.36, 530219.71);
        addHolding("test-r2-01", "80456", "人保寿险花样年华终身寿险（A款）", "INSURANCE", "INSURANCE", 2, 329940.35, 319879.26);
        addHolding("test-r2-01", "NYJQTTLTCZQS", "农银理财“农银进取·天天利”同业存单及存款增强人民币理财产品（私行客户）",
                "WEALTH", "CASH", 2, 685348.88, 638649.64);

        // test-r2-02（14 条）
        addHolding("test-r2-02", "NYJXLLGSZQ77", "农银理财农银匠心·灵珑固收增强第77期理财产品（红利优选）",
                "WEALTH", "FIXED_INCOME", 2, 272083.77, 287444.14);
        addHolding("test-r2-02", "482002", "工银瑞信货币市场基金A类", "FUND", "CASH", 1, 298315.22, 291407.64);
        addHolding("test-r2-02", "NYJQTTLDBYX", "农银理财农银进取·天天利理财产品（低波优享）", "WEALTH", "CASH", 2, 217369.19, 197920.80);
        addHolding("test-r2-02", "4274", "太平至尊守护年金保险（分红型）", "INSURANCE", "INSURANCE", 2, 173417.19, 174833.64);
        addHolding("test-r2-02", "80497", "人保寿险锦绣人生终身寿险（分红型）（尊享版）", "INSURANCE", "INSURANCE", 2, 184288.03, 198906.33);
        addHolding("test-r2-02", "FLLGSFC005", "法巴农银理财珐琅蓝固定收益类封闭式C005期",
                "WEALTH", "FIXED_INCOME", 2, 252623.44, 238532.92);
        addHolding("test-r2-02", "SGD", "国寿鑫瑞金生终身寿险", "INSURANCE", "INSURANCE", 2, 352721.02, 365767.79);
        addHolding("test-r2-02", "NYJQTTLYX", "农银理财农银进取·天天利理财产品（优享）", "WEALTH", "CASH", 2, 293933.17, 317043.72);
        addHolding("test-r2-02", "015861", "嘉实中证同业存单AAA指数7天持有期证券投资基金C类",
                "FUND", "FIXED_INCOME", 1, 285756.92, 298807.75);
        addHolding("test-r2-02", "530002", "建信货币市场基金A类", "FUND", "CASH", 1, 250861.46, 258337.49);
        addHolding("test-r2-02", "014430", "南方中证同业存单AAA指数7天持有期证券投资基金A类",
                "FUND", "FIXED_INCOME", 1, 270164.04, 258281.11);
        addHolding("test-r2-02", "NYJXLL26300", "农银理财农银匠心·灵珑2026年第300期理财产品（优享）",
                "WEALTH", "FIXED_INCOME", 2, 284338.02, 281239.00);
        addHolding("test-r2-02", "1133", "农银人寿金穗福享C款终身寿险", "INSURANCE", "INSURANCE", 2, 225960.60, 211915.73);
        addHolding("test-r2-02", "NYADTTLHBYX", "农银理财农银安心·天天利理财产品（货币优选）", "WEALTH", "CASH", 2, 238167.94, 241634.61);

        // test-r2-03（16 条）
        addHolding("test-r2-03", "J15508", "苏银理财恒源封闭纯债218期（安心目标盈）", "WEALTH", "FIXED_INCOME", 2, 369575.78, 359571.17);
        addHolding("test-r2-03", "BWLH", "阳光人寿臻盈倍致B款终身寿险（分红型）", "INSURANCE", "INSURANCE", 2, 339977.51, 357504.13);
        addHolding("test-r2-03", "4264", "太平稳多多两全保险", "INSURANCE", "INSURANCE", 2, 252167.21, 284705.71);
        addHolding("test-r2-03", "070008", "嘉实货币市场基金A类", "FUND", "CASH", 1, 481233.50, 436041.05);
        addHolding("test-r2-03", "217004", "招商现金增值开放式证券投资基金A类", "FUND", "CASH", 1, 298042.89, 325035.78);
        addHolding("test-r2-03", "014429", "华富中证同业存单AAA指数7天持有期证券投资基金", "FUND", "FIXED_INCOME", 1, 268493.73, 268450.25);
        addHolding("test-r2-03", "SDX", "国寿臻享一生终身寿险（尊享版）", "INSURANCE", "INSURANCE", 2, 351766.88, 394527.22);
        addHolding("test-r2-03", "NYADTTLTCZQ1", "农银理财农银安心·天天利同业存单及存款增强理财产品（乡村振兴惠农）",
                "WEALTH", "CASH", 2, 359684.08, 334886.92);
        addHolding("test-r2-03", "000509", "广发钱袋子货币市场基金A类", "FUND", "CASH", 1, 380212.62, 431229.54);
        addHolding("test-r2-03", "NYJQTTLTCZQS", "农银理财“农银进取·天天利”同业存单及存款增强人民币理财产品（私行客户）",
                "WEALTH", "CASH", 2, 321717.42, 302330.73);
        addHolding("test-r2-03", "015822", "易方达中证同业存单AAA指数7天持有期证券投资基金",
                "FUND", "FIXED_INCOME", 1, 433236.07, 445806.67);
        addHolding("test-r2-03", "HHXFL261263", "恒丰理财恒惠新丰利第1263期", "WEALTH", "FIXED_INCOME", 2, 530646.31, 569811.69);
        addHolding("test-r2-03", "L12322", "大家佑享养老年金保险", "INSURANCE", "INSURANCE", 2, 352470.88, 318508.32);
        addHolding("test-r2-03", "L12290", "大家久盛终身寿险", "INSURANCE", "INSURANCE", 2, 239053.49, 250485.15);
        addHolding("test-r2-03", "FLJZQFC024", "法巴农银理财珐琅金固收增强封闭式C024期",
                "WEALTH", "FIXED_INCOME", 2, 564211.50, 550592.26);
        addHolding("test-r2-03", "NYADTTLHBYX", "农银理财农银安心·天天利理财产品（货币优选）", "WEALTH", "CASH", 2, 457510.14, 510251.15);

        // test-r3-01（12 条）
        addHolding("test-r3-01", "NYADTTLHBYX", "农银理财农银安心·天天利理财产品（货币优选）", "WEALTH", "CASH", 2, 573314.91, 591255.93);
        addHolding("test-r3-01", "000730", "博时现金宝货币市场基金A类", "FUND", "CASH", 1, 337402.71, 304203.51);
        addHolding("test-r3-01", "163406", "兴全合润混合型证券投资基金(LOF)A类", "FUND", "EQUITY", 3, 461788.76, 418213.47);
        addHolding("test-r3-01", "HHXFL261263", "恒丰理财恒惠新丰利第1263期", "WEALTH", "FIXED_INCOME", 2, 498683.80, 457016.10);
        addHolding("test-r3-01", "008987", "广发上海金交易型开放式证券投资基金联接基金C类", "FUND", "GOLD", 3, 520944.43, 558137.63);
        addHolding("test-r3-01", "FLJZQFC021", "法巴农银理财珐琅金固收增强封闭式C021期",
                "WEALTH", "FIXED_INCOME", 2, 593313.35, 616323.40);
        addHolding("test-r3-01", "016788", "万家国证2000交易型开放式指数证券投资基金发起式联接基金A类",
                "FUND", "EQUITY", 3, 352919.58, 326307.36);
        addHolding("test-r3-01", "008974", "长城稳健增利债券型证券投资基金C类", "FUND", "FIXED_INCOME", 2, 573994.47, 589066.58);
        addHolding("test-r3-01", "B010", "农银人寿金穗财富悦鑫保险产品计划", "INSURANCE", "INSURANCE", 2, 488015.95, 480135.25);
        addHolding("test-r3-01", "NYJQTTLTCZQS", "农银理财“农银进取·天天利”同业存单及存款增强人民币理财产品（私行客户）",
                "WEALTH", "CASH", 2, 416732.75, 372403.33);
        addHolding("test-r3-01", "518600", "广发上海金交易型开放式证券投资基金", "FUND", "GOLD", 3, 788630.06, 869535.70);
        addHolding("test-r3-01", "3649", "太平六六传家宝终身寿险", "INSURANCE", "INSURANCE", 2, 394259.22, 380059.01);

        // test-r3-02（14 条）
        addHolding("test-r3-02", "NYJXLLGSZQ110", "农银理财农银匠心·灵珑固收增强第110期理财产品（红利成长双享）",
                "WEALTH", "FIXED_INCOME", 2, 519622.06, 521398.47);
        addHolding("test-r3-02", "270010", "广发沪深300交易型开放式指数证券投资基金联接基金A类", "FUND", "EQUITY", 3, 556805.95, 543653.09);
        addHolding("test-r3-02", "018653", "万家国证2000指数增强型证券投资基金A类", "FUND", "EQUITY", 3, 457315.50, 462429.52);
        addHolding("test-r3-02", "NYADLL2605", "农银理财农银安心·灵珑2026年第5期理财产品（鑫享）",
                "WEALTH", "FIXED_INCOME", 2, 398513.07, 441726.17);
        addHolding("test-r3-02", "NYADTTLTCZQ1", "农银理财农银安心·天天利同业存单及存款增强理财产品（乡村振兴惠农）",
                "WEALTH", "CASH", 2, 341405.75, 363090.21);
        addHolding("test-r3-02", "73205", "人保寿险臻祥一生终身寿险", "INSURANCE", "INSURANCE", 2, 285128.78, 312422.50);
        addHolding("test-r3-02", "159830", "天弘上海金交易型开放式证券投资基金", "FUND", "GOLD", 3, 489499.50, 529884.33);
        addHolding("test-r3-02", "518600", "广发上海金交易型开放式证券投资基金", "FUND", "GOLD", 3, 378028.46, 340814.34);
        addHolding("test-r3-02", "BWLH", "阳光人寿臻盈倍致B款终身寿险（分红型）", "INSURANCE", "INSURANCE", 2, 289125.58, 264817.79);
        addHolding("test-r3-02", "000216", "华安易富黄金交易型开放式证券投资基金联接基金A类", "FUND", "GOLD", 3, 302702.91, 280021.61);
        addHolding("test-r3-02", "003003", "华夏现金增利证券投资基金A/E类", "FUND", "CASH", 1, 691993.00, 659146.34);
        addHolding("test-r3-02", "016789", "万家国证2000交易型开放式指数证券投资基金发起式联接基金C类",
                "FUND", "EQUITY", 3, 539302.18, 500232.73);
        addHolding("test-r3-02", "005602", "汇安中短债债券型证券投资基金C类", "FUND", "FIXED_INCOME", 2, 369123.01, 371662.63);
        addHolding("test-r3-02", "NYJQTTLTCZQDBYX", "农银理财农银进取·天天利同业存单及存款增强理财产品（低波悦享）",
                "WEALTH", "CASH", 2, 381434.24, 398147.74);

        // test-r3-03（16 条）
        addHolding("test-r3-03", "070008", "嘉实货币市场基金A类", "FUND", "CASH", 1, 644565.12, 587234.48);
        addHolding("test-r3-03", "007415", "南方致远混合型证券投资基金A类", "FUND", "FIXED_INCOME", 2, 484983.11, 530075.45);
        addHolding("test-r3-03", "000307", "易方达黄金交易型开放式证券投资基金联接基金A类", "FUND", "GOLD", 3, 612056.42, 659099.21);
        addHolding("test-r3-03", "022894", "景顺长城中证A500交易型开放式指数证券投资基金联接基金Y类", "FUND", "EQUITY", 3, 500802.26, 514146.02);
        addHolding("test-r3-03", "NYJQTTLGSZQ", "农银理财“农银进取·天天利”固收增强人民币理财产品", "WEALTH", "CASH", 2, 467431.28, 472499.72);
        addHolding("test-r3-03", "BWLH", "阳光人寿臻盈倍致B款终身寿险（分红型）", "INSURANCE", "INSURANCE", 2, 614164.37, 624138.88);
        addHolding("test-r3-03", "020753", "华夏中证智选300成长创新策略交易型开放式指数证券投资基金发起式联接基金A类",
                "FUND", "EQUITY", 3, 496906.66, 535532.68);
        addHolding("test-r3-03", "161118", "易方达中小企业100指数证券投资基金(LOF)A类", "FUND", "EQUITY", 3, 586673.70, 639013.42);
        addHolding("test-r3-03", "NYADLL2605", "农银理财农银安心·灵珑2026年第5期理财产品（鑫享）",
                "WEALTH", "FIXED_INCOME", 2, 625603.43, 604824.84);
        addHolding("test-r3-03", "L12322", "大家佑享养老年金保险", "INSURANCE", "INSURANCE", 2, 499349.12, 487331.56);
        addHolding("test-r3-03", "B010", "农银人寿金穗财富悦鑫保险产品计划", "INSURANCE", "INSURANCE", 2, 344758.37, 316035.67);
        addHolding("test-r3-03", "FLLGSFC005", "法巴农银理财珐琅蓝固定收益类封闭式C005期",
                "WEALTH", "FIXED_INCOME", 2, 648182.50, 653902.34);
        addHolding("test-r3-03", "000216", "华安易富黄金交易型开放式证券投资基金联接基金A类", "FUND", "GOLD", 3, 672984.31, 652764.06);
        addHolding("test-r3-03", "530002", "建信货币市场基金A类", "FUND", "CASH", 1, 520641.75, 497515.77);
        addHolding("test-r3-03", "159830", "天弘上海金交易型开放式证券投资基金", "FUND", "GOLD", 3, 616568.87, 590338.19);
        addHolding("test-r3-03", "NYJQTTLDBYX", "农银理财农银进取·天天利理财产品（低波优享）", "WEALTH", "CASH", 2, 664328.73, 593468.91);

        // test-r4-01（12 条）
        addHolding("test-r4-01", "000397", "汇添富全额宝货币市场基金A类", "FUND", "CASH", 1, 1222143.22, 1183851.64);
        addHolding("test-r4-01", "HHXFL261263", "恒丰理财恒惠新丰利第1263期", "WEALTH", "FIXED_INCOME", 2, 1342371.52, 1305354.10);
        addHolding("test-r4-01", "008887", "华夏国证半导体芯片交易型开放式指数证券投资基金发起式联接基金A类",
                "FUND", "EQUITY", 4, 1083701.15, 1228081.24);
        addHolding("test-r4-01", "73205", "人保寿险臻祥一生终身寿险", "INSURANCE", "INSURANCE", 2, 672083.77, 737337.62);
        addHolding("test-r4-01", "012414", "招商中证白酒指数证券投资基金(LOF)C类", "FUND", "EQUITY", 4, 962048.45, 1019536.43);
        addHolding("test-r4-01", "4264", "太平稳多多两全保险", "INSURANCE", "INSURANCE", 2, 567870.97, 530199.14);
        addHolding("test-r4-01", "000216", "华安易富黄金交易型开放式证券投资基金联接基金A类", "FUND", "GOLD", 3, 995963.60, 1045400.93);
        addHolding("test-r4-01", "NYADTTL1", "农银理财“农银安心·天天利”人民币理财产品", "WEALTH", "CASH", 2, 707678.10, 672525.40);
        addHolding("test-r4-01", "NYJXTTLPXYX", "农银理财农银匠心·天天利ESG主题理财产品（票息优选）",
                "WEALTH", "CASH", 2, 1156703.07, 1162578.52);
        addHolding("test-r4-01", "159934", "易方达黄金交易型开放式证券投资基金", "FUND", "GOLD", 3, 812509.90, 749900.37);
        addHolding("test-r4-01", "000346", "建信安心回报6个月定期开放债券型证券投资基金A类",
                "FUND", "FIXED_INCOME", 2, 1069983.24, 1158271.83);
        addHolding("test-r4-01", "NYJXLL26300", "农银理财农银匠心·灵珑2026年第300期理财产品（优享）",
                "WEALTH", "FIXED_INCOME", 2, 1406943.03, 1502999.07);

        // test-r4-02（14 条）
        addHolding("test-r4-02", "008987", "广发上海金交易型开放式证券投资基金联接基金C类", "FUND", "GOLD", 3, 779157.21, 790468.83);
        addHolding("test-r4-02", "4264", "太平稳多多两全保险", "INSURANCE", "INSURANCE", 2, 396275.39, 436801.20);
        addHolding("test-r4-02", "NYADESG3602", "农银理财“农银安心·每年开放”（ESG主题）第2期人民币理财产品",
                "WEALTH", "FIXED_INCOME", 2, 792494.04, 821518.94);
        addHolding("test-r4-02", "NYJQTTLDBYX", "农银理财农银进取·天天利理财产品（低波优享）", "WEALTH", "CASH", 2, 682518.53, 705576.45);
        addHolding("test-r4-02", "NYJQTTLGSZQ", "农银理财“农银进取·天天利”固收增强人民币理财产品", "WEALTH", "CASH", 2, 701330.51, 675465.21);
        addHolding("test-r4-02", "000730", "博时现金宝货币市场基金A类", "FUND", "CASH", 1, 689161.66, 750395.16);
        addHolding("test-r4-02", "005827", "易方达蓝筹精选混合型证券投资基金A类", "FUND", "EQUITY", 4, 851876.66, 938221.84);
        addHolding("test-r4-02", "003095", "中欧医疗健康混合型证券投资基金A类", "FUND", "EQUITY", 4, 521579.11, 500233.47);
        addHolding("test-r4-02", "002963", "易方达黄金交易型开放式证券投资基金联接基金C类", "FUND", "GOLD", 3, 447811.60, 453040.49);
        addHolding("test-r4-02", "020002", "国泰金龙债券证券投资基金A类", "FUND", "FIXED_INCOME", 2, 773295.39, 718599.57);
        addHolding("test-r4-02", "NYJXLLGSZQ110", "农银理财农银匠心·灵珑固收增强第110期理财产品（红利成长双享）",
                "WEALTH", "FIXED_INCOME", 2, 717048.96, 758757.10);
        addHolding("test-r4-02", "002244", "景顺长城低碳科技主题灵活配置混合型证券投资基金", "FUND", "EQUITY", 4, 364207.42, 385294.46);
        addHolding("test-r4-02", "SDX", "国寿臻享一生终身寿险（尊享版）", "INSURANCE", "INSURANCE", 2, 788855.57, 706978.44);
        addHolding("test-r4-02", "008986", "广发上海金交易型开放式证券投资基金联接基金A类", "FUND", "GOLD", 3, 494387.93, 452704.89);

        // test-r4-03（16 条）
        addHolding("test-r4-03", "003295", "南方安裕混合型证券投资基金A类", "FUND", "FIXED_INCOME", 2, 276968.64, 304564.68);
        addHolding("test-r4-03", "000307", "易方达黄金交易型开放式证券投资基金联接基金A类", "FUND", "GOLD", 3, 264690.14, 281948.46);
        addHolding("test-r4-03", "159830", "天弘上海金交易型开放式证券投资基金", "FUND", "GOLD", 3, 226193.10, 256272.33);
        addHolding("test-r4-03", "2084", "农银人寿财富臻享终身寿险（分红型）", "INSURANCE", "INSURANCE", 2, 411684.86, 375021.27);
        addHolding("test-r4-03", "NYJXTTLDBYX", "农银理财农银匠心·天天利理财产品（低波优享）", "WEALTH", "CASH", 2, 375552.32, 368370.85);
        addHolding("test-r4-03", "005827", "易方达蓝筹精选混合型证券投资基金A类", "FUND", "EQUITY", 4, 281459.41, 256146.02);
        addHolding("test-r4-03", "00G14000", "新华保险福盛世家添翼版终身寿险", "INSURANCE", "INSURANCE", 2, 321390.48, 334108.05);
        addHolding("test-r4-03", "NYJXLLGSZQ110", "农银理财农银匠心·灵珑固收增强第110期理财产品（红利成长双享）",
                "WEALTH", "FIXED_INCOME", 2, 225354.63, 208139.41);
        addHolding("test-r4-03", "720001", "财通价值动量混合型证券投资基金A类", "FUND", "EQUITY", 4, 550348.60, 594919.69);
        addHolding("test-r4-03", "73205", "人保寿险臻祥一生终身寿险", "INSURANCE", "INSURANCE", 2, 364289.89, 383447.98);
        addHolding("test-r4-03", "012414", "招商中证白酒指数证券投资基金(LOF)C类", "FUND", "EQUITY", 4, 390806.50, 398614.97);
        addHolding("test-r4-03", "008986", "广发上海金交易型开放式证券投资基金联接基金A类", "FUND", "GOLD", 3, 544154.21, 489986.29);
        addHolding("test-r4-03", "FLJZQFC024", "法巴农银理财珐琅金固收增强封闭式C024期",
                "WEALTH", "FIXED_INCOME", 2, 381081.40, 343465.11);
        addHolding("test-r4-03", "NYJQTTLTCZQDBYX", "农银理财农银进取·天天利同业存单及存款增强理财产品（低波悦享）",
                "WEALTH", "CASH", 2, 292546.30, 322505.39);
        addHolding("test-r4-03", "000198", "天弘余额宝货币市场基金", "FUND", "CASH", 1, 559048.40, 528376.30);
        addHolding("test-r4-03", "340005", "兴全货币市场证券投资基金A类", "FUND", "CASH", 1, 534431.13, 526193.79);

        // test-r5-01（12 条）
        addHolding("test-r5-01", "159830", "天弘上海金交易型开放式证券投资基金", "FUND", "GOLD", 3, 300046.23, 310188.70);
        addHolding("test-r5-01", "NYJQTTLYX", "农银理财农银进取·天天利理财产品（优享）", "WEALTH", "CASH", 2, 250635.07, 257589.27);
        addHolding("test-r5-01", "NYADLL2605", "农银理财农银安心·灵珑2026年第5期理财产品（鑫享）",
                "WEALTH", "FIXED_INCOME", 2, 118081.22, 127070.75);
        addHolding("test-r5-01", "003095", "中欧医疗健康混合型证券投资基金A类", "FUND", "EQUITY", 4, 121877.95, 119078.74);
        addHolding("test-r5-01", "000217", "华安易富黄金交易型开放式证券投资基金联接基金C类", "FUND", "GOLD", 3, 146686.79, 140616.90);
        addHolding("test-r5-01", "000604", "银华多利宝货币市场基金A类", "FUND", "CASH", 1, 308868.08, 346473.19);
        addHolding("test-r5-01", "80456", "人保寿险花样年华终身寿险（A款）", "INSURANCE", "INSURANCE", 2, 123852.61, 133432.63);
        addHolding("test-r5-01", "NYJXGSZQ7201", "农银理财“农银匠心·两年开放”固收增强第1期人民币理财产品",
                "WEALTH", "FIXED_INCOME", 2, 225943.51, 252871.55);
        addHolding("test-r5-01", "4264", "太平稳多多两全保险", "INSURANCE", "INSURANCE", 2, 190092.09, 213669.70);
        addHolding("test-r5-01", "NYJQTTLTCZQS", "农银理财“农银进取·天天利”同业存单及存款增强人民币理财产品（私行客户）",
                "WEALTH", "CASH", 2, 240019.15, 257124.17);
        addHolding("test-r5-01", "161725", "招商中证白酒指数证券投资基金(LOF)A类", "FUND", "EQUITY", 4, 234945.44, 228902.04);
        addHolding("test-r5-01", "008974", "长城稳健增利债券型证券投资基金C类", "FUND", "FIXED_INCOME", 2, 138951.84, 155544.04);

        // test-r5-02（14 条）
        addHolding("test-r5-02", "159830", "天弘上海金交易型开放式证券投资基金", "FUND", "GOLD", 3, 133024.43, 136378.13);
        addHolding("test-r5-02", "000346", "建信安心回报6个月定期开放债券型证券投资基金A类", "FUND", "FIXED_INCOME", 2, 217196.10, 232039.06);
        addHolding("test-r5-02", "FLJZQFZC012", "法巴农银理财珐琅金固收增强封闭式C012期（私行尊享）",
                "WEALTH", "FIXED_INCOME", 2, 236788.97, 254003.11);
        addHolding("test-r5-02", "SDX", "国寿臻享一生终身寿险（尊享版）", "INSURANCE", "INSURANCE", 2, 165742.99, 170601.11);
        addHolding("test-r5-02", "012414", "招商中证白酒指数证券投资基金(LOF)C类", "FUND", "EQUITY", 4, 199524.67, 223008.95);
        addHolding("test-r5-02", "720001", "财通价值动量混合型证券投资基金A类", "FUND", "EQUITY", 4, 227558.18, 222332.65);
        addHolding("test-r5-02", "021328", "富国中证细分机械设备产业主题交易型开放式指数证券投资基金发起式联接基金C类",
                "FUND", "EQUITY", 4, 164305.53, 158912.90);
        addHolding("test-r5-02", "159934", "易方达黄金交易型开放式证券投资基金", "FUND", "GOLD", 3, 223436.84, 230379.00);
        addHolding("test-r5-02", "008986", "广发上海金交易型开放式证券投资基金联接基金A类", "FUND", "GOLD", 3, 215066.66, 193517.50);
        addHolding("test-r5-02", "NYJXTTLPXYX", "农银理财农银匠心·天天利ESG主题理财产品（票息优选）",
                "WEALTH", "CASH", 2, 118950.35, 134604.26);
        addHolding("test-r5-02", "NYJQTTLTCZQS", "农银理财“农银进取·天天利”同业存单及存款增强人民币理财产品（私行客户）",
                "WEALTH", "CASH", 2, 169653.23, 158719.19);
        addHolding("test-r5-02", "000759", "平安财富宝货币市场基金A类", "FUND", "CASH", 1, 97432.90, 96866.10);
        addHolding("test-r5-02", "B010", "农银人寿金穗财富悦鑫保险产品计划", "INSURANCE", "INSURANCE", 2, 113540.40, 128842.63);
        addHolding("test-r5-02", "FLLGSFC005", "法巴农银理财珐琅蓝固定收益类封闭式C005期",
                "WEALTH", "FIXED_INCOME", 2, 117778.75, 122847.39);

        // test-r5-03（16 条）
        addHolding("test-r5-03", "008987", "广发上海金交易型开放式证券投资基金联接基金C类", "FUND", "GOLD", 3, 769379.59, 799303.85);
        addHolding("test-r5-03", "80233", "人保寿险臻悦一生终身寿险（A款）", "INSURANCE", "INSURANCE", 2, 797049.15, 735942.43);
        addHolding("test-r5-03", "002244", "景顺长城低碳科技主题灵活配置混合型证券投资基金", "FUND", "EQUITY", 4, 670835.38, 686811.38);
        addHolding("test-r5-03", "J15508", "苏银理财恒源封闭纯债218期（安心目标盈）", "WEALTH", "FIXED_INCOME", 2, 797442.61, 841189.34);
        addHolding("test-r5-03", "2081", "平安御享年年终身寿险", "INSURANCE", "INSURANCE", 2, 927311.74, 841220.88);
        addHolding("test-r5-03", "021327", "富国中证细分机械设备产业主题交易型开放式指数证券投资基金发起式联接基金A类",
                "FUND", "EQUITY", 4, 810452.77, 906869.42);
        addHolding("test-r5-03", "L12322", "大家佑享养老年金保险", "INSURANCE", "INSURANCE", 2, 859538.78, 852288.41);
        addHolding("test-r5-03", "NYJXLLGSZQ110", "农银理财农银匠心·灵珑固收增强第110期理财产品（红利成长双享）",
                "WEALTH", "FIXED_INCOME", 2, 1034185.27, 943777.83);
        addHolding("test-r5-03", "202301", "南方现金增利基金A类", "FUND", "CASH", 1, 672353.67, 673204.80);
        addHolding("test-r5-03", "000759", "平安财富宝货币市场基金A类", "FUND", "CASH", 1, 702608.58, 700789.25);
        addHolding("test-r5-03", "008888", "华夏国证半导体芯片交易型开放式指数证券投资基金发起式联接基金C类",
                "FUND", "EQUITY", 4, 541447.79, 508396.09);
        addHolding("test-r5-03", "NYJQTTLTCZQDBYX", "农银理财农银进取·天天利同业存单及存款增强理财产品（低波悦享）",
                "WEALTH", "CASH", 2, 614879.58, 596272.88);
        addHolding("test-r5-03", "002963", "易方达黄金交易型开放式证券投资基金联接基金C类", "FUND", "GOLD", 3, 479743.10, 519690.13);
        addHolding("test-r5-03", "NYADTTLTCZQ1", "农银理财农银安心·天天利同业存单及存款增强理财产品（乡村振兴惠农）",
                "WEALTH", "CASH", 2, 581535.11, 560655.36);
        addHolding("test-r5-03", "159934", "易方达黄金交易型开放式证券投资基金", "FUND", "GOLD", 3, 893665.19, 814667.51);
        addHolding("test-r5-03", "006586", "南方安裕混合型证券投资基金C类", "FUND", "FIXED_INCOME", 2, 847571.70, 784631.71);

        // edge-missing-cost（3 条）
        addHolding("edge-missing-cost", "AKSSFSH30", "农银理财“农银私行·农银时时付”30号开放式人民币理财产品",
                "WEALTH", "CASH", 1, 90000.00, 60000.00);
        addHolding("edge-missing-cost", "AKSSF67", "农银理财“农银时时付”67号开放式人民币理财产品", "WEALTH", "CASH", 1, 90000.00, 70000.00);
        addHolding("edge-missing-cost", "NYJQTTLYX", "农银理财农银进取·天天利理财产品（优享）", "WEALTH", "CASH", 2, 90000.00, 80000.00);

        // edge-missing-rating（3 条）
        addHolding("edge-missing-rating", "AKSSFSH30", "农银理财“农银私行·农银时时付”30号开放式人民币理财产品",
                "WEALTH", "CASH", null, 90000.00, 84600.00);
        addHolding("edge-missing-rating", "AKSSF67", "农银理财“农银时时付”67号开放式人民币理财产品",
                "WEALTH", "CASH", 1, 180000.00, 194400.00);
        addHolding("edge-missing-rating", "NYJQTTLYX", "农银理财农银进取·天天利理财产品（优享）",
                "WEALTH", "CASH", 2, 270000.00, 270000.00);

        // edge-missing-value（3 条）
        addHolding("edge-missing-value", "AKSSFSH30", "农银理财“农银私行·农银时时付”30号开放式人民币理财产品",
                "WEALTH", "CASH", 1, 90000.00, 84600.00);
        addHolding("edge-missing-value", "AKSSF67", "农银理财“农银时时付”67号开放式人民币理财产品",
                "WEALTH", "CASH", 1, 90000.00, 194400.00);
        addHolding("edge-missing-value", "NYJQTTLYX", "农银理财农银进取·天天利理财产品（优享）",
                "WEALTH", "CASH", 2, 270000.00, 270000.00);

        // edge-risk-mismatch（3 条）
        addHolding("edge-risk-mismatch", "501018", "南方原油证券投资基金A类", "FUND", "EQUITY", 5, 700000.00, 805000.00);
        addHolding("edge-risk-mismatch", "AKSSF67", "农银理财“农银时时付”67号开放式人民币理财产品",
                "WEALTH", "CASH", 1, 180000.00, 194400.00);
        addHolding("edge-risk-mismatch", "NYJQTTLYX", "农银理财农银进取·天天利理财产品（优享）",
                "WEALTH", "CASH", 2, 270000.00, 270000.00);
    }

    /**
     * 初始化 7 条指数/黄金行情快照，覆盖沪深300、上证、创业板、中证500、白酒、半导体与上海金，
     * 供行情查询与投研问答使用。
     */
    private void initIndexQuotes() {
        addQuote("000300", "沪深300指数", 4012.35, 0.62);
        addQuote("000001", "上证指数", 3356.18, 0.41);
        addQuote("399006", "创业板指", 2188.47, -0.35);
        addQuote("399905", "中证500指数", 6123.90, 0.18);
        addQuote("399975", "中证白酒指数", 13520.66, -1.12);
        addQuote("980017", "国证半导体芯片指数", 8821.54, 1.35);
        addQuote("AU9999", "上海金Au99.99", 687.25, 0.88);
    }

    /**
     * 注册一条行情快照，键为标的代码；行情时点固定为 2026-12-05 15:00，模拟收盘数据。
     *
     * @param code 标的代码
     * @param name 标的名称
     * @param price 最新点位或价格
     * @param changePct 涨跌幅（%）
     */
    private void addQuote(String code, String name, double price, double changePct) {
        indexQuotes.put(code, new IndexQuote(code, name, price, changePct, "2026-12-05 15:00", "mock行情"));
    }

    /**
     * 初始化 7 条 mock 资讯（N001~N007），覆盖黄金、半导体、债券、权益、白酒、保险与资本市场政策，
     * 供关键词检索与资讯引用场景使用。
     */
    private void initNews() {
        addNews("N001", "https://example.com/news/gold-20261205",
                "避险情绪升温，国际金价创阶段新高", "受地缘局势与降息预期影响，国际金价震荡上行，国内上海金Au99.99同步走强，黄金类基金关注度提升。", "黄金", "2026-12-05", "mock资讯");
        addNews("N002", "https://example.com/news/semi-20261204",
                "半导体设备国产化加速，板块景气度回升", "国内半导体设备厂商订单持续增长，国证半导体芯片指数成分股盈利预期上修，芯片主题基金获得资金流入。", "半导体", "2026-12-04", "mock资讯");
        addNews("N003", "https://example.com/news/bond-20261203",
                "资金面维持宽松，短久期信用债表现稳健", "央行公开市场操作呵护流动性，同业存单利率小幅下行，现金管理类理财与纯债产品收益表现平稳。", "债券", "2026-12-03", "mock资讯");
        addNews("N004", "https://example.com/news/a-share-20261202",
                "A股震荡分化，沪深300估值处于历史中低位", "主要宽基指数窄幅波动，市场成交额维持在万亿元上方，机构普遍认为权益资产具备中长期配置价值。", "权益", "2026-12-02", "mock资讯");
        addNews("N005", "https://example.com/news/baijiu-20261201",
                "白酒板块回调，行业库存周期仍待出清", "中证白酒指数近期表现偏弱，终端动销承压，机构提示白酒板块短期存在估值与业绩双重压力。", "白酒", "2026-12-01", "mock资讯");
        addNews("N006", "https://example.com/news/insurance-20261130",
                "分红险新规落地，保险产品长期价值凸显", "监管引导分红险规范发展，分红型终身寿险等长期保障型产品关注度上升，适合追求稳健与长期持有的投资者。", "保险", "2026-11-30", "mock资讯");
        addNews("N007", "https://example.com/news/capital-market-20261206",
                "国常会部署深化资本市场改革，强化「国家队」稳市作用",
                "国务院常务会议研究深化资本市场改革，提出强化中长期资金入市机制、发挥「国家队」平准稳市作用、提升上市公司质量、完善投资者保护等举措。"
                        + "主要信号包括：一是资本市场枢纽功能定位进一步强化；二是保险、社保、年金等中长期资金入市渠道拓宽；"
                        + "三是稳市机制趋于常态化、制度化；四是并购重组与分红回购获得政策支持，利好券商与高股息蓝筹。",
                "政策", "2026-12-06", "mock资讯");
    }

    /**
     * 注册一条资讯，按插入顺序追加；检索在 searchNews 中完成。
     *
     * @param seq 资讯序号
     * @param url 来源链接
     * @param title 标题
     * @param content 正文摘要
     * @param category 资讯类别
     * @param date 发布日期（yyyy-MM-dd）
     * @param source 来源标注
     */
    private void addNews(String seq, String url, String title, String content,
            String category, String date, String source) {
        newsList.add(new News(seq, url, title, content, category, date, source));
    }

    /**
     * 以产品代码为键注册产品档案；代码重复会覆盖，mock 数据需保证代码唯一。
     *
     * @param p 产品档案
     */
    private void addProduct(Product p) {
        productsByCode.put(p.code(), p);
    }

    /**
     * 按客户ID归集持仓，同一客户的多条持仓追加进同一列表。
     *
     * @param userId 客户ID
     * @param code 产品代码
     * @param name 产品名称
     * @param type 产品类型
     * @param assetClass 资产大类
     * @param riskLevel 风险等级
     * @param marketValue 持仓市值（元）
     * @param cost 持仓成本（元）
     */
    private void addHolding(String userId, String code, String name, String type, String assetClass,
            Integer riskLevel, double marketValue, double cost) {
        holdingsByUser.computeIfAbsent(userId, k -> new ArrayList<>())
                .add(new Holding(userId, code, name, type, assetClass, riskLevel, marketValue, cost));
    }
}
