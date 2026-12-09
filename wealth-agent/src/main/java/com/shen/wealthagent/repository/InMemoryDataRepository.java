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
 * <p>数据规模：18 个产品（14 只基金、3 只理财、1 只保险）、19 位客户（覆盖 R1~R5）、
 * 8 条持仓、7 条指数/黄金行情、7 条资讯、6 篇研报，以及 14 只基金各 365 天的净值序列。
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
     * 初始化 8 条持仓，覆盖 3 位客户：test-r4-02 与 test-r3-01 用于黄金持仓及盈亏评测，
     * test-r2-01 用于多资产类别持仓查询示例。
     *
     * <p>市值为当前价值、成本为买入成本，单位均为元，二者差额即持仓盈亏。</p>
     */
    private void initHoldings() {
        // 第10题验证：test-r4-02 黄金类持仓（整体市值 > 成本，盈利）
        addHolding("test-r4-02", "008987", "广发上海金交易型开放式证券投资基金联接基金C类", "FUND", "GOLD", 3, 779157.21, 790468.83);
        addHolding("test-r4-02", "002963", "易方达黄金交易型开放式证券投资基金联接基金C类", "FUND", "GOLD", 3, 447811.60, 453040.49);
        addHolding("test-r4-02", "008986", "广发上海金交易型开放式证券投资基金联接基金A类", "FUND", "GOLD", 3, 494387.93, 452704.89);

        // 第11题验证：test-r3-01 持有广发上海金ETF
        addHolding("test-r3-01", "008987", "广发上海金交易型开放式证券投资基金联接基金C类", "FUND", "GOLD", 3, 520944.43, 558137.63);
        addHolding("test-r3-01", "518600", "广发上海金交易型开放式证券投资基金", "FUND", "GOLD", 3, 788630.06, 869535.70);

        // 客户持仓查询示例：test-r2-01（理财/货基/保险混合）
        addHolding("test-r2-01", "NYJXLL26300", "农银理财农银匠心·灵珑2026年第300期理财产品（优享）", "WEALTH", "FIXED_INCOME", 2, 668294.25, 723484.52);
        addHolding("test-r2-01", "290001", "泰信天天收益货币市场基金A类", "FUND", "CASH", 1, 568857.43, 578795.50);
        addHolding("test-r2-01", "BWLH", "阳光人寿臻盈倍致B款终身寿险（分红型）", "INSURANCE", "INSURANCE", 2, 558755.36, 530219.71);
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
