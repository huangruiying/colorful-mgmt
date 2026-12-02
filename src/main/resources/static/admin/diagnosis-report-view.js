"use strict";
/**
 * 诊断报告各页签的渲染：把报告汇总画成页面元素，系统页面与导出网页共用，保证两边内容一致。
 * <p>需要模型筛选或查看入口的函数，第一个参数都是 context：modelFilter 为当前筛选的模型 ID（空字符串为全部模型），
 * entries 决定「看证据」「看回答」入口的样子（页面上是按钮，导出网页里是打开弹窗的链接），trend 为 ⓪ 诊断大盘的趋势点，见 renderTab。</p>
 * <p>页签内的子页签（⓪ 的趋势指标、⑦ 的地域）是带 data-subtab 的链接，渲染时不绑定事件：页面用 selectSubtab 切换，导出网页由导出脚本切换。
 * 子页签可以套在另一组子页签里，切换只影响自己那一组。</p>
 * <p>大盘上的「看明细」是带 data-report-jump 的链接（jumpLink），同样不绑定事件：页面和导出网页各自处理，切到目标页签并滚到带同名 data-section 的那一段。</p>
 * <p>⓪ 诊断大盘的折线图、环形图和小折线用页面内 SVG 直接画：项目没有图表库，导出网页也要能脱网打开。
 * 图上的颜色和字号不写在这里：网格、坐标、环和线按类名由 diagnosis-reports.css 定，各条线的颜色引用 styles.css 的设计变量。</p>
 * <p>报告抬头（buildReportHeader）里的时间用 shared/format.js 的 AdminFormat.dateTime 格式化，出具方取 shared/navigation.js 的 AdminNavigation.brandName，
 * 建元素用 shared/dom.js 的 AdminDom.element，页面须先加载这三个脚本。</p>
 * <p>指标的解释不常驻在页面上：区块标题和大盘卡片名称旁有小问号（helpBubble），点开才显示；每个指标只写一句，全报告共用（metricHelps）。
 * 某份报告特有的情况（比如有几条没计入）仍直接显示。</p>
 * <p>只渲染、不发请求，也不读写页面上的其他元素。报告汇总由后端 domain/service/diagnosis/report 下的各生成类产出，
 * 各页签渲染函数注明了数据来源，字段含义以后端为准。</p>
 */
(() => {
    const statusLabels = Object.freeze({PENDING:"待生成", RUNNING:"生成中", PAUSED:"已暂停", SUCCEEDED:"已完成", FAILED:"失败"});
    // 报告的两段：先判定每条回答，再生成报告内容；与后端 DiagnosisReportStage 一致
    const stageLabels = Object.freeze({JUDGE:"判定每条回答", CONTENT:"生成报告内容"});
    const strengthLabels = {FIRST_CHOICE:"首推", STRONG:"强推", PARALLEL:"并列", PASSING:"顺带一提", WITH_RESERVATION:"附带缺点", NOT_RECOMMENDED:"不推荐"};
    const intentLabels = {RECOMMENDATION:"推荐选择", PROBLEM_SOLVING:"解决问题", COMPARISON:"对比", PURCHASE:"购买决策", TECHNICAL:"技术细节", AWARENESS:"了解认知"};
    const sourceTypeLabels = {OWNED:"官网", PUBLISHED:"我方发布", THIRD_PARTY_TARGET:"提到目标的第三方", COMPETITOR:"提到竞品", OTHER:"其他"};
    const categoryLabels = {FILL_CONTENT_GAP:"补内容空缺", IMPROVE_CONTENT:"完善已有内容", ADD_EVIDENCE:"增加可信证据",
        CORRECT_INFORMATION:"纠正和统一信息", IMPROVE_ACCESS:"改善公开访问与检索", ADD_THIRD_PARTY:"补充第三方覆盖"};
    const evidenceStatusLabels = {ANSWER_STATED:"回答明确表达", INFERRED:"待验证推测"};
    const portrayalLabels = {POSITIVE:"正向", NEUTRAL:"中性", NEGATIVE:"负向", INSUFFICIENT:"证据不足"};
    // ⑦ 一条回答凭目标的推荐强度计为正面或负面时的说法；凭点名题情感计入的另行拼写
    const attitudeReasonLabels = {FIRST_CHOICE:"被首推", STRONG:"被强推", NOT_RECOMMENDED:"明确不推荐"};
    // 指标的一句话解释，全报告共用一份：同一个指标在哪个页签点开小问号都是同一句话，大盘卡片的名称也取自这里。
    // 措辞对照后端 content/summary 下各汇总类的实际算法写，改算法或加指标时一起改这里。
    // 说法约定：“你”指报告分析的目标；“没点名的问题”即非品牌问题（只问品类或场景）；“直接问你的问题”即点名问题（问题里出现了目标名称）。
    const metricHelps = Object.freeze({
        judgedAnswers:["判定回答", "这个模型的回答里，判定模型读懂并给出结论的条数；这张表的其他各项只统计这些回答。"],
        nonBrandAnswers:["非品牌回答", "没点名问你的问题（只问品类或场景）得到的回答数，是提及率、推荐率、首推率的分母。"],
        mentionRate:["提及率", "用户没点名问你时（比如只问这类产品哪个好），回答里提到你的占比。"],
        recommendRate:["推荐率", "同样是没点名的问题，回答明确推荐你的占比。提到不等于推荐。"],
        firstChoiceRate:["首推率", "同样是没点名的问题，回答把你排在第一位、或明确说首选你的占比。"],
        top3Rate:["前三率", "同样是没点名的问题，回答把你排进推荐的前三名的占比。"],
        averageRank:["平均排名", "没点名的问题里，你被推荐且回答给了明确名次时，平均排第几；数字越小越靠前。"],
        questionCoverage:["问题覆盖率", "没点名的问题里，至少有一次回答提到你的题占多少；一道题问了多次时，有一次提到就算。"],
        stability:["稳定性", "同一道题问了多次时，结果一致（每次都提到你，或每次都没提到）的题占多少；每道题只问一次时没有这个数。"],
        brandPositiveRate:["品牌正面率", "用户直接问你时，回答对你的总体评价是正面的占比。"],
        recommendShare:["推荐份额", "没点名的问题和对比问题里，你和预设竞品一共被推荐的次数中，你占多少。"],
        mentionShare:["品牌提及份额", "没点名的问题里，你和预设竞品一共被提到的次数中，你占多少。"],
        brandAnswers:["点名回答", "直接问你的问题（问题里出现了你的名称）得到的回答数。"],
        sentiment:["正面/中性/负面", "回答对你的总体评价属于哪一种，每条回答算一次。"],
        accurateRate:["描述准确率", "用户直接问你时，回答对你的描述和项目资料相符的占比；资料没写到、判断不了对错的回答不算在内。"],
        sellingPointRate:["卖点覆盖率", "用户直接问你时，回答提到了项目资料里的核心卖点（至少一个）的占比。"],
        ownCitations:["我方内容被引用次数", "回答附的参考来源里，官网和我方发布内容一共出现了多少次。"],
        ownCitedRate:["我方内容被引用率", "附了参考来源的回答里，引用了官网或我方发布内容的占比。"],
        ownedRate:["官网引用率", "附了参考来源的回答里，引用了官网内容（官网域名下的页面）的占比。"],
        publishedRate:["引用我方发布", "附了参考来源的回答里，引用了我方发布内容（链接和发布记录一致）的占比。"],
        thirdPartyRate:["引用提到目标的第三方", "附了参考来源的回答里，引用了标题提到你的第三方内容的占比。"],
        competitorRate:["引用提到竞品的内容", "附了参考来源的回答里，引用了标题提到预设竞品的内容的占比。"],
        sourceCoverage:["来源覆盖率", "全部回答里，附了参考来源的占比。"]
    });
    const mergedDimensionHelp = "把意思相近的说法合并成一个维度后数次数；每个维度下面附回答原文，可以点「看回答」。";
    // 各区块标题旁小问号里的内容：intro 说这块内容是什么、怎么来的；items 逐项解释表格的列，写指标键名的取自 metricHelps。
    // 这里只放“这是什么”的解释；某份报告特有的情况（比如有几条没计入）由渲染函数直接显示在页面上，不放进问号。
    const sectionHelps = Object.freeze({
        sample:{intro:"只分析调用成功、而且没有因为太长被截断的回答。需要判定模型读懂回答才能算的指标，只统计判定成功的回答。", items:[
            ["有效回答", "这次诊断里拿来分析的回答数。"],
            ["判定成功/判定失败", "判定模型读每条回答并给出结论（提到了谁、推荐了谁、评价如何）；读不出结论的记为失败。"],
            ["带来源回答", "附了可识别网址的参考来源的回答数。"],
            ["实际联网回答", "有证据表明模型真的联网搜索了的回答数（有搜索记录、检索结果或引用）。"],
            ["最大采样次数", "同一道题最多重复问了几次。"],
            ["判定模型", "负责读回答并给出结论的模型，以及它用的提示词版本。"]]},
        coreMetrics:{items:["judgedAnswers", "mentionRate", "recommendRate", "firstChoiceRate", "brandPositiveRate", "recommendShare"]},
        keyFindings:{intro:"由模型根据规则发现的问题归纳出来的结论，和最该先做的三件事；每条都能点「看证据」核对。完整的建议在「优化建议」。"},
        visibility:{items:["nonBrandAnswers", "mentionRate", "recommendRate", "firstChoiceRate", "averageRank", "questionCoverage", "stability"]},
        strength:{intro:"没点名的问题里，回答提到了你的时候是怎么推荐你的；每格是回答条数。提到不等于推荐得好：顺带一提、附带缺点都说明推荐得不够坚定。"
            + "直接问你的问题和对比问题必然会提到你，不算在内。", items:[
            ["首推", "把你作为首选推荐。"], ["强推", "强烈推荐你。"], ["并列", "把你和别的产品并列推荐。"],
            ["顺带一提", "只是提了一下，没有展开推荐。"], ["附带缺点", "推荐了你，但同时指出了缺点。"], ["不推荐", "明确说不推荐你。"]]},
        focus:{intro:mergedDimensionHelp},
        brandModels:{items:["brandAnswers", "sentiment", "accurateRate", "sellingPointRate"]},
        brandPoints:{intro:mergedDimensionHelp},
        negativeSources:{intro:"直接问你的问题里，评价为负面的回答引用了哪些平台，用来决定去哪里处理。"},
        factErrors:{intro:"直接问你的问题里，回答和项目资料对不上的描述；资料里没写的内容不判对错。"},
        brandComparison:{intro:"把你和每个预设竞品放在同一批没点名的问题里比。对比问题本身点了竞品的名，不算在内。",
            items:["mentionRate", "recommendRate", "firstChoiceRate"]},
        headToHead:{intro:"只看同一条回答里你和某个竞品都被推荐、而且名次分得出先后的情况。", items:[
            ["可比较的回答", "同一条回答里你和这个竞品都被推荐、名次有先后的回答数。"],
            ["目标在前/竞品在前", "这些回答里谁的名次靠前。"],
            ["同题胜率", "可比较的回答里，你排在前面的占比。"]]},
        advantageScenes:{intro:"把没点名的问题按提问意图分组，只列出竞品被推荐的占比比你高的组合，用来看竞品强在哪类问题上。", items:[
            ["回答数", "这个模型在这类意图下的回答数。"],
            ["目标推荐率/竞品推荐率", "这些回答里，你和这个竞品各自被推荐的占比。"]]},
        comparisonDimensions:{intro:mergedDimensionHelp + "分维度胜负只看对比问题：回答在某个维度上说你比竞品强记一次赢，弱记一次输，差不多记一次平。"},
        candidates:{intro:"不在预设竞品里、但回答中出现过的同类产品，可以考虑加进竞品。", items:[
            ["出现回答数", "有多少条回答提到了它。"], ["被推荐回答数", "其中有多少条回答推荐了它。"]]},
        sourceModels:{intro:"回答附的参考来源里都有谁。各平台对“引用”的算法不同（有的是逐句引用，有的是打开过的网页或搜索到的结果），只适合在同类平台之间比较。", items:[
            ["回答", "这个模型的全部有效回答数，判定失败的也算（来源归类不需要判定）。"],
            ["带来源", "其中附了可识别网址的参考来源的回答数。"],
            "sourceCoverage", ["引用官网", "ownedRate"], "publishedRate", "thirdPartyRate", "competitorRate"]},
        sourcePlatforms:{intro:"每个模型引用得最多的平台，按次数从多到少，每个模型最多列 10 个。"},
        ownLinks:{intro:"回答引用到的我方内容：官网域名下的页面，以及和发布记录一致的链接（按生成报告时的发布记录判断）。引用回答数是有多少条回答引用了它。"},
        competitorLinks:{intro:"推荐了预设竞品的回答都引用了哪些内容，用来看竞品被推荐靠的是什么。"},
        contentGaps:{intro:"没点名的问题里，回答强调的选择标准和提醒的顾虑。每一项列出有多少条回答提到它，其中多少条引用了官网或我方发布内容。"},
        advice:{intro:"由模型根据下面「规则发现的问题」归纳。标着“待验证推测”的，原因或做法是推断出来的，动手前需要先核实。每条都能点「看证据」。"},
        issues:{intro:"由程序按固定的门槛从可见度与推荐、品牌认知、竞品对比、引用与内容四部分的结果里挑出来，不经过模型。上面的建议只能引用这里的编号，所以每条建议都能追到数字和原文。"},
        portrayal:{intro:"这个地域的回答对你的态度。逐条回答判断：直接问你的问题看评价是正面、中性还是负面；其他问题里提到你时，被首推或强推算正面，明确不推荐算负面，其余算中性。"
            + "结论：正面达到一半且负面不到两成为正向，负面达到三成为负向，其余为中性；有态度的回答不到 3 条时不下结论。"},
        regionVisibility:{intro:"和「可见度与推荐」「竞品对比」是同样的算法，只是范围缩小到这个地域的问题。",
            items:["nonBrandAnswers", "mentionRate", "recommendRate", "firstChoiceRate", "averageRank", "questionCoverage", "stability"]},
        opportunities:{intro:"由程序按固定规则从这个地域的回答里挑出来，不经过模型。下面的提升策略只能引用这里的编号。"},
        strategy:{intro:"由模型根据上面的数据和机会归纳。标着「待验证推测」的，对当地市场、平台、渠道的判断是推断，动手前需要先核实。"},
        highlights:{intro:"由模型根据规则发现的问题归纳出的结论，这里取前三条；每条都能点「看证据」核对。完整的发现和建议在「优化建议」。"},
        funnel:{intro:"没点名的问题里，回答从提到你、到推荐你、到把你排进前三、再到首推你，每一步还剩多少。四个数的分母相同，都是没点名问题的回答数；“留下”是相对上一步的比例。",
            items:["mentionRate", "recommendRate", "top3Rate", "firstChoiceRate"]},
        questionVisibility:{intro:"每道没点名的题在各模型上的结果，用来看哪些题没提到你、哪些题推荐了你但没排第一。同一道题问了多次或多个模型时，次数加在一起；按这道题最好的那次回答归类。", items:[
            ["没提到", "这道题的所有回答都没提到你。"], ["提到未推荐", "有回答提到了你，但没有一条推荐你。"],
            ["推荐未首推", "有回答推荐了你，但没有一条把你排第一。"], ["首推过", "至少有一条回答把你作为首选。"],
            ["平均排名", "averageRank"], ["回答原文", "可以查看这道题的一条回答，优先给没提到你的那条。"]]},
        sentimentShare:{intro:"用户直接问你时，回答对你的总体评价里，正面、中性、负面各占多少。"},
        trend:{intro:"同一个方案历次诊断的变化，每个点是一次诊断。粗线是你，其余是提及份额最高的几个预设竞品。空心点表示那一次的题目或模型和上一次不同，前后不完全可比。"},
        shareCompare:{intro:"没点名的问题里，你和每个预设竞品被提到的次数各占多少。品牌不多时画成环形图，多了改成从高到低的排行。「较上次」是和同一方案上一次诊断相比的变化，卡片上的「较上次」也是这个意思。"}
    });
    const opportunityLabels = {COMPETITOR_OCCUPIED:"竞品占位", WHITE_SPACE:"空白题", MENTIONED_NOT_RECOMMENDED:"提到未推荐",
        NOT_FIRST_CHOICE:"推荐未首推", USER_FOCUS:"用户在意", PERCEPTION_GAP:"口碑改善", UNCOVERED_PLATFORM:"渠道空白"};
    // ⓪ 诊断大盘各条线的颜色：第一个给目标，其余依次给趋势图里的竞品。颜色值在 styles.css 的设计变量里，这里只写变量名，
    // 画图时写进元素的 style
    const DASHBOARD_COLORS = Object.freeze(["var(--chart-target)", "var(--chart-rival-1)", "var(--chart-rival-2)",
        "var(--chart-rival-3)", "var(--chart-rival-4)", "var(--chart-rival-5)"]);
    // 竞品对比的柱子超过这个数就改成横向排行：竖着排名称会挤在一起
    const DASHBOARD_COLUMN_LIMIT = 6;
    // 子 Tab 与诊断报告全景一致，第一个是打开报告时默认显示的；part 为页签对应的汇总字段，早期报告缺这部分时提示重新生成报告内容。⑦ 只有带地域的新报告才有，缺失时自行提示
    // 页面上的页签只写名称，不编号（2026-12-01 用户确认：圈数字不在思源黑体里、由系统字体代画，和正文对不齐）；
    // chapter 是打印时的章节号，用普通数字写在每一部分的标题前，大盘是开头的总览，不编号
    const tabs = Object.freeze([
        {key:"dashboard", title:"诊断大盘", chapter:null, part:"dashboard", render:renderDashboard},
        {key:"overview", title:"诊断概览", chapter:1, render:renderOverview},
        {key:"visibility", title:"可见度与推荐", chapter:2, render:renderVisibility},
        {key:"brand", title:"品牌认知", chapter:3, part:"brand", render:renderBrand},
        {key:"competitor", title:"竞品对比", chapter:4, part:"competitor", render:renderCompetitor},
        {key:"source", title:"引用与内容", chapter:5, part:"source", render:renderSource},
        {key:"advice", title:"优化建议", chapter:6, part:"advice", render:renderAdvice},
        {key:"region", title:"地域报告", chapter:7, render:renderRegion}
    ].map(Object.freeze));
    const percent = value => value == null ? "—" : (value * 100).toFixed(1) + "%";
    const element = window.AdminDom.element;

    /**
     * 渲染一个页签的内容；页面切换页签与导出网页逐个输出页签都走这里，保证两边内容一致。
     * @param {{modelFilter:string, entries:{evidence:function(string[]):HTMLElement, answer:function(number):HTMLElement}, trend?:object[]}} context
     *     modelFilter 为当前筛选的模型 ID，空字符串为全部模型；entries.evidence 按问题编号生成「看证据」入口，entries.answer 按诊断结果 ID 生成「看回答」入口；
     *     trend 为报告详情的 dashboardTrend（同方案历次任务的大盘数字，最后一个是本报告），只有 ⓪ 诊断大盘使用
     * @param {HTMLElement} panel 内容写入的容器
     * @param {string} key 页签标识，取自 tabs
     * @param {object} summary 已完成报告的冻结汇总
     */
    function renderTab(context, panel, key, summary) {
        const tab = tabs.find(item => item.key === key);
        // 早期报告生成时还没有这部分内容，提示重新生成报告内容
        if (tab.part && !summary[tab.part]) panel.append(missingContentNotice());
        else tab.render(context, panel, summary);
    }

    /**
     * 报告抬头：藏青底的一块，写明这份报告是给谁做的、哪个方案，下面一行是出具方、任务、时间、判定模型和报告语言。
     * 详情窗口与导出网页共用；出具方是品牌名（取自导航的 AdminNavigation.brandName），其余只用报告详情里已有的字段，不另外生成内容。
     * @param {object} detail 报告详情
     * @param {Array<[string, string]>} [extraItems] 追加在最后的说明项（名称、内容），导出网页用它写导出时间
     * @return {HTMLElement} 报告抬头
     */
    function buildReportHeader(detail, extraItems = []) {
        const judge = detail.judgeChannel ? (detail.judgeChannel.channelName || "—") + " · " + (detail.judgeChannel.modelName || "—") : "未开始";
        // 已完成的报告写完成时间；还没完成的写创建时间
        const timeItem = detail.finishedAt ? ["完成时间", window.AdminFormat.dateTime(detail.finishedAt)] : ["创建时间", window.AdminFormat.dateTime(detail.createdAt)];
        const header = element("header", "report-header"), items = element("dl", "report-header-items");
        for (const [name, text] of [["出具方", window.AdminNavigation.brandName], ["诊断任务", "#" + detail.diagnosisTaskId], timeItem, ["判定模型", judge],
            ["报告语言", detail.reportLanguage || "中文"], ...extraItems]) {
            const item = element("div");
            item.append(element("dt", null, name), element("dd", null, text));
            items.append(item);
        }
        header.append(element("p", "report-header-label", "诊断报告 · No." + detail.id), element("h1", "report-header-title", detail.projectName || "—"),
            element("p", "report-header-plan", "诊断方案：" + (detail.planName || "—")), items);
        return header;
    }

    /**
     * @param {object} detail 报告详情
     * @return {string} 报告当前状态的文字，生成中或已暂停时注明所在段；显示在详情窗口标题下
     */
    function buildReportStatusText(detail) {
        const inStage = detail.status === "RUNNING" || detail.status === "PAUSED";
        return (statusLabels[detail.status] || detail.status) + (inStage ? "（" + stageLabels[detail.stage] + "）" : "");
    }

    /**
     * 已选模型时的筛选说明，提醒哪些表格只含该模型、哪些仍是全部模型合计。
     * @param {string} modelName 所选模型的显示名称
     * @return {HTMLElement} 说明段落
     */
    function buildModelFilterNote(modelName) {
        return element("p", "report-filter-note", "已筛选模型：" + modelName + "。按模型分行的表格只显示该模型；维度排行、链接与清单为全部模型合计。");
    }

    /** @return {HTMLElement} 早期报告缺少某部分内容时页签里的提示；页面与导出网页共用，入口是系统里已完成报告的「重新生成报告内容」 */
    function missingContentNotice() {
        return element("div", "report-progress", "这份报告生成时还没有这部分内容，可在系统中点「重新生成报告内容」补上。");
    }


    /**
     * ⓪ 诊断大盘：给决策者看的首页签。自上而下是本次要点、被看见（声量与排名）、推荐漏斗与声量份额、
     * 被信任（信源与准确）与被喜欢（情感与卖点）、品牌趋势。
     * 数据：summary.dashboard 由 ReportDashboardSummarizer 生成；趋势点 context.trend 是同方案历次任务的大盘数字（最后一个是本报告），
     * 由报告详情接口现读。选了模型筛选时全部换成该模型的数字，不选时是所有模型合计。
     * 卡片下的「较上次」拿趋势的最后两个点相比；没有更早的点时不显示，趋势图只有一个点。
     * @param {object} context 模型筛选、查看入口与趋势点，见 renderTab
     * @param {HTMLElement} panel 内容写入的容器
     * @param {object} summary 报告汇总
     */
    function renderDashboard(context, panel, summary) {
        // 1. 趋势点换成当前筛选范围内的数字；某个更早的任务没测所选模型时，该点不参与
        const trend = context.trend?.length ? context.trend : [{current:true, dashboard:summary.dashboard}];
        const points = trend.map((point, index) => ({time:point.time, scope:dashboardScope(context, point.dashboard),
            changed:index > 0 && isDashboardSetupChanged(trend[index - 1].dashboard, point.dashboard)})).filter(point => point.scope);
        // 2. 把各段都要用的数据收在一起：本次与上一次的数字、历次的点、各模型的数字（已按模型筛选时不再拆模型）
        const board = {context, summary, points, current:points[points.length - 1], previous:points[points.length - 2] || null,
            models:context.modelFilter ? [] : summary.dashboard.models};

        // 3. 自上而下排开
        const middle = element("div", "report-dashboard-pair"), lower = element("div", "report-dashboard-pair report-dashboard-pair-cards");
        middle.append(renderDashboardFunnel(board), renderDashboardShare(board));
        lower.append(renderDashboardTrust(board), renderDashboardFavor(board));
        panel.append(...renderDashboardHighlights(context, summary), renderDashboardVisibility(board), middle, lower, renderDashboardTrend(board));
    }

    /**
     * 取一份大盘数字里当前筛选范围的那一份。
     * @param {object} context 模型筛选，见 renderTab
     * @param {object} dashboard 一次任务的大盘数字
     * @return {object|undefined} 未筛选时为合计；筛选了模型时为该模型的数字，这次任务没测该模型时为 undefined
     */
    function dashboardScope(context, dashboard) {
        return context.modelFilter ? dashboard.models.find(model => String(model.channelId) === context.modelFilter) : dashboard.total;
    }

    /**
     * 判断相邻两次任务的题目或模型有没有调整；调整过的点在趋势图上画成空心，提醒前后的数不完全可比。
     * @param {object} before 前一次任务的大盘数字
     * @param {object} after 后一次任务的大盘数字
     * @return {boolean} 非品牌题数或被测模型不同时为 true
     */
    function isDashboardSetupChanged(before, after) {
        const modelIds = dashboard => dashboard.models.map(model => model.channelId).sort().join(",");
        return before.questions !== after.questions || modelIds(before) !== modelIds(after);
    }

    /**
     * 趋势图横轴的文字：默认只写月-日；同一天跑过多次任务时带上时分，避免几个点看起来是同一个。
     * @param {Array<{time:string}>} points 趋势点，time 为 ISO 时间；只有本报告一个点且没有时间时为 undefined
     * @return {string[]} 与趋势点一一对应的横轴文字
     */
    function dashboardTimeLabels(points) {
        const days = points.map(point => (point.time || "").slice(5, 10));
        const repeated = days.some((day, index) => days.indexOf(day) !== index);
        return points.map((point, index) => repeated ? days[index] + " " + (point.time || "").slice(11, 16) : days[index]);
    }

    /**
     * 大盘里一段指标的标题：名称加副标题，如「被看见 声量与排名」；三段用同一种样式，不靠颜色区分。
     * @param {string} tag 名称
     * @param {string} subtitle 副标题
     * @return {HTMLElement} 段标题
     */
    function dashboardHeading(tag, subtitle) {
        const heading = element("h3", "report-dashboard-heading");
        heading.append(element("span", "report-dashboard-tag", tag), element("span", null, subtitle));
        return heading;
    }

    /** @return {object} 一个范围里目标那一行的被看见数字 */
    function targetBrand(scope) {
        return scope.brands.find(brand => brand.target);
    }

    /**
     * 本次要点：把 ⑥ 优化建议里模型归纳的主要发现取前三条放在大盘最上面，每条带「看证据」。
     * 数据：summary.advice（AdviceGenerator）与 summary.issues。早期报告没有建议时大盘上不占位置；生成失败时写明并指向 ⑥。
     * @param {object} context 查看入口，见 renderTab
     * @param {object} summary 报告汇总
     * @return {HTMLElement[]} 要点区；没有可显示的内容时为空数组
     */
    function renderDashboardHighlights(context, summary) {
        const advice = summary.advice;
        if (!advice || !summary.issues) return [];
        const box = element("section", "report-dashboard-highlights"), heading = element("h3", null, "本次要点");
        heading.append(helpBubble(sectionHelps.highlights));
        box.append(heading);
        if (advice.status === "NO_ISSUES") {
            box.append(element("p", "report-empty", "规则没有发现需要处理的问题。"));
        } else if (advice.status === "FAILED") {
            box.append(element("p", "report-empty", advice.errorMessage + "，见「优化建议」。"));
        } else {
            const list = element("ol", "report-dashboard-highlight-list");
            for (const finding of advice.findings.slice(0, 3)) {
                const item = element("li", null, finding.content + " ");
                item.append(context.entries.evidence(finding.issueIds));
                list.append(item);
            }
            box.append(list, jumpLink("看全部发现与建议", {tab:"advice"}));
        }
        return [box];
    }

    /**
     * 被看见 · 声量与排名：提及率、首推率、前三率、平均排名、品牌提及份额五张卡，每张带与竞品的对照。
     * 报告里有逐题可见度时，前四张卡点进去看的是 ② 的逐题明细，并直接切到对应的一类题；没有时退回 ② 的各模型表。
     * @param {object} board 大盘各段共用的数据，见 renderDashboard
     * @return {HTMLElement} 这一段
     */
    function renderDashboardVisibility(board) {
        const questions = subtab => board.summary.questionVisibility
            ? {tab:"visibility", section:"questionVisibility", group:"question-visibility", subtab} : {tab:"visibility", section:"visibility"};
        const cards = element("div", "report-dashboard-cards report-dashboard-cards-5");
        for (const [metric, kind, jump] of [["mentionRate", "rate", questions("missed")], ["firstChoiceRate", "rate", questions("notFirst")],
            ["top3Rate", "rate", questions("notFirst")], ["averageRank", "rank", questions("notFirst")],
            ["mentionShare", "rate", {tab:"competitor", section:"brandComparison"}]]) {
            cards.append(dashboardCard(board, {metric, kind, read:scope => targetBrand(scope)[metric], brandField:metric, jump}));
        }
        const node = element("section", "report-dashboard-block");
        node.append(dashboardHeading("被看见", "声量与排名"), cards);
        return node;
    }

    /**
     * 被信任 · 信源与准确：我方内容被引用次数、被引用率、官网引用率、描述准确率四张卡。
     * @param {object} board 大盘各段共用的数据，见 renderDashboard
     * @return {HTMLElement} 这一段
     */
    function renderDashboardTrust(board) {
        const cards = element("div", "report-dashboard-cards report-dashboard-cards-2");
        for (const [metric, kind, jump] of [["ownCitations", "count", {tab:"source", section:"ownLinks"}], ["ownCitedRate", "rate", {tab:"source", section:"sourceModels"}],
            ["ownedRate", "rate", {tab:"source", section:"sourceModels"}], ["accurateRate", "rate", {tab:"brand", section:"factErrors"}]]) {
            cards.append(dashboardCard(board, {metric, kind, read:scope => scope.reputation[metric], jump}));
        }
        const node = element("section", "report-dashboard-block");
        node.append(dashboardHeading("被信任", "信源与准确"), cards);
        return node;
    }

    /**
     * 被喜欢 · 情感与卖点：点名问题的评价分布画成环形图（中间是正面率），下面是卖点覆盖率一张卡，各占一整行。
     * @param {object} board 大盘各段共用的数据，见 renderDashboard
     * @return {HTMLElement} 这一段
     */
    function renderDashboardFavor(board) {
        const now = board.current.scope.reputation, before = board.previous?.scope.reputation;
        const box = element("div", "report-dashboard-panel"), label = element("div", "report-dashboard-label", "品牌情感分布");
        label.append(helpBubble(sectionHelps.sentimentShare));
        box.append(label);
        if (now.sentimentAnswers) {
            const parts = [["正面", now.positive, "var(--chart-target)"], ["中性", now.neutral, "var(--chart-muted)"], ["负面", now.negative, "var(--danger)"]]
                .map(([name, count, color]) => ({label:name, value:count / now.sentimentAnswers, text:count + " 条 · " + percent(count / now.sentimentAnswers), color}));
            box.append(ringChart(parts, percent(now.positiveRate), "正面"));
        } else {
            box.append(element("p", "report-empty", "暂无数据"));
        }
        // 底部一行：左边是正面率较上次的变化，右边进入明细，与指标卡的底部一致
        const foot = element("div", "report-dashboard-card-foot"), change = now.sentimentAnswers ? rateChange(now.positiveRate, before?.positiveRate) : null;
        foot.append(change || element("span"), jumpLink("看正面点与负面点", {tab:"brand", section:"brandPoints"}));
        box.append(foot);
        const cards = element("div", "report-dashboard-cards report-dashboard-cards-stack");
        cards.append(box, dashboardCard(board, {metric:"sellingPointRate", kind:"rate", read:scope => scope.reputation.sellingPointRate, jump:{tab:"brand", section:"brandPoints"}}));
        const node = element("section", "report-dashboard-block");
        node.append(dashboardHeading("被喜欢", "情感与卖点"), cards);
        return node;
    }

    /**
     * 推荐漏斗：没点名的问题里，全部回答从提到目标、到推荐、到排进前三、再到首推，每一步还剩多少，并指出流失最多的是哪一步。
     * 四个比率的分母都是全部回答，所以第一行“全部回答”固定是 100%。合计的推荐率是后来才加进大盘的，早期报告没有，这时提示重新生成报告内容。
     * @param {object} board 大盘各段共用的数据，见 renderDashboard
     * @return {HTMLElement} 这一段
     */
    function renderDashboardFunnel(board) {
        const target = targetBrand(board.current.scope);
        const box = dashboardPanel("推荐漏斗", sectionHelps.funnel, target.recommendRate === undefined ? missingContentNotice()
            : funnelChart([["全部回答", 1], ["被提到", target.mentionRate], ["被推荐", target.recommendRate], ["进前三", target.top3Rate], ["首推", target.firstChoiceRate]]));
        box.append(jumpLink("逐题看", board.summary.questionVisibility
            ? {tab:"visibility", section:"questionVisibility", group:"question-visibility", subtab:"all"} : {tab:"visibility", section:"visibility"}));
        const node = element("section", "report-dashboard-block");
        node.append(box);
        return node;
    }

    /**
     * 声量份额：没点名的问题里，目标和每个预设竞品被提到的次数各占多少。品牌不多时画环形图（中间是目标的份额和名次），
     * 品牌多到环形图分不清时改成横向排行，仍列出全部。
     * @param {object} board 大盘各段共用的数据，见 renderDashboard
     * @return {HTMLElement} 这一段
     */
    function renderDashboardShare(board) {
        const now = targetBrand(board.current.scope), before = board.previous ? targetBrand(board.previous.scope) : null;
        // 按提及份额从高到低，份额相同并列同一名次
        const ranked = [...board.current.scope.brands].sort((left, right) => (right.mentionShare ?? -1) - (left.mentionShare ?? -1));
        const place = 1 + ranked.filter(brand => (brand.mentionShare ?? -1) > (now.mentionShare ?? -1)).length;
        const hasShare = now.mentionShare != null;
        let content = element("p", "report-empty", "暂无数据");
        if (hasShare && ranked.length > DASHBOARD_COLUMN_LIMIT) {
            content = rankBars(ranked.map(brand => ({label:brand.brandName, value:brand.mentionShare ?? 0, text:percent(brand.mentionShare), primary:brand.target})));
        } else if (hasShare) {
            // 环形图里目标排第一块，用目标的颜色；竞品按份额从高到低，颜色与趋势图里的顺序一致
            const rivals = ranked.filter(brand => !brand.target);
            content = ringChart([now, ...rivals].map((brand, index) => ({label:brand.brandName, value:brand.mentionShare ?? 0, text:percent(brand.mentionShare),
                color:DASHBOARD_COLORS[index % DASHBOARD_COLORS.length], primary:brand.target})), percent(now.mentionShare), "第 " + place + " 名");
        }
        const box = dashboardPanel("声量份额", sectionHelps.shareCompare, content);
        if (hasShare) {
            const note = element("p", "report-dashboard-note", "我的品牌：第 " + place + " 名 · " + percent(now.mentionShare));
            const change = rateChange(now.mentionShare, before?.mentionShare);
            if (change) note.append(" · ", ...change.childNodes);
            box.querySelector("h3").after(note);
        }
        box.append(jumpLink("看竞品对比", {tab:"competitor", section:"brandComparison"}));
        const node = element("section", "report-dashboard-block");
        node.append(box);
        return node;
    }

    /**
     * 品牌趋势：同一方案历次诊断的提及率、首推率、前三率、平均排名，目标一条粗线，加上本报告里提及份额最高的几个竞品。
     * 一种颜色一条线，再多就分不清，所以竞品只画前几个；全部竞品见声量份额。更早的任务里没有这个竞品时该点留空。
     * 平均排名的纵轴是名次，第 1 名在最上面，线往上走都表示变好。
     * @param {object} board 大盘各段共用的数据，见 renderDashboard
     * @return {HTMLElement} 这一段
     */
    function renderDashboardTrend(board) {
        const labels = dashboardTimeLabels(board.points);
        const rivals = board.current.scope.brands.filter(brand => !brand.target)
            .sort((left, right) => (right.mentionShare ?? -1) - (left.mentionShare ?? -1)).slice(0, DASHBOARD_COLORS.length - 1);
        const brandNames = [targetBrand(board.current.scope).brandName, ...rivals.map(brand => brand.brandName)];
        const seriesOf = metric => brandNames.map((name, index) => ({name, primary:index === 0, color:DASHBOARD_COLORS[index % DASHBOARD_COLORS.length],
            values:board.points.map(point => point.scope.brands.find(brand => brand.brandName === name)?.[metric] ?? null)}));
        const node = element("section", "report-dashboard-block");
        node.append(dashboardPanel("品牌趋势", sectionHelps.trend, dashboardMetricTabs("dashboard-trend",
            [["mentionRate", "提及率"], ["firstChoiceRate", "首推率"], ["top3Rate", "前三率"], ["averageRank", "平均排名"]],
            metric => lineChart(board.points, labels, seriesOf(metric), metric === "averageRank"))));
        return node;
    }

    /**
     * 大盘的一张指标卡：指标名加小问号（同一行右边是一条历次变化的小折线）、大号数字、与竞品的对照、「较上次」；
     * 底部可以展开各模型各自的数，并有进入明细的链接。
     * @param {object} board 大盘各段共用的数据，见 renderDashboard
     * @param {{metric:string, kind:string, read:function(object):(number|null|undefined), brandField?:string, jump?:object}} spec
     *     metric 是指标键名，名称和小问号里的解释取自 metricHelps，保证与其他页签同名同义；
     *     kind 决定数字怎么写、怎么算变好：rate 比率、rank 名次（越小越好）、count 次数；
     *     read 从一个范围（合计或某个模型）里取这个指标；brandField 有值时在目标和预设竞品之间按这个字段给出名次和竞品最好的数；
     *     jump 是点「看明细」要去的地方，见 jumpLink
     * @return {HTMLElement} 指标卡
     */
    function dashboardCard(board, spec) {
        const lowerIsBetter = spec.kind === "rank";
        const format = value => value == null ? "—" : spec.kind === "rate" ? percent(value) : spec.kind === "rank" ? value.toFixed(2) : String(value);
        const now = spec.read(board.current.scope), before = board.previous ? spec.read(board.previous.scope) : null;
        const card = element("div", "report-dashboard-card"), label = element("div", "report-dashboard-label", metricHelps[spec.metric][0]);
        label.append(helpBubble(metricHelps[spec.metric][1]));
        // 1. 第一行：指标名，右边一条小折线（有两次以上有数据的诊断才画）；卡片窄到一行放不下时小折线自己折到下一行，不压住指标名
        const head = element("div", "report-dashboard-card-head");
        head.append(label);
        const spark = sparkline(board.points.map(point => spec.read(point.scope)), lowerIsBetter, format);
        if (spark) head.append(spark);
        card.append(head, element("strong", "report-dashboard-value", format(now)));
        // 2. 与竞品的对照：只有按品牌比的指标才有
        const reference = spec.brandField ? referenceLine(board.current.scope, spec.brandField, lowerIsBetter, format) : null;
        if (reference) card.append(reference);
        // 3. 较上次
        const change = spec.kind === "rate" ? rateChange(now, before) : spec.kind === "rank" ? rankChange(now, before) : countChange(now, before, "次");
        if (change) card.append(change);
        // 4. 底部：各模型各自的数（有两个以上模型、且没按模型筛选时），以及进入明细的链接
        const foot = element("div", "report-dashboard-card-foot");
        if (board.models.length > 1) {
            const breakdown = element("details", "report-dashboard-models"), list = element("ul");
            breakdown.append(element("summary", null, "各模型"));
            for (const model of board.models) {
                const row = element("li");
                row.append(element("span", null, model.channelName), element("strong", null, format(spec.read(model))));
                list.append(row);
            }
            breakdown.append(list);
            foot.append(breakdown);
        }
        if (spec.jump) foot.append(jumpLink("看明细", spec.jump));
        if (foot.childNodes.length) card.append(foot);
        return card;
    }

    /**
     * 指标卡上与竞品的对照：目标在目标和预设竞品里排第几，以及竞品里最好的是谁、是多少。
     * @param {object} scope 当前范围的大盘数字
     * @param {string} field 品牌行里的字段名
     * @param {boolean} lowerIsBetter 数值越小越好（名次）时为 true
     * @param {function(number):string} format 数值的写法
     * @return {HTMLElement|null} 对照的一行；没有预设竞品，或目标、竞品都没有这个数时为 null
     */
    function referenceLine(scope, field, lowerIsBetter, format) {
        const target = targetBrand(scope), rivals = scope.brands.filter(brand => !brand.target && brand[field] != null);
        if (target[field] == null || !rivals.length) return null;
        const better = (left, right) => lowerIsBetter ? left < right : left > right;
        const place = 1 + rivals.filter(brand => better(brand[field], target[field])).length;
        const best = rivals.reduce((top, brand) => better(brand[field], top[field]) ? brand : top);
        // 分成两小段：卡片窄、一行放不下时在两段之间换行，不把数字单独甩到下一行
        const line = element("p", "report-dashboard-reference");
        line.append(element("span", null, "排第 " + place + " / " + (rivals.length + 1)), " ",
            element("span", null, (lowerIsBetter ? "竞品最靠前 " : "竞品最高 ") + best.brandName + " " + format(best[field])));
        return line;
    }

    /**
     * 指标卡上指标名右边的小折线：只画走势，不带坐标；鼠标停在上面显示首尾两个数。
     * @param {Array<number|null|undefined>} values 历次诊断的数值，按时间从早到晚，没有数据的为空
     * @param {boolean} lowerIsBetter 数值越小越好时为 true，这时把纵向翻过来，让线往上走始终表示变好
     * @param {function(number):string} format 数值的写法
     * @return {SVGElement|null} 小折线；有数据的点不足两个时为 null
     */
    function sparkline(values, lowerIsBetter, format) {
        const known = values.map((value, index) => ({value, index})).filter(point => point.value != null);
        if (known.length < 2) return null;
        const width = 72, height = 24, pad = 3;
        const low = Math.min(...known.map(point => point.value)), high = Math.max(...known.map(point => point.value));
        const xOf = index => pad + (width - pad * 2) * index / (values.length - 1);
        // 各次的数都一样时画成一条平线，落在中间
        const yOf = value => high === low ? height / 2 : pad + (height - pad * 2) * (lowerIsBetter ? (value - low) : (high - value)) / (high - low);
        const chart = svgNode("svg", {viewBox:"0 0 " + width + " " + height, class:"report-dashboard-spark", role:"img"});
        chart.append(svgNode("title", {}, "历次变化：" + format(known[0].value) + " → " + format(known[known.length - 1].value)),
            svgNode("polyline", {points:known.map(point => xOf(point.index).toFixed(1) + "," + yOf(point.value).toFixed(1)).join(" "), class:"spark-line"}),
            svgNode("circle", {cx:xOf(known[known.length - 1].index), cy:yOf(known[known.length - 1].value), r:2.5, class:"spark-dot"}));
        return chart;
    }

    /**
     * 跳到另一个页签某一段内容的链接，大盘上的「看明细」都是它。
     * 渲染时不绑定事件：页面由 diagnosis-reports.js 处理点击，导出网页由导出脚本处理，两边都是切到目标页签、选中指定的子页签、滚到那一段。
     * @param {string} text 链接文字
     * @param {{tab:string, section?:string, group?:string, subtab?:string}} target tab 是目标页签的标识（见 tabs）；
     *     section 是那一段的标识（sectionHelps 里的键名，section 函数会写在段落的 data-section 上），不给时停在页签顶部；
     *     group 与 subtab 是要选中的子页签组和子页签
     * @return {HTMLElement} 链接
     */
    function jumpLink(text, target) {
        const link = element("a", "text-button report-jump", text);
        link.href = "#";
        link.dataset.reportJump = target.tab;
        if (target.section) link.dataset.reportSection = target.section;
        if (target.subtab) {
            link.dataset.reportSubtabGroup = target.group;
            link.dataset.reportSubtab = target.subtab;
        }
        return link;
    }

    /**
     * 指标说明的小问号：点开在下方浮出解释，再点一下收起。
     * 用浏览器原生的展开元素，渲染时不绑定事件，页面和导出网页都能开合；“点到别处收起”由页面脚本和导出网页内置脚本各补一条。
     * @param {string|{intro?:string, items?:Array<string|[string,string]>}} help 解释内容：一句话；或一段说明加逐项解释。
     *     items 里写指标键名的取 metricHelps 的名称和解释；写成 [名称, 指标键名] 的沿用该指标的解释、换个名称（列名与指标名不同时用）；
     *     写成 [名称, 文字] 的直接使用
     * @return {HTMLElement} 小问号
     */
    function helpBubble(help) {
        const node = element("details", "report-help"), mark = element("summary", null, "?"), body = element("div", "report-help-body");
        mark.setAttribute("aria-label", "查看说明");
        const content = typeof help === "string" ? {intro:help} : help;
        if (content.intro) body.append(element("p", null, content.intro));
        for (const item of content.items || []) {
            const [name, text] = typeof item === "string" ? metricHelps[item] : [item[0], metricHelps[item[1]]?.[1] || item[1]];
            const line = element("p");
            line.append(element("strong", null, name), "：" + text);
            body.append(line);
        }
        node.append(mark, body);
        return node;
    }

    /**
     * 比率类指标的「较上次」：写相差几个百分点，数值上升算变好。
     * @param {number|null} now 本次的比率
     * @param {number|null|undefined} before 上一次的比率
     * @return {HTMLElement|null} 「较上次」一行；任一次没有数据时为 null
     */
    function rateChange(now, before) {
        if (now == null || before == null) return null;
        const diff = Math.round((now - before) * 1000) / 10;
        return changeLine(diff, Math.abs(diff).toFixed(1) + " 个百分点", diff > 0);
    }

    /**
     * 平均排名的「较上次」：写相差多少名，排名数值下降才算变好，和比率相反。
     * @param {number|null} now 本次的平均排名
     * @param {number|null|undefined} before 上一次的平均排名
     * @return {HTMLElement|null} 「较上次」一行；任一次没有数据时为 null
     */
    function rankChange(now, before) {
        if (now == null || before == null) return null;
        const diff = Math.round((now - before) * 100) / 100;
        return changeLine(diff, Math.abs(diff).toFixed(2), diff < 0);
    }

    /**
     * 次数类指标的「较上次」：写相差多少次，数值上升算变好。
     * @param {number|null|undefined} now 本次的次数
     * @param {number|null|undefined} before 上一次的次数
     * @param {string} unit 单位
     * @return {HTMLElement|null} 「较上次」一行；任一次没有数据时为 null
     */
    function countChange(now, before, unit) {
        if (now == null || before == null) return null;
        return changeLine(now - before, Math.abs(now - before) + " " + unit, now > before);
    }

    /**
     * 「较上次」一行：箭头表示数值升降，颜色表示好坏（变好红色、变差绿色，沿用用户选定的参考图）。
     * @param {number} diff 本次减上一次
     * @param {string} amount 已格式化的变化幅度，不带正负号
     * @param {boolean} better 这个方向的变化是否算变好
     * @return {HTMLElement} 「较上次」一行；没有变化时写“持平”
     */
    function changeLine(diff, amount, better) {
        const line = element("p", "report-dashboard-change");
        if (diff === 0) line.append(element("span", null, "持平"));
        else line.append(element("span", better ? "report-dashboard-better" : "report-dashboard-worse", (diff > 0 ? "↗ " : "↘ ") + amount));
        line.append(element("span", null, " 较上次"));
        return line;
    }

    /**
     * 大盘里带标题的一块图表区，标题旁带小问号。
     * @param {string} title 标题
     * @param {object} help 小问号里的解释，见 helpBubble
     * @param {HTMLElement|SVGElement} content 图表或提示
     * @return {HTMLElement} 图表区
     */
    function dashboardPanel(title, help, content) {
        const node = element("div", "report-dashboard-panel"), heading = element("h3", null, title);
        heading.append(helpBubble(help));
        node.append(heading, content);
        return node;
    }

    /**
     * 趋势图上方切换指标的一组子页签，每个指标一张图；用子页签的写法，页面与导出网页都能切换。
     * @param {string} groupName 子页签组的名字，同一页签内唯一
     * @param {Array<[string, string]>} metrics 指标的字段名与显示名
     * @param {function(string):SVGElement} chartOf 按指标字段名画图
     * @return {HTMLElement} 子页签组
     */
    function dashboardMetricTabs(groupName, metrics, chartOf) {
        const group = element("div", "report-subtab-group"); group.dataset.subtabGroup = groupName;
        const bar = element("div", "report-subtabs report-dashboard-metrics"); bar.setAttribute("role", "tablist");
        group.append(bar);
        metrics.forEach(([metric, title], index) => {
            const tab = element("a", "report-subtab", title);
            tab.href = "#"; tab.dataset.subtab = metric;
            tab.setAttribute("role", "tab"); tab.setAttribute("aria-selected", String(index === 0));
            bar.append(tab);
            const content = element("div"); content.dataset.subtabPanel = metric; content.hidden = index > 0;
            content.append(chartOf(metric));
            group.append(content);
        });
        return group;
    }

    /**
     * 创建 SVG 元素；项目没有图表库，导出网页又要脱网打开，大盘的图都用它直接画。
     * @param {string} tag 元素名
     * @param {Object<string, string|number>} attributes 属性
     * @param {string} [text] 文字内容，作为文本节点写入
     * @return {SVGElement} SVG 元素
     */
    function svgNode(tag, attributes, text) {
        const node = document.createElementNS("http://www.w3.org/2000/svg", tag);
        for (const [name, value] of Object.entries(attributes)) node.setAttribute(name, String(value));
        if (text != null) node.textContent = text;
        return node;
    }

    /**
     * 趋势折线图：横轴是历次任务；第一条线是目标，加粗。
     * 比率的纵轴固定 0–100%，目标线下铺底色；名次的纵轴从第 1 名（最上）到各线出现过的最差名次取整（最下），不铺底色。
     * 某个点没有数据时线在那里断开；题目或模型调整过的点画成空心；只有一个点时只画点。
     * @param {Array<{changed:boolean}>} points 趋势点
     * @param {string[]} labels 横轴文字
     * @param {Array<{name:string|null, primary:boolean, color:string, values:Array<number|null>}>} series 每条线的名称、颜色与各点的数值；name 为 null 时不出图例
     * @param {boolean} [asRank] 数值是否为名次，默认是比率
     * @return {HTMLElement} 图例加折线图
     */
    function lineChart(points, labels, series, asRank = false) {
        const width = 640, height = 280, left = asRank ? 62 : 46, right = 16, top = 12, bottom = 34;
        const plotWidth = width - left - right, plotHeight = height - top - bottom;
        const xOf = index => left + (points.length === 1 ? plotWidth / 2 : plotWidth * index / (points.length - 1));
        // 名次轴至少画到第 5 名，保证只有一两个名次时线不会贴在边上
        const worst = Math.max(5, Math.ceil(Math.max(...series.flatMap(line => line.values.filter(value => value != null)), 1)));
        const yOf = value => asRank ? top + plotHeight * (value - 1) / (worst - 1) : top + plotHeight * (1 - value);
        const format = value => asRank ? value.toFixed(2) : percent(value);
        const chart = svgNode("svg", {viewBox:"0 0 " + width + " " + height, class:"report-dashboard-svg", role:"img"});

        // 1. 纵轴刻度线与横轴文字
        const ticks = asRank ? Array.from({length:5}, (unused, index) => 1 + (worst - 1) * index / 4) : [0, 0.2, 0.4, 0.6, 0.8, 1];
        for (const tick of ticks) {
            const y = yOf(tick);
            chart.append(svgNode("line", {x1:left, x2:width - right, y1:y, y2:y, class:"chart-grid"}),
                svgNode("text", {x:left - 8, y:y + 4, "text-anchor":"end", class:"chart-axis"},
                    asRank ? "第 " + (Number.isInteger(tick) ? tick : tick.toFixed(1)) + " 名" : Math.round(tick * 100) + "%"));
        }
        labels.forEach((label, index) => chart.append(svgNode("text", {x:xOf(index), y:height - 12, "text-anchor":"middle", class:"chart-axis"}, label || "本次")));

        // 2. 每条线按连续有数据的点分段画；目标线下铺底色，画在最后盖住竞品线
        for (const line of [...series].reverse()) {
            const segments = [];
            line.values.forEach((value, index) => {
                if (value == null) return;
                const last = segments[segments.length - 1];
                if (last && last[last.length - 1].index === index - 1) last.push({index, value});
                else segments.push([{index, value}]);
            });
            for (const segment of segments) {
                const path = segment.map((point, order) => (order ? "L" : "M") + xOf(point.index).toFixed(1) + " " + yOf(point.value).toFixed(1)).join(" ");
                if (line.primary && segment.length > 1 && !asRank) {
                    chart.append(svgNode("path", {d:path + " L" + xOf(segment[segment.length - 1].index).toFixed(1) + " " + yOf(0) + " L" + xOf(segment[0].index).toFixed(1) + " " + yOf(0) + " Z",
                        class:"chart-area", style:"fill:" + line.color}));
                }
                if (segment.length > 1) chart.append(svgNode("path", {d:path, class:line.primary ? "chart-line chart-line-primary" : "chart-line", style:"stroke:" + line.color}));
                for (const point of segment) {
                    const hollow = points[point.index].changed;
                    const dot = svgNode("circle", {cx:xOf(point.index), cy:yOf(point.value), r:line.primary ? 4 : 3, class:"chart-dot",
                        style:"stroke:" + line.color + ";fill:" + (hollow ? "var(--surface)" : line.color)});
                    dot.append(svgNode("title", {}, (line.name ? line.name + " · " : "") + (labels[point.index] || "本次") + " · " + format(point.value)
                        + (hollow ? " · 题目或模型有调整" : "")));
                    chart.append(dot);
                }
            }
        }

        // 3. 图例：只在有多条线时出现
        const box = element("div", "report-dashboard-chart");
        const named = series.filter(line => line.name);
        if (named.length > 1) {
            const legend = element("div", "report-dashboard-legend");
            for (const line of named) {
                const item = element("span", null, line.name), swatch = element("i");
                swatch.style.background = line.color;
                item.prepend(swatch);
                legend.append(item);
            }
            box.append(legend);
        }
        box.append(chart);
        return box;
    }

    /**
     * 横向排行：每项一行，名称、横条、数值；品牌多到竖着排不下时代替柱状图，横条长度相对最大的一项。
     * @param {Array<{label:string, value:number, text:string, primary?:boolean}>} items 已排好序的各项：名称、数值、数值文字与是否重点
     * @return {HTMLElement} 横向排行
     */
    function rankBars(items) {
        const highest = Math.max(...items.map(item => item.value), 0);
        const list = element("div", "report-dashboard-rank");
        for (const item of items) {
            const row = element("div", item.primary ? "report-dashboard-rank-row report-dashboard-rank-primary" : "report-dashboard-rank-row");
            const name = element("span", "report-dashboard-rank-name", item.label), track = element("span", "report-dashboard-rank-track"), fill = element("i");
            name.title = item.label;
            fill.style.width = (highest ? item.value / highest * 100 : 0) + "%";
            track.append(fill);
            row.append(name, track, element("span", "report-dashboard-rank-value", item.text));
            list.append(row);
        }
        return list;
    }

    /**
     * 环形图：几块加起来是一个整体时用（情感的正中负、各品牌的声量份额），中间写最要紧的那个数，右边列出每一块。
     * @param {Array<{label:string, value:number, text:string, color:string, primary?:boolean}>} parts 每一块的名称、占比（0 到 1）、
     *     图例里写的数值、颜色（写设计变量）与是否重点；按传入的顺序从正上方顺时针排
     * @param {string} centerValue 中间的大字
     * @param {string} centerLabel 大字下面的小字
     * @return {HTMLElement} 环形图加图例
     */
    function ringChart(parts, centerValue, centerLabel) {
        const chart = svgNode("svg", {viewBox:"0 0 200 200", class:"report-dashboard-ring-svg", role:"img"});
        chart.append(svgNode("circle", {cx:100, cy:100, r:72, class:"chart-ring-track"}));
        // 每一块都是同一个圆的一段：把圆周当作 100，用虚线“画多长、空多长”截出这一段，再用偏移接在上一块后面；
        // 圆默认从右侧起笔，转 -90 度改成从正上方开始。相邻两块之间留一点缝
        let start = 0;
        for (const part of parts) {
            const length = part.value * 100, drawn = Math.max(length - 0.7, 0.2);
            if (length > 0) {
                const segment = svgNode("circle", {cx:100, cy:100, r:72, pathLength:100, class:"chart-ring-segment", transform:"rotate(-90 100 100)",
                    "stroke-dasharray":drawn.toFixed(2) + " " + (100 - drawn).toFixed(2), "stroke-dashoffset":(-start).toFixed(2), style:"stroke:" + part.color});
                segment.append(svgNode("title", {}, part.label + " · " + part.text));
                chart.append(segment);
            }
            start += length;
        }
        chart.append(svgNode("text", {x:100, y:100, "text-anchor":"middle", class:"chart-ring-value"}, centerValue),
            svgNode("text", {x:100, y:124, "text-anchor":"middle", class:"chart-ring-label"}, centerLabel));
        const legend = element("ul", "report-dashboard-ring-legend");
        for (const part of parts) {
            const item = element("li", part.primary ? "report-dashboard-ring-primary" : null), swatch = element("i");
            swatch.style.background = part.color;
            item.append(swatch, element("span", null, part.label), element("strong", null, part.text));
            legend.append(item);
        }
        const box = element("div", "report-dashboard-ring");
        box.append(chart, legend);
        return box;
    }

    /**
     * 漏斗图：几个分母相同、一步比一步少的比率，逐行画成居中的横条，写出每一步相对上一步还留下多少，最后指出流失最多的一步。
     * @param {Array<[string, number|null]>} steps 各步的名称与比率，按从多到少的顺序；第一步是作为分母的全体（比率为 1）
     * @return {HTMLElement} 漏斗图
     */
    function funnelChart(steps) {
        const box = element("div", "report-dashboard-funnel");
        let weakest = null;
        steps.forEach(([label, rate], index) => {
            const row = element("div", "report-dashboard-funnel-row"), track = element("span", "report-dashboard-funnel-track"), bar = element("i");
            bar.style.width = (rate == null ? 0 : rate * 100) + "%";
            track.append(bar);
            // 相对上一步还留下多少；上一步是 0 或没有数据时算不出来，不写
            const previous = index ? steps[index - 1][1] : null;
            const kept = previous ? rate / previous : null;
            if (kept != null && (!weakest || kept < weakest.kept)) weakest = {kept, from:steps[index - 1][0], to:label};
            // 第二步相对全体留下的就是它自己的比率，不重复写
            row.append(element("span", "report-dashboard-funnel-name", label), track, element("strong", "report-dashboard-funnel-value", percent(rate)),
                element("span", "report-dashboard-funnel-kept", kept == null || index < 2 ? "" : "留下 " + percent(kept)));
            box.append(row);
        });
        if (weakest) box.append(element("p", "report-dashboard-note", "流失最多的一步：" + weakest.from + " → " + weakest.to + "，只留下 " + percent(weakest.kept) + "。"));
        return box;
    }

    /**
     * ① 诊断概览：样本说明、各模型核心指标、主要发现与前三条优先行动。
     * 样本说明里，方案标为品牌认知但问的不是目标（sample.offTargetBrandAnswers）、标为竞品比较但问题里没有目标（sample.offTargetComparisonAnswers）的回答，
     * 大于 0 时各单列一项，并写明它们怎么统计。
     * 数据：sample、models 由 ReportOverviewSummarizer 生成；主要发现与行动来自 advice（AdviceGenerator）与 issues（ReportIssueSummarizer）。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {HTMLElement} panel 内容写入的容器
     * @param {object} summary 报告汇总
     */
    function renderOverview(context, panel, summary) {
        const sample = summary.sample, judge = sample.judgeChannel || {};
        const grid = element("div", "task-overview");
        // 方案里的标记和问题原文对不上的回答：有的时候才列出条数，并在说明里写清它们怎么统计，不悄悄处理；早期报告没有这两个数
        const offBrand = sample.offTargetBrandAnswers || 0, offComparison = sample.offTargetComparisonAnswers || 0;
        const offTarget = [...(offBrand ? [["问的不是目标的品牌认知题回答", offBrand]] : []),
            ...(offComparison ? [["问题里没有目标的竞品比较题回答", offComparison]] : [])];
        for (const [label, value] of [["有效回答", sample.validAnswers], ["判定成功", sample.judged], ["判定失败", sample.judgeFailed],
            ["带来源回答", sample.withSources], ["实际联网回答", sample.searched], ["模型数", sample.models], ["题数", sample.questions],
            ["最大采样次数", sample.maxRepeat], ...offTarget,
            ["判定模型", (judge.channelName || "—") + " · " + (judge.modelName || "—") + " · 提示词 " + (sample.promptVersion || "—")]]) {
            const item = element("div");
            item.append(element("span", null, label), element("strong", null, String(value ?? "—")));
            grid.append(item);
        }
        // 这份报告特有的情况直接显示在页面上，不收进小问号
        const offTargetNote = (offBrand ? "有 " + offBrand + " 条回答的问题在方案里标为品牌认知，但问的不是目标，不计入「品牌认知」。" : "")
            + (offComparison ? "有 " + offComparison + " 条回答的问题标为竞品比较，但问题里没有目标：其中的维度胜负只计入明确说到目标的，其余照常统计。" : "");
        panel.append(section("样本说明", sectionHelps.sample, ...(offTargetNote ? [element("p", "help", offTargetNote)] : []), grid));
        panel.append(section("各模型核心指标", sectionHelps.coreMetrics,
            table(["模型", "判定回答", "提及率", "推荐率", "首推率", "品牌正面率", "推荐份额"], ofModel(context, summary.models).map(model => [
                model.channelName + " · " + model.modelName, model.judgedAnswers, percent(model.mentionRate), percent(model.recommendRate),
                percent(model.firstChoiceRate), percent(model.brandPositiveRate), percent(model.recommendShare)]))));
        panel.append(section("主要发现与优先行动", sectionHelps.keyFindings, renderKeyFindings(context, summary)));
    }

    /**
     * ① 概览中的主要发现与前三条建议，内容来自 summary.advice；早期报告缺建议或问题时提示重新生成报告内容。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {object} summary 报告汇总
     * @return {HTMLElement} 主要发现与优先行动
     */
    function renderKeyFindings(context, summary) {
        const advice = summary.advice;
        if (!summary.issues || !summary.advice) return missingContentNotice();
        if (advice.status === "NO_ISSUES") return element("p", "report-empty", "规则没有发现需要处理的问题。");
        if (advice.status === "FAILED") return element("p", "report-empty", advice.errorMessage + "，见「优化建议」。");
        const box = element("div", "report-dimension-list");
        box.append(element("h4", null, "主要发现"));
        for (const finding of advice.findings) box.append(adviceItem(context, finding.content, null, null, finding.issueIds));
        box.append(element("h4", null, "优先行动"));
        for (const action of advice.actions.slice(0, 3)) box.append(adviceItem(context, action.title, categoryLabels[action.category], action.content, action.issueIds));
        return box;
    }

    /**
     * ② 可见度与推荐：非品牌问题中的可见度、推荐强度，以及推荐理由与用户关注点。
     * 数据：models 由 ReportOverviewSummarizer 生成；strength、reservations、criteria、concerns 由 ReportVisibilitySummarizer 生成。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {HTMLElement} panel 内容写入的容器
     * @param {object} summary 报告汇总
     */
    function renderVisibility(context, panel, summary) {
        panel.append(section("可见度（非品牌问题）", sectionHelps.visibility,
            table(["模型", "非品牌回答", "提及率", "推荐率", "首推率", "平均排名", "问题覆盖率", "稳定性"], ofModel(context, summary.models).map(model => [
                model.channelName + " · " + model.modelName, model.nonBrandAnswers, percent(model.mentionRate), percent(model.recommendRate),
                percent(model.firstChoiceRate), model.averageRank ?? "—", percent(model.questionCoverage), percent(model.stability)]))));
        panel.append(renderQuestionVisibility(context, summary));
        const strengthKeys = Object.keys(strengthLabels);
        panel.append(section("推荐强度（非品牌问题中提到目标时）", sectionHelps.strength,
            table(["模型", ...strengthKeys.map(key => strengthLabels[key])], ofModel(context, summary.strength).map(row => [
                row.channelName, ...strengthKeys.map(key => row.distribution[key] || 0)]))));
        const lists = element("div", "report-dimensions");
        lists.append(dimensionList(context, "目标的保留意见", "被推荐时附带的缺点，是要补的短板", summary.reservations),
            dimensionList(context, "用户选择标准", "未提到目标的回答强调了什么", summary.criteria),
            dimensionList(context, "用户顾虑", "未提到目标的回答提醒了什么", summary.concerns));
        panel.append(section("推荐理由与用户关注点", sectionHelps.focus, lists));
    }

    /**
     * ② 逐题明细：每道没点名的题上目标有没有被提到、被推荐、被首推，按结果分成四类，各用一个子页签列出；
     * ⓪ 诊断大盘的提及率、首推率等卡片点「看明细」到的就是这里。
     * 数据：summary.questionVisibility，由 ReportVisibilitySummarizer 生成，每道题带各模型的次数；选了模型筛选时只算该模型。
     * 早期报告没有这份数据，提示重新生成报告内容。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {object} summary 报告汇总
     * @return {HTMLElement} 逐题明细一段
     */
    function renderQuestionVisibility(context, summary) {
        if (!summary.questionVisibility) return section("逐题明细（非品牌问题）", sectionHelps.questionVisibility, missingContentNotice());
        // 1. 每道题把当前筛选范围内各模型的次数加起来；所选模型没问过的题不列
        const rows = summary.questionVisibility.map(question => {
            const channels = ofModel(context, question.channels);
            const sum = key => channels.reduce((total, channel) => total + channel[key], 0);
            const ranked = sum("rankedAnswers");
            // 可查看的回答：优先给一条没提到目标的，都提到了就给一条提到的
            const sample = channels.find(channel => channel.missedResultId != null)?.missedResultId
                ?? channels.find(channel => channel.mentionedResultId != null)?.mentionedResultId;
            return {question, answers:sum("answers"), mentioned:sum("mentioned"), recommended:sum("recommended"), top3:sum("top3"), firstChoice:sum("firstChoice"),
                averageRank:ranked ? sum("rankSum") / ranked : null, sample};
        }).filter(row => row.answers > 0);
        // 2. 每道题归到四类里的一类：首推过、推荐过但没首推、提到了但没推荐、没提到，看这道题最好的那次回答到了哪一步
        const kindOf = row => row.firstChoice ? "first" : row.recommended ? "notFirst" : row.mentioned ? "notRecommended" : "missed";
        const kinds = [["all", "全部"], ["missed", "没提到"], ["notRecommended", "提到未推荐"], ["notFirst", "推荐未首推"], ["first", "首推过"]];
        const rowsOf = kind => kind === "all" ? rows : rows.filter(row => kindOf(row) === kind);
        const withRegion = rows.some(row => row.question.region);

        // 3. 先用一句话写出这份报告的分布，再按类别分子页签列出
        const group = element("div", "report-subtab-group"); group.dataset.subtabGroup = "question-visibility";
        const bar = element("div", "report-subtabs"); bar.setAttribute("role", "tablist");
        group.append(bar);
        kinds.forEach(([kind, title], index) => {
            const tab = element("a", "report-subtab", title + " " + rowsOf(kind).length);
            tab.href = "#"; tab.dataset.subtab = kind;
            tab.setAttribute("role", "tab"); tab.setAttribute("aria-selected", String(index === 0));
            bar.append(tab);
            const content = element("div"); content.dataset.subtabPanel = kind; content.hidden = index > 0;
            content.append(questionTable(context, rowsOf(kind), withRegion));
            group.append(content);
        });
        const lead = element("p", "help", "共 " + rows.length + " 道题：" + rowsOf("missed").length + " 道没提到目标，" + rowsOf("notRecommended").length
            + " 道提到了但没推荐，" + rowsOf("notFirst").length + " 道推荐过但没首推，" + rowsOf("first").length + " 道首推过。");
        return section("逐题明细（非品牌问题）", sectionHelps.questionVisibility, lead, group);
    }

    /**
     * 逐题明细的表格：每道题一行，写出回答数和提到、推荐、进前三、首推的次数与平均排名，最后一列可以查看一条回答原文。
     * @param {object} context 查看入口，见 renderTab
     * @param {object[]} rows 要列出的题，见 renderQuestionVisibility
     * @param {boolean} withRegion 是否带地域一列；报告里有题分了地域时才带
     * @return {HTMLElement} 可横向滚动的表格
     */
    function questionTable(context, rows, withRegion) {
        const wrapper = table(["序号", "问题", ...(withRegion ? ["地域"] : []), "回答", "提到", "推荐", "进前三", "首推", "平均排名"], rows.map(row => [
            row.question.sortOrder, row.question.text, ...(withRegion ? [row.question.region || "—"] : []), row.answers, row.mentioned, row.recommended,
            row.top3, row.firstChoice, row.averageRank == null ? "—" : row.averageRank.toFixed(2)]), withRegion ? 3 : 2);
        // 表格辅助函数只写文字，查看入口这一列在这里补上；没有数据时表里只有一行占满整行的提示，把它也加宽一列
        const tableNode = wrapper.querySelector("table"), heading = element("th", "report-answer-column", "回答原文");
        heading.scope = "col";
        tableNode.tHead.rows[0].append(heading);
        if (!rows.length) tableNode.tBodies[0].rows[0].cells[0].colSpan += 1;
        rows.forEach((row, index) => {
            // 这一列只有查看入口，打印时入口不出现，整列按这个类名一起隐藏
            const cell = tableNode.tBodies[0].rows[index].insertCell();
            cell.className = "report-answer-column";
            if (row.sample != null) cell.append(context.entries.answer(row.sample));
        });
        return wrapper;
    }

    /**
     * ③ 品牌认知：只看点名问题，模型怎么评价目标、描述对不对、负面来自哪里、卖点说没说到。
     * 没有任何真正问目标的回答、且方案里标为品牌认知的题问的不是目标时，先用一段话说明这一页为什么是空的。
     * 数据：summary.brand，由 ReportBrandSummarizer 生成。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {HTMLElement} panel 内容写入的容器
     * @param {object} summary 报告汇总
     */
    function renderBrand(context, panel, summary) {
        const brand = summary.brand;
        // 一条真正问目标的回答都没有、而方案里标为品牌认知的题问的是别的品牌时，直接说明为什么这一页是空的
        if (!brand.models.length && summary.sample.offTargetBrandAnswers) {
            panel.append(element("div", "report-progress", "这次诊断没有直接问到目标的问题，所以没有品牌认知数据。方案里标为品牌认知的 "
                + summary.sample.offTargetBrandAnswers + " 条回答，问题问的都不是目标（比如只问某个竞品）。在方案里加上直接问目标的问题并重新诊断后，这里才有内容。"));
        }
        panel.append(section("各模型评价（点名问题）", sectionHelps.brandModels,
            table(["模型", "点名回答", "正面", "中性", "负面", "描述准确率", "卖点覆盖率"], ofModel(context, brand.models).map(model => [
                model.channelName + " · " + model.modelName, model.brandAnswers, model.positive, model.neutral, model.negative,
                percent(model.accurateRate), percent(model.sellingPointRate)]))));
        const lists = element("div", "report-dimensions");
        lists.append(dimensionList(context, "正面点", "继续强化的优势", brand.positives),
            dimensionList(context, "负面点", "需要回应或纠正", brand.negatives),
            dimensionList(context, "提到的卖点", "模型已经知道的核心卖点", brand.sellingPoints));
        panel.append(section("正面点、负面点与卖点", sectionHelps.brandPoints, lists));
        panel.append(section("负面来源", sectionHelps.negativeSources, table(["平台", "引用次数", "链接示例"],
            brand.negativeSources.map(row => [row.platform, row.count, row.links.map(link => link.title || link.url).join("；")]), 1)));
        panel.append(section("错误信息清单", sectionHelps.factErrors, quoteList(context, ofModel(context, brand.factErrors).map(error => ({
            title:error.content, quote:error.quote, channelName:error.channelName, resultId:error.resultId})))));
    }

    /**
     * ④ 竞品对比：目标与预设竞品同口径比较，再看同题先后、竞品强在哪些场景、对比维度谁赢。
     * 分维度胜负只计入确实在说目标的结果；没有计入的条数（competitor.excludedDimensionResults）大于 0 时写在该栏说明里。
     * 数据：summary.competitor，由 ReportCompetitorSummarizer 生成。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {HTMLElement} panel 内容写入的容器
     * @param {object} summary 报告汇总
     */
    function renderCompetitor(context, panel, summary) {
        const competitor = summary.competitor;
        panel.append(section("目标与竞品（非品牌问题）", sectionHelps.brandComparison,
            table(["模型", "品牌", "提及率", "推荐率", "首推率"], ofModel(context, competitor.brands).map(row => [
                row.channelName + " · " + row.modelName, row.brandName + (row.target ? "（目标）" : ""),
                percent(row.mentionRate), percent(row.recommendRate), percent(row.firstChoiceRate)]), 2)));
        panel.append(section("同题胜率", sectionHelps.headToHead,
            table(["模型", "竞品", "可比较的回答", "目标在前", "竞品在前", "同题胜率"], ofModel(context, competitor.headToHead).map(row => [
                row.channelName + " · " + row.modelName, row.competitor, row.sameAnswers, row.targetAhead, row.competitorAhead, percent(row.winRate)]), 2)));
        panel.append(section("竞品的优势场景", sectionHelps.advantageScenes,
            table(["模型", "问题意图", "竞品", "回答数", "目标推荐率", "竞品推荐率"], ofModel(context, competitor.advantageScenes).map(row => [
                row.channelName, intentLabels[row.intent] || row.intent, row.competitor, row.answers,
                percent(row.targetRecommendRate), percent(row.competitorRecommendRate)]), 3)));
        const lists = element("div", "report-dimensions");
        // 问题里没有目标的对比题里，说的是竞品之间谁强谁弱的胜负不记到目标头上；有这种情况时写明条数
        const excluded = competitor.excludedDimensionResults || 0;
        lists.append(dimensionList(context, "分维度胜负（对比问题）", "目标相对竞品在各维度上的结果"
                + (excluded ? "。另有 " + excluded + " 条胜负比较的是竞品之间，没有说到目标，未计入" : ""), competitor.dimensions,
                row => "赢 " + row.win + " · 输 " + row.lose + " · 平 " + row.tie),
            dimensionList(context, "竞品被推荐的理由", "只取回答里明确写出的理由", competitor.competitorReasons));
        panel.append(section("对比维度与竞品理由", sectionHelps.comparisonDimensions, lists));
        panel.append(section("新出现的同类产品", sectionHelps.candidates,
            table(["产品", "出现回答数", "被推荐回答数"], competitor.candidates.map(row => [row.name, row.mentions, row.recommended]))));
    }

    /**
     * ⑤ 引用与内容：模型引用了哪些来源，我方内容有没有被用上，竞品靠哪些内容，用户关心的方向有没有我方内容。
     * 数据：summary.source，由 ReportSourceSummarizer 生成。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {HTMLElement} panel 内容写入的容器
     * @param {object} summary 报告汇总
     */
    function renderSource(context, panel, summary) {
        const source = summary.source;
        panel.append(section("各模型来源情况", sectionHelps.sourceModels,
            table(["模型", "回答", "带来源", "来源覆盖率", "引用官网", "引用我方发布", "引用提到目标的第三方", "引用提到竞品的内容"], ofModel(context, source.models).map(model => [
                model.channelName + " · " + model.modelName, model.answers, model.withSources, percent(model.sourceCoverage),
                percent(model.ownedRate), percent(model.publishedRate), percent(model.thirdPartyRate), percent(model.competitorRate)]))));
        panel.append(section("各模型常引用的平台", sectionHelps.sourcePlatforms, table(["模型", "平台", "引用次数"],
            ofModel(context, source.platforms).flatMap(row => row.platforms.map(platform => [row.channelName, platform.platform, platform.count])), 2)));
        panel.append(section("被引用的我方链接", sectionHelps.ownLinks,
            table(["链接", "标题", "类型", "引用回答数"], source.ownLinks.map(link => [link.url, link.title || "—", sourceTypeLabels[link.sourceType] || link.sourceType, link.count]), 3)));
        panel.append(section("竞品的来源", sectionHelps.competitorLinks,
            table(["链接", "标题", "平台", "类型", "引用回答数"], source.competitorLinks.map(link => [link.url, link.title || "—", link.platform || "—",
                sourceTypeLabels[link.sourceType] || link.sourceType, link.count]), 4)));
        const gaps = element("div", "report-dimensions");
        gaps.append(dimensionList(context, "用户关心的方向", "引用我方为 0 的方向，说明我方内容没被用上（可能没有、不公开或不好找），需要人工确认",
            source.contentGaps, row => "提到 " + row.answers + " 条 · 引用我方 " + row.ownCitedAnswers + " 条"));
        panel.append(section("内容差距", sectionHelps.contentGaps, gaps));
    }

    /**
     * ⑥ 优化建议：模型写的建议与主要发现，以及规则发现的全部问题；每条都能打开证据。
     * 数据：advice 由 AdviceGenerator 调用模型生成，issues 由 ReportIssueSummarizer 按固定阈值生成。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {HTMLElement} panel 内容写入的容器
     * @param {object} summary 报告汇总
     */
    function renderAdvice(context, panel, summary) {
        const advice = summary.advice;
        if (advice.status === "SUCCEEDED") {
            const actions = element("div", "report-dimension-list");
            if (!advice.actions.length) actions.append(element("p", "report-empty", "暂无"));
            advice.actions.forEach((action, index) => actions.append(adviceItem(context, (index + 1) + ". " + action.title,
                categoryLabels[action.category] + " · " + evidenceStatusLabels[action.evidenceStatus], action.content, action.issueIds)));
            panel.append(section("优化建议（按优先级）", sectionHelps.advice, actions));
            const findings = element("div", "report-dimension-list");
            if (!advice.findings.length) findings.append(element("p", "report-empty", "暂无"));
            for (const finding of advice.findings) findings.append(adviceItem(context, finding.content, null, null, finding.issueIds));
            panel.append(section("主要发现", null, findings));
        } else {
            panel.append(element("div", "report-progress", advice.status === "NO_ISSUES" ? "规则没有发现需要处理的问题，未生成建议。" : advice.errorMessage));
        }
        const issues = element("div", "report-dimension-list");
        // 筛选模型时只列该模型的问题；不属于单个模型的问题（channelId 为空）始终列出
        const visibleIssues = summary.issues.filter(issue => !context.modelFilter || issue.channelId == null || String(issue.channelId) === context.modelFilter);
        if (!visibleIssues.length) issues.append(element("p", "report-empty", "暂无"));
        for (const issue of visibleIssues) issues.append(adviceItem(context, issue.id + " " + issue.title, metricsText(issue.metrics), null, [issue.id]));
        panel.append(section("规则发现的问题", sectionHelps.issues, issues));
        panel.append(section("复测方式", null, element("p", "help",
            "按建议调整后，用同一诊断方案（原问题、原渠道配置）重新执行诊断任务并生成报告；判定模型与提示词版本一致时，再与本报告对比。")));
    }

    /**
     * ⑦ 地域报告：按问题的地域分子页签，每个地域给出宣传状态、大模型可见度、机会与提升策略。
     * 数据：summary.region，由 ReportRegionSummarizer 生成；各地域的 strategy 由 RegionStrategyGenerator 调用模型写入。
     * 旧报告没有 region，问题都不分地域时 regions 为空，两种情况都只显示说明。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {HTMLElement} panel 内容写入的容器
     * @param {object} summary 报告汇总
     */
    function renderRegion(context, panel, summary) {
        const report = summary.region;
        if (!report) {
            panel.append(element("div", "report-progress", "本报告没有地域数据。给方案的问题设置地域并重新发起诊断后，新生成的报告才有地域报告。"));
            return;
        }
        if (!report.regions.length) {
            panel.append(element("div", "report-progress", "本次诊断的问题都没有设置地域，暂无地域报告。"));
            return;
        }
        if (report.unassignedAnswers) panel.append(element("p", "report-filter-note", report.unassignedAnswers + " 条回答的问题不分地域，未计入地域报告。"));
        // 子页签是链接，默认显示第一个地域，切换由页面与导出网页各自的脚本完成
        const group = element("div", "report-subtab-group"); group.dataset.subtabGroup = "region";
        const bar = element("div", "report-subtabs"); bar.setAttribute("role", "tablist");
        group.append(bar);
        report.regions.forEach((region, index) => {
            const tab = element("a", "report-subtab", region.name);
            tab.href = "#"; tab.dataset.subtab = String(index);
            tab.setAttribute("role", "tab"); tab.setAttribute("aria-selected", String(index === 0));
            bar.append(tab);
            const content = element("div"); content.dataset.subtabPanel = String(index); content.hidden = index > 0;
            renderRegionContent(context, content, region);
            group.append(content);
        });
        panel.append(group);
    }

    /**
     * 一个地域的四部分内容：宣传状态、大模型可见度、机会、提升策略。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {HTMLElement} container 内容写入的子页签容器
     * @param {object} region 一个地域：name、sample、portrayal、visibility、opportunities、strategy
     */
    function renderRegionContent(context, container, region) {
        const sample = region.sample;
        container.append(element("p", "help report-region-sample", region.name + " · 有效回答 " + sample.validAnswers + " 条（判定成功 " + sample.judged
            + " 条）· 题数 " + sample.questions + " · 模型数 " + sample.models));
        container.append(section("1 宣传状态", sectionHelps.portrayal, renderPortrayal(context, region.portrayal)));
        container.append(section("2 大模型可见度（非品牌问题）", sectionHelps.regionVisibility, renderRegionVisibility(context, region.visibility)));
        const opportunities = element("div", "report-dimension-list");
        if (!region.opportunities.length) opportunities.append(element("p", "report-empty", "暂无"));
        for (const item of region.opportunities) {
            opportunities.append(adviceItem(context, item.id + " " + item.title, (opportunityLabels[item.type] || item.type) + " · " + metricsText(item.metrics), null, [item.id]));
        }
        container.append(section("3 机会", sectionHelps.opportunities, opportunities));
        container.append(section("4 提升策略", sectionHelps.strategy, renderRegionStrategy(context, region.strategy)));
    }

    /**
     * 地域的宣传状态：结论、正中负回答数，以及正面、负面证据。
     * 正面、负面证据各先列出计数对应的回答（是哪几条、凭什么计入），再给评价与理由的维度排行；
     * 计数里既有点名题（看情感）也有其他题（看推荐强度），而评价排行只来自点名题，所以两者要分开看。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {object} portrayal 宣传状态：status、正中负计数与占比、positiveAnswers 与 negativeAnswers（早期报告没有）、各维度排行、factErrors、negativeSources
     * @return {HTMLElement} 宣传状态内容
     */
    function renderPortrayal(context, portrayal) {
        const box = element("div");
        const line = element("p", "report-portrayal");
        line.append(element("strong", "report-portrayal-badge report-portrayal-" + portrayal.status.toLowerCase(), portrayalLabels[portrayal.status] || portrayal.status),
            element("span", null, "正面 " + portrayal.positive + " · 中性 " + portrayal.neutral + " · 负面 " + portrayal.negative
                + " 条（正面占比 " + percent(portrayal.positiveRate) + "，负面占比 " + percent(portrayal.negativeRate) + "）"));
        box.append(line);
        const positives = element("div", "report-dimensions report-dimensions-2");
        positives.append(dimensionList(context, "点名问题里的正面评价", "直接问到目标时，回答对目标的正面评价", portrayal.positives),
            dimensionList(context, "推荐理由", "推荐目标时给出的理由", portrayal.recommendReasons));
        const negatives = element("div", "report-dimensions report-dimensions-2");
        negatives.append(dimensionList(context, "点名问题里的负面评价", "直接问到目标时，回答对目标的负面评价", portrayal.negatives),
            dimensionList(context, "保留意见", "推荐目标时附带的缺点", portrayal.reservations));
        box.append(element("h4", null, "正面证据"), ...attitudeAnswers(context, "正面", portrayal.positive, portrayal.positiveAnswers), positives,
            element("h4", null, "负面证据"), ...attitudeAnswers(context, "负面", portrayal.negative, portrayal.negativeAnswers), negatives);
        box.append(element("h4", null, "错误信息"), quoteList(context, ofModel(context, portrayal.factErrors).map(error => ({
            title:error.content, quote:error.quote, channelName:error.channelName, resultId:error.resultId}))));
        box.append(element("h4", null, "负面回答引用的平台"), table(["平台", "引用次数", "链接示例"],
            portrayal.negativeSources.map(row => [row.platform, row.count, row.links.map(link => link.title || link.url).join("；")]), 1));
        return box;
    }

    /**
     * 计为正面或负面的回答清单：逐条写出问题、模型和计入原因，带「看回答」，用来核对上面的计数。
     * 清单是全部模型合计，不随模型筛选变化，与计数保持一致。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {string} attitude 态度的叫法：正面 或 负面
     * @param {number} total 该态度的回答总数
     * @param {Array<{resultId:number, channelName:string, question:string, reason:string}>|undefined} answers
     *     对应的回答，后端最多给 20 条；早期报告没有这份清单
     * @return {HTMLElement[]} 清单卡片；没有清单或清单为空时返回空数组，页面不出现这一块
     */
    function attitudeAnswers(context, attitude, total, answers) {
        if (!answers?.length) return [];
        const box = element("div", "report-dimension-list report-attitude-answers");
        box.append(element("h4", null, "计为" + attitude + "的回答（" + (total > answers.length ? "共 " + total + " 条，列出前 " + answers.length + " 条" : total + " 条") + "）"));
        for (const answer of answers) {
            // 点名题凭判定给出的情感计入，其他题凭目标的推荐强度计入
            const reason = answer.reason === "BRAND_SENTIMENT" ? "点名题评价为" + attitude : attitudeReasonLabels[answer.reason] || answer.reason;
            box.append(answerLine(context, "问题：" + answer.question + " — " + answer.channelName + " · " + reason, answer.resultId));
        }
        return [box];
    }

    /**
     * 地域的大模型可见度：各模型核心指标，以及目标与预设竞品的对比。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {object} visibility 可见度：models、brands
     * @return {HTMLElement} 可见度内容
     */
    function renderRegionVisibility(context, visibility) {
        const box = element("div");
        box.append(table(["模型", "非品牌回答", "提及率", "推荐率", "首推率", "平均排名", "问题覆盖率", "稳定性"], ofModel(context, visibility.models).map(model => [
            model.channelName + " · " + model.modelName, model.nonBrandAnswers, percent(model.mentionRate), percent(model.recommendRate),
            percent(model.firstChoiceRate), model.averageRank ?? "—", percent(model.questionCoverage), percent(model.stability)])));
        box.append(table(["模型", "品牌", "提及率", "推荐率", "首推率"], ofModel(context, visibility.brands).map(row => [
            row.channelName + " · " + row.modelName, row.brandName + (row.target ? "（目标）" : ""),
            percent(row.mentionRate), percent(row.recommendRate), percent(row.firstChoiceRate)]), 2));
        return box;
    }

    /**
     * 地域的提升策略：品牌优化方向、从未点名到正向点名、已正向点名提升排名，每条有操作路径和「看证据」。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {object} strategy 提升策略：status 为 SUCCEEDED、NO_OPPORTUNITIES 或 FAILED
     * @return {HTMLElement} 提升策略内容
     */
    function renderRegionStrategy(context, strategy) {
        if (strategy.status === "NO_OPPORTUNITIES") return element("p", "report-empty", "该地域没有发现机会，未生成策略。");
        if (strategy.status === "FAILED") return element("p", "report-empty", strategy.errorMessage);
        const box = element("div", "report-strategy");
        for (const [key, title, help] of [["brandDirections", "品牌优化方向", "结合当地用户习惯、常用平台和购买渠道的品牌优化方向"],
            ["mentionPlays", "从未点名到正向点名", "目标没被提到或没被推荐的题，怎么让模型正向点名"],
            ["rankPlays", "已正向点名：提升排名", "目标已被推荐但不是首推的题，怎么往前排"]]) {
            const list = element("div", "report-dimension-list");
            list.append(element("h4", null, title), element("p", "help", help));
            if (!strategy[key].length) list.append(element("p", "report-empty", "暂无"));
            for (const item of strategy[key]) list.append(strategyItem(context, item));
            box.append(list);
        }
        return box;
    }

    /**
     * 一条策略：标题、证据状态、说明、操作步骤，引用了机会时附「看证据」。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {{title:string, content:string, steps:string[], evidenceStatus:string, opportunityIds:string[]}} item 策略条目
     * @return {HTMLElement} 一条策略
     */
    function strategyItem(context, item) {
        const node = element("div", "report-dimension report-advice-item");
        node.append(element("strong", null, item.title), element("span", "report-advice-meta", evidenceStatusLabels[item.evidenceStatus] || item.evidenceStatus));
        if (item.content) node.append(element("p", "report-advice-content", item.content));
        if (item.steps.length) {
            const steps = element("ol", "report-steps");
            for (const step of item.steps) steps.append(element("li", null, step));
            node.append(steps);
        }
        if (item.opportunityIds.length) {
            const line = element("p", "report-quote");
            line.append(context.entries.evidence(item.opportunityIds));
            node.append(line);
        }
        return node;
    }

    /**
     * 切换子页签：只显示同组里所选的内容；页面上点子页签时调用，导出网页里由导出脚本做同样的事。
     * 子页签组可以套在另一组里，只处理直接属于这一组的子页签和内容，不动里层那组。
     * @param {HTMLElement} group 带 data-subtab-group 的子页签组
     * @param {string} key 所选子页签的 data-subtab 值；组里没有这个值时显示第一个
     */
    function selectSubtab(group, key) {
        const own = selector => [...group.querySelectorAll(selector)].filter(node => node.closest("[data-subtab-group]") === group);
        const subtabs = own("[data-subtab]");
        const selected = subtabs.some(tab => tab.dataset.subtab === key) ? key : subtabs[0]?.dataset.subtab;
        subtabs.forEach(tab => tab.setAttribute("aria-selected", String(tab.dataset.subtab === selected)));
        own("[data-subtab-panel]").forEach(content => { content.hidden = content.dataset.subtabPanel !== selected; });
    }

    /**
     * 建议、发现或问题的一行：标题、补充说明、正文，以及「看证据」入口。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {string} title 标题
     * @param {string|null} meta 标题后的补充说明，没有时为 null
     * @param {string|null} content 正文，没有时为 null
     * @param {string[]} issueIds 支撑这条内容的问题编号
     * @return {HTMLElement} 一行内容
     */
    function adviceItem(context, title, meta, content, issueIds) {
        const item = element("div", "report-dimension report-advice-item");
        item.append(element("strong", null, title));
        if (meta) item.append(element("span", "report-advice-meta", meta));
        if (content) item.append(element("p", "report-advice-content", content));
        const line = element("p", "report-quote");
        line.append(context.entries.evidence(issueIds));
        item.append(line);
        return item;
    }

    /**
     * @param {{label:string, value:number, rate:boolean}[]} metrics 问题的支撑数字
     * @return {string} 支撑数字的一行文字，比率按百分比展示
     */
    function metricsText(metrics) {
        return metrics.map(metric => metric.label + " " + (metric.rate ? percent(metric.value) : metric.value)).join(" · ");
    }

    /**
     * 逐个问题或机会写出编号标题、支撑数字和证据；系统中的证据弹窗与导出网页中的证据弹窗共用。
     * 编号可能是 ⑥ 规则问题（P1…），也可能是 ⑦ 各地域的机会（R1-O1…），两者结构相同、编号不重复。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {HTMLElement} container 写入的容器；加上证据样式类，两处证据弹窗的标题样式一致
     * @param {object} summary 证据所属报告的冻结汇总
     * @param {string[]} issueIds 问题或机会编号，按报告中的先后输出
     */
    function renderEvidence(context, container, summary, issueIds) {
        container.classList.add("report-evidence");
        const items = [...(summary.issues || []), ...(summary.region?.regions || []).flatMap(region => region.opportunities)];
        for (const issue of items.filter(item => issueIds.includes(item.id))) {
            container.append(element("h4", null, issue.id + " " + issue.title), element("p", "help", metricsText(issue.metrics)));
            if (!issue.evidence.length) container.append(element("p", "report-empty", "此问题由上面的数字支撑，没有对应的回答原文。"));
            for (const item of issue.evidence) container.append(evidenceLine(context, item));
        }
    }

    /**
     * 一条证据：回答原文、引用的来源链接或问题原文，都带「看回答」入口。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {{resultId:number, channelName:string, brand:?string, quote:?string, url:?string, title:?string, question:?string}} item 证据
     * @return {HTMLElement} 一行内容
     */
    function evidenceLine(context, item) {
        const from = item.channelName + (item.brand ? " · " + item.brand : "");
        if (item.quote != null) return quoteLine(context, item.quote, from, item.resultId);
        if (item.url != null) return answerLine(context, "来源：" + (item.title || item.url) + "（" + item.url + "）— " + from, item.resultId);
        return answerLine(context, "问题：" + item.question + " — " + from, item.resultId);
    }

    /**
     * 维度排行：每个维度一行，附回答原文示例；示例中有品牌时一并展示。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {string} title 标题
     * @param {string} help 标题下的说明
     * @param {object[]} rows 维度排行，每行含 dimension、examples 及计数
     * @param {function(object):string} describe 每行右侧的计数写法，默认“N 次”
     * @return {HTMLElement} 维度排行卡片
     */
    function dimensionList(context, title, help, rows, describe = row => row.count + " 次") {
        const box = element("div", "report-dimension-list");
        box.append(element("h4", null, title), element("p", "help", help));
        if (!rows.length) box.append(element("p", "report-empty", "暂无"));
        for (const row of rows) {
            const item = element("div", "report-dimension");
            item.append(element("strong", null, row.dimension), element("span", "count", describe(row)));
            for (const example of row.examples) item.append(quoteLine(context, example.quote, example.channelName + (example.brand ? " · " + example.brand : ""), example.resultId));
            box.append(item);
        }
        return box;
    }

    /**
     * 逐条清单（如错误信息）：每条一个标题加一句原文。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {{title:string, quote:string, channelName:string, resultId:number}[]} rows 清单
     * @return {HTMLElement} 清单卡片
     */
    function quoteList(context, rows) {
        const box = element("div", "report-dimension-list");
        if (!rows.length) box.append(element("p", "report-empty", "暂无"));
        for (const row of rows) {
            const item = element("div", "report-dimension");
            item.append(element("strong", null, row.title || "—"), quoteLine(context, row.quote, row.channelName, row.resultId));
            box.append(item);
        }
        return box;
    }

    /**
     * 一句回答原文加来源，以及「看回答」入口。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {string} quote 回答原文
     * @param {string} from 来源（模型，有品牌时带品牌）
     * @param {number} resultId 诊断结果 ID
     * @return {HTMLElement} 一行内容
     */
    function quoteLine(context, quote, from, resultId) {
        return answerLine(context, "“" + quote + "” — " + from, resultId);
    }

    /**
     * 一行说明文字加「看回答」入口。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {string} text 说明文字
     * @param {number} resultId 诊断结果 ID
     * @return {HTMLElement} 一行内容
     */
    function answerLine(context, text, resultId) {
        const line = element("p", "report-quote", text);
        line.append(context.entries.answer(resultId));
        return line;
    }

    /**
     * 带标题的一段内容；这块内容是什么、各列什么意思，收在标题旁的小问号里，不常驻在页面上。
     * 某份报告特有的情况（比如有几条没计入）不放进小问号，由调用方作为正文的第一段传入。
     * @param {string} title 标题
     * @param {object|null} help 小问号里的解释，见 helpBubble；没有时为 null，标题旁不出现小问号
     * @param {...HTMLElement} children 正文
     * @return {HTMLElement} 段落
     */
    function section(title, help, ...children) {
        const node = element("section", "report-section"), heading = element("h3", null, title);
        // 这一段的标识取它在 sectionHelps 里的键名，大盘的「看明细」按它定位
        const key = Object.keys(sectionHelps).find(name => sectionHelps[name] === help);
        if (key) node.dataset.section = key;
        if (help) heading.append(helpBubble(help));
        node.append(heading, ...children);
        return node;
    }

    /**
     * 数据表格；单元格统一用文本节点写入，模型原文不作为 HTML 解析。
     * @param {string[]} headers 表头
     * @param {Array<Array<string|number>>} rows 每行的单元格
     * @param {number} metricFrom 从第几列（0 起）开始是数字，数字列右对齐，默认第 1 列
     * @return {HTMLElement} 可横向滚动的表格
     */
    function table(headers, rows, metricFrom = 1) {
        const wrapper = element("div", "table-scroll"), tableNode = element("table", "report-table");
        // 每列的排法：数字列右对齐不换行；文字列按内容长短分短、长、链接三种，样式见 diagnosis-reports.css 的 .report-table
        // 文字列按内容长短定排法，见 AdminDom.columnClass
        const kinds = headers.map((text, index) => index >= metricFrom ? "metric" : window.AdminDom.columnClass(rows.map(values => values[index])));
        const head = tableNode.createTHead().insertRow();
        headers.forEach((text, index) => {
            const cell = element("th", kinds[index], text);
            cell.scope = "col";
            head.append(cell);
        });
        const body = tableNode.createTBody();
        if (!rows.length) {
            const cell = body.insertRow().insertCell();
            cell.colSpan = headers.length;
            cell.className = "table-message";
            cell.textContent = "暂无数据";
        }
        for (const values of rows) {
            const row = body.insertRow();
            values.forEach((value, index) => {
                const cell = row.insertCell();
                cell.className = kinds[index];
                cell.textContent = value;
            });
        }
        wrapper.append(tableNode);
        return wrapper;
    }

    /**
     * 按模型筛选：只作用于按模型分行的表格，排行与清单是全部模型合计。
     * @param {object} context 模型筛选与查看入口，见 renderTab
     * @param {object[]} rows 按模型分行的数据，每行带 channelId
     * @return {object[]} 筛选后的行；未筛选时原样返回
     */
    function ofModel(context, rows) {
        return context.modelFilter ? rows.filter(row => String(row.channelId) === context.modelFilter) : rows;
    }

    window.DiagnosisReportView = Object.freeze({statusLabels, stageLabels, tabs, buildReportHeader, buildReportStatusText, buildModelFilterNote, renderTab, renderEvidence, selectSubtab});
})();
