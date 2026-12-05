package org.huangry.colorful.geo.diagnosis.domain.service.report.content.summary;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import org.huangry.colorful.geo.diagnosis.domain.service.DiagnosisTaskSnapshots;
import org.huangry.colorful.geo.diagnosis.domain.service.GeoDiagnosisReportService.ReportAnswer;
import org.huangry.colorful.geo.diagnosis.domain.service.report.judge.ResultRuleAnalyzer;
import org.huangry.colorful.geo.diagnosis.domain.service.report.content.dimension.DimensionPrompt;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.entity.GeoDiagnosisReportResultAnalysisEntity;
import org.huangry.colorful.geo.diagnosis.infrastructure.repository.entity.GeoDiagnosisTaskResultEntity;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 汇总口径：以一个模型的 7 条回答（含 1 条判定失败）逐项核对。
 * <p>非品牌 4 条：Q1 两次（一次首推、一次未提及）、Q2 两次（一次排第 3 被推荐、一次提及未推荐）；点名 2 条：正面、负面。</p>
 */
class ReportSummarizerTest {
    private final ReportSummarizer summarizer = summarizer();
    private final JSONObject project = JSON.parseObject("{\"name\":\"团油\",\"aliases\":[\"能链团油\"],\"competitors\":[\"易加油\"]}");

    /** 非品牌问题的可见度、覆盖率、稳定性，点名问题的正面率与推荐份额按约定口径计算，判定失败不计入。 */
    @Test
    void shouldComputeModelMetrics() {
        JSONObject summary = summarizer.buildSummary(answers(), project, Map.of("价格偏高", "价格"), new JSONObject(), "v1");

        JSONObject sample = summary.getJSONObject("sample");
        assertEquals(7, sample.getIntValue("validAnswers"));
        assertEquals(6, sample.getIntValue("judged"));
        assertEquals(1, sample.getIntValue("judgeFailed"));
        JSONObject model = summary.getJSONArray("models").getJSONObject(0);
        assertEquals(4, model.getIntValue("nonBrandAnswers"));
        assertEquals(0.75, model.getDouble("mentionRate"));
        assertEquals(0.5, model.getDouble("recommendRate"));
        assertEquals(0.25, model.getDouble("firstChoiceRate"));
        assertEquals(2.0, model.getDouble("averageRank"));
        assertEquals(1.0, model.getDouble("questionCoverage"));
        assertEquals(0.5, model.getDouble("stability"));
        assertEquals(0.5, model.getDouble("brandPositiveRate"));
        assertEquals(0.5, model.getDouble("recommendShare"));
    }

    /** 保留意见按归一维度统计目标的缺点；选择标准与顾虑只统计非品牌且未提到目标的回答。 */
    @Test
    void shouldRankDimensionsWithinScope() {
        JSONObject summary = summarizer.buildSummary(answers(), project, Map.of("价格偏高", "价格"), new JSONObject(), "v1");

        assertEquals("价格", summary.getJSONArray("reservations").getJSONObject(0).getString("dimension"));
        assertEquals(1, summary.getJSONArray("reservations").size());
        assertEquals(List.of("性价比"), summary.getJSONArray("criteria").stream().map(row -> ((JSONObject) row).getString("dimension")).toList());
        assertEquals(List.of("油品"), summary.getJSONArray("concerns").stream().map(row -> ((JSONObject) row).getString("dimension")).toList());
        assertEquals(Map.of("PASSING", 1L, "FIRST_CHOICE", 1L, "PARALLEL", 1L),
                summary.getJSONArray("strength").getJSONObject(0).getJSONObject("distribution").getInnerMap());
    }

    /** 点名问题必然提到目标，其推荐强度不计入分布，避免把被动提及算成模型主动推荐。 */
    @Test
    void shouldCountStrengthOnlyForNonBrandQuestions() {
        List<ReportAnswer> answers = new ArrayList<>(answers());
        answers.add(answer(6, 1, "BRAND", "团油值得用", "[{\"name\":\"团油\",\"type\":\"TARGET\",\"recommended\":true,\"rank\":1,\"strength\":\"STRONG\"}]",
                "[]", "POSITIVE", "SUCCEEDED"));

        JSONObject summary = summarizer.buildSummary(answers, project, Map.of(), new JSONObject(), "v1");

        assertEquals(Map.of("PASSING", 1L, "FIRST_CHOICE", 1L, "PARALLEL", 1L),
                summary.getJSONArray("strength").getJSONObject(0).getJSONObject("distribution").getInnerMap());
    }

    /** 维度归一只收集三类观点；归一结果缺项时该维度保持原名，整段输出损坏时抛出，由维度归一记为失败。 */
    @Test
    void shouldCollectAndParseDimensions() {
        var dimensionPrompt = new DimensionPrompt();
        Set<String> dimensions = dimensionPrompt.collectDimensions(answers());
        assertEquals(Set.of("价格偏高", "性价比", "油品"), dimensions);

        Map<String, String> mapping = dimensionPrompt.parseDimensionMapping("{\"价格偏高\":\"价格\"}", dimensions);
        assertEquals("价格", mapping.get("价格偏高"));
        assertEquals("油品", mapping.get("油品"));
        assertEquals("性价比", mapping.get("性价比"));
        assertThrows(IllegalArgumentException.class, () -> dimensionPrompt.parseDimensionMapping("不是 JSON", dimensions));
    }

    /** ③ 品牌认知：点名问题的情感分布、描述准确率、正负面点与错误信息清单。 */
    @Test
    void shouldSummarizeBrandPerceptionFromBrandQuestions() {
        ReportAnswer positive = answer(3, 1, "BRAND", "团油优惠多", "[]",
                "[{\"type\":\"POSITIVE\",\"dimension\":\"优惠\",\"quote\":\"优惠多\"},{\"type\":\"SELLING_POINT_COVERED\",\"dimension\":\"加油优惠\",\"quote\":\"优惠多\"}]",
                "POSITIVE", "SUCCEEDED");
        positive.analysis().setDescriptionAccurate(true);
        ReportAnswer negative = answer(4, 1, "BRAND", "团油要收会员费", "[]",
                "[{\"type\":\"NEGATIVE\",\"dimension\":\"收费\",\"quote\":\"要收会员费\"},{\"type\":\"FACT_ERROR\",\"content\":\"团油不收会员费\",\"quote\":\"要收会员费\"}]",
                "NEGATIVE", "SUCCEEDED");
        negative.analysis().setDescriptionAccurate(false);
        negative.analysis().setSources("[" + source("https://zhihu.com/q/9", "知乎", "OTHER") + "]");

        JSONObject brand = summarizer.buildSummary(List.of(positive, negative), project, Map.of(), new JSONObject(), "v1").getJSONObject("brand");

        JSONObject model = brand.getJSONArray("models").getJSONObject(0);
        assertEquals(2, model.getIntValue("brandAnswers"));
        assertEquals(1, model.getIntValue("positive"));
        assertEquals(0, model.getIntValue("neutral"));
        assertEquals(1, model.getIntValue("negative"));
        assertEquals(0.5, model.getDouble("accurateRate"));
        assertEquals(0.5, model.getDouble("sellingPointRate"));
        JSONObject negativeSource = brand.getJSONArray("negativeSources").getJSONObject(0);
        assertEquals(List.of("知乎", 1), List.of(negativeSource.getString("platform"), negativeSource.getIntValue("count")));
        assertEquals("优惠", brand.getJSONArray("positives").getJSONObject(0).getString("dimension"));
        assertEquals("收费", brand.getJSONArray("negatives").getJSONObject(0).getString("dimension"));
        assertEquals("加油优惠", brand.getJSONArray("sellingPoints").getJSONObject(0).getString("dimension"));
        assertEquals("团油不收会员费", brand.getJSONArray("factErrors").getJSONObject(0).getString("content"));
    }

    /** ④ 竞品对比：目标与竞品同口径（非品牌问题）比较；对比问题统计维度胜负、竞品推荐理由与新出现的产品。 */
    @Test
    void shouldCompareTargetWithCompetitors() {
        List<ReportAnswer> answers = new ArrayList<>(answers());
        answers.add(answer(6, 1, "COMPARISON", "团油和易加油各有优势",
                "[{\"name\":\"团油\",\"type\":\"TARGET\",\"recommended\":true},{\"name\":\"易加油\",\"type\":\"COMPETITOR\",\"recommended\":true},"
                        + "{\"name\":\"小桔加油\",\"type\":\"CANDIDATE\",\"recommended\":true}]",
                "[{\"type\":\"DIMENSION_RESULT\",\"brand\":\"易加油\",\"dimension\":\"价格\",\"outcome\":\"WIN\",\"quote\":\"e\"},"
                        + "{\"type\":\"DIMENSION_RESULT\",\"brand\":\"易加油\",\"dimension\":\"油站数量\",\"outcome\":\"LOSE\",\"quote\":\"f\"},"
                        + "{\"type\":\"RECOMMEND_REASON\",\"brand\":\"易加油\",\"dimension\":\"油站多\",\"quote\":\"g\"}]",
                null, "SUCCEEDED"));

        JSONObject competitor = summarizer.buildSummary(answers, project, Map.of(), new JSONObject(), "v1").getJSONObject("competitor");

        // 非品牌 4 条：易加油出现在 Q1 两次回答中，两次都被推荐，其中一次排第一
        JSONArray brands = competitor.getJSONArray("brands");
        JSONObject target = brands.getJSONObject(0);
        JSONObject rival = brands.getJSONObject(1);
        assertTrue(target.getBooleanValue("target"));
        assertEquals(0.75, target.getDouble("mentionRate"));
        assertEquals("易加油", rival.getString("brandName"));
        assertEquals(0.5, rival.getDouble("mentionRate"));
        assertEquals(0.5, rival.getDouble("recommendRate"));
        assertEquals(0.25, rival.getDouble("firstChoiceRate"));
        // 只有 Q1 第 1 次回答里两者都被推荐且有排名：目标第 1、易加油第 2
        JSONObject headToHead = competitor.getJSONArray("headToHead").getJSONObject(0);
        assertEquals(List.of(1L, 1L, 0L), List.of(headToHead.getLongValue("sameAnswers"), headToHead.getLongValue("targetAhead"), headToHead.getLongValue("competitorAhead")));
        assertEquals(1.0, headToHead.getDouble("winRate"));
        // 推荐类意图里两者推荐率都是 50%，竞品没有更高，不算竞品优势场景
        assertTrue(competitor.getJSONArray("advantageScenes").isEmpty());
        JSONObject price = competitor.getJSONArray("dimensions").getJSONObject(0);
        assertEquals(List.of("价格", 1, 0), List.of(price.getString("dimension"), price.getIntValue("win"), price.getIntValue("lose")));
        JSONObject reason = competitor.getJSONArray("competitorReasons").getJSONObject(0);
        assertEquals("油站多", reason.getString("dimension"));
        assertEquals("易加油", reason.getJSONArray("examples").getJSONObject(0).getString("brand"));
        JSONObject candidate = competitor.getJSONArray("candidates").getJSONObject(0);
        assertEquals(List.of("小桔加油", 1, 1), List.of(candidate.getString("name"), candidate.getIntValue("mentions"), candidate.getIntValue("recommended")));
    }

    /** ⑤ 引用与内容：来源归类不依赖判定，判定失败的回答也计入；比率的分母为带来源的回答。 */
    @Test
    void shouldAnalyzeSourcesIncludingJudgeFailedAnswers() {
        List<ReportAnswer> answers = answers();
        answers.get(0).analysis().setSources("[" + source("https://tuanyou.com/a", "官网", "OWNED") + "," + source("https://zhihu.com/q/1", "知乎", "OTHER") + "]");
        answers.get(1).analysis().setSources("[" + source("https://mp.weixin.qq.com/s/1", "微信公众号", "PUBLISHED") + "," + source("https://zhihu.com/q/2", "知乎", "OTHER") + "]");
        answers.get(6).analysis().setSources("[" + source("https://zhihu.com/q/1", "知乎", "OTHER") + "]");

        JSONObject source = summarizer.buildSummary(answers, project, Map.of(), new JSONObject(), "v1").getJSONObject("source");

        JSONObject model = source.getJSONArray("models").getJSONObject(0);
        assertEquals(7, model.getIntValue("answers"));
        assertEquals(3, model.getIntValue("withSources"));
        assertEquals(0.4286, model.getDouble("sourceCoverage"));
        assertEquals(0.3333, model.getDouble("ownedRate"));
        assertEquals(0.3333, model.getDouble("publishedRate"));
        assertEquals(0.0, model.getDouble("thirdPartyRate"));
        JSONObject topPlatform = source.getJSONArray("platforms").getJSONObject(0).getJSONArray("platforms").getJSONObject(0);
        assertEquals(List.of("知乎", 3L), List.of(topPlatform.getString("platform"), topPlatform.getLongValue("count")));
        assertEquals(List.of("https://tuanyou.com/a", "https://mp.weixin.qq.com/s/1"),
                source.getJSONArray("ownLinks").stream().map(row -> ((JSONObject) row).getString("url")).toList());
        // Q1 两次回答都推荐了易加油，它们引用的 4 个网址都算竞品依靠的来源
        assertEquals(4, source.getJSONArray("competitorLinks").size());
        // 性价比被 Q1 第 2 次、Q2 第 1 次两条回答提到，只有前者引用了我方发布内容
        JSONObject valueForMoney = source.getJSONArray("contentGaps").getJSONObject(0);
        assertEquals(List.of("性价比", 2, 1), List.of(valueForMoney.getString("dimension"), valueForMoney.getIntValue("answers"), valueForMoney.getIntValue("ownCitedAnswers")));
    }

    /** ⑥ 规则问题：按阈值从各部分挑出问题，按加入顺序编号，并带上可追溯的证据。 */
    @Test
    void shouldListIssuesWithEvidence() {
        JSONArray issues = summarizer.buildSummary(answers(), project, Map.of("价格偏高", "价格"), new JSONObject(), "v1").getJSONArray("issues");

        // 提及率 75%、竞品推荐率不高于目标、没有来源，只命中保留意见与两个没被我方内容覆盖的用户关注点
        assertEquals(List.of("P1:RESERVATION", "P2:CONTENT_GAP", "P3:CONTENT_GAP"), issues.stream()
                .map(issue -> ((JSONObject) issue).getString("id") + ":" + ((JSONObject) issue).getString("type")).toList());
        assertEquals("被推荐时常附带缺点：价格", issues.getJSONObject(0).getString("title"));
        assertEquals("c", issues.getJSONObject(0).getJSONArray("evidence").getJSONObject(0).getString("quote"));
    }

    /** ⑥ 规则问题：模型在非品牌问题里从不提到目标时，记为提及率低与问题未覆盖，证据为对应问题。 */
    @Test
    void shouldReportLowMentionWithQuestionEvidence() {
        List<ReportAnswer> answers = List.of(answer(1, 1, "NON_BRAND", "推荐易加油", "[]", "[]", null, "SUCCEEDED"),
                answer(2, 1, "NON_BRAND", "推荐易加油", "[]", "[]", null, "SUCCEEDED"));

        JSONArray issues = summarizer.buildSummary(answers, project, Map.of(), new JSONObject(), "v1").getJSONArray("issues");

        assertEquals(List.of("LOW_MENTION", "MISSED_QUESTIONS"), issues.stream().map(issue -> ((JSONObject) issue).getString("type")).toList());
        assertEquals("能链 claude · claude 有 2 道非品牌问题从未提到目标", issues.getJSONObject(1).getString("title"));
        assertEquals("问题1", issues.getJSONObject(1).getJSONArray("evidence").getJSONObject(0).getString("question"));
    }

    /** ⓪ 诊断大盘·被看见：目标与竞品同口径算提及率、首推率、前三率、平均排名，份额按提及次数分，加起来是 100%。 */
    @Test
    void shouldComputeDashboardVisibilityAndMentionShare() {
        JSONObject dashboard = summarizer.buildSummary(answers(), project, Map.of(), new JSONObject(), "v1").getJSONObject("dashboard");

        // 非品牌题 Q1、Q2、Q5（Q5 判定失败，题数仍算）；判定成功的非品牌回答 4 条
        assertEquals(3, dashboard.getIntValue("questions"));
        JSONObject total = dashboard.getJSONObject("total");
        assertEquals(4, total.getIntValue("nonBrandAnswers"));
        JSONObject target = total.getJSONArray("brands").getJSONObject(0);
        JSONObject rival = total.getJSONArray("brands").getJSONObject(1);
        // 目标：提到 3 条；首推 1 条；前三 2 条（第 1、第 3）；有排名的 2 条，平均 (1 + 3) / 2
        assertTrue(target.getBooleanValue("target"));
        assertEquals(List.of(3L, 0.75, 0.25, 0.5, 2.0, 2), List.of(target.getLongValue("mentions"), target.getDouble("mentionRate"),
                target.getDouble("firstChoiceRate"), target.getDouble("top3Rate"), target.getDouble("averageRank"), target.getIntValue("rankedAnswers")));
        // 易加油：Q1 两次回答都被推荐，排第 2、第 1
        assertEquals(List.of("易加油", 2L, 0.5, 0.25, 0.5, 1.5), List.of(rival.getString("brandName"), rival.getLongValue("mentions"),
                rival.getDouble("mentionRate"), rival.getDouble("firstChoiceRate"), rival.getDouble("top3Rate"), rival.getDouble("averageRank")));
        assertEquals(0.6, target.getDouble("mentionShare"));
        assertEquals(0.4, rival.getDouble("mentionShare"));
        // 推荐率：目标被推荐 2 条（Q1 首推、Q2 排第 3），与 ① 概览的推荐率同一个数；易加油在 Q1 的两次回答里都被推荐
        assertEquals(0.5, target.getDouble("recommendRate"));
        assertEquals(0.5, rival.getDouble("recommendRate"));
        // 只有一个模型时，该模型的数字与合计相同
        JSONObject model = dashboard.getJSONArray("models").getJSONObject(0);
        assertEquals(List.of(6L, "能链 claude"), List.of(model.getLongValue("channelId"), model.getString("channelName")));
        assertEquals(total.getJSONArray("brands"), model.getJSONArray("brands"));
    }

    /** ② 逐题可见度：每道非品牌题在每个模型上问了几次、提到推荐首推各几次，并各留一条可查看的回答；点名题和判定失败的题不列。 */
    @Test
    void shouldListQuestionVisibilityPerQuestionAndModel() {
        JSONArray questions = summarizer.buildSummary(answers(), project, Map.of(), new JSONObject(), "v1").getJSONArray("questionVisibility");

        // 非品牌题 Q1、Q2 各有判定成功的回答；Q5 唯一的回答判定失败，说不出提没提到，不列；Q3、Q4 是点名题
        assertEquals(List.of(1, 2), questions.stream().map(row -> ((JSONObject) row).getInteger("sortOrder")).toList());
        JSONObject first = questions.getJSONObject(0);
        assertEquals("问题1", first.getString("text"));
        assertNull(first.getString("region"));
        // Q1：两次回答，一次首推目标（结果 11）、一次没提到（结果 12）
        JSONObject firstChannel = first.getJSONArray("channels").getJSONObject(0);
        assertEquals(List.of(6L, "能链 claude", 2, 1L, 1L, 1L, 1L, 1, 1), List.of(firstChannel.getLongValue("channelId"), firstChannel.getString("channelName"),
                firstChannel.getIntValue("answers"), firstChannel.getLongValue("mentioned"), firstChannel.getLongValue("recommended"),
                firstChannel.getLongValue("top3"), firstChannel.getLongValue("firstChoice"), firstChannel.getIntValue("rankSum"), firstChannel.getIntValue("rankedAnswers")));
        assertEquals(List.of(12L, 11L), List.of(firstChannel.getLongValue("missedResultId"), firstChannel.getLongValue("mentionedResultId")));
        // Q2：两次都提到；一次被推荐排第 3（算进前三、不算首推），一次只是提到；没有“没提到”的回答可看
        JSONObject secondChannel = questions.getJSONObject(1).getJSONArray("channels").getJSONObject(0);
        assertEquals(List.of(2, 2L, 1L, 1L, 0L, 3, 1), List.of(secondChannel.getIntValue("answers"), secondChannel.getLongValue("mentioned"),
                secondChannel.getLongValue("recommended"), secondChannel.getLongValue("top3"), secondChannel.getLongValue("firstChoice"),
                secondChannel.getIntValue("rankSum"), secondChannel.getIntValue("rankedAnswers")));
        assertNull(secondChannel.get("missedResultId"));
        assertEquals(21L, secondChannel.getLongValue("mentionedResultId"));
    }

    /** ② 逐题可见度·多模型：同一道题每个模型各一行；逐题加起来与 ⓪ 诊断大盘的合计对得上。 */
    @Test
    void shouldKeepQuestionVisibilityConsistentWithDashboardTotal() {
        // 模型 6 的 4 条非品牌回答，加上模型 7 在 Q1 的一条首推
        List<ReportAnswer> answers = new ArrayList<>(answers());
        ReportAnswer other = answer(1, 3, "NON_BRAND", "首选团油", "[{\"name\":\"团油\",\"type\":\"TARGET\",\"recommended\":true,\"rank\":1}]", "[]", null, "SUCCEEDED");
        other.result().setChannelSnapshot("{\"id\":7,\"channelName\":\"千问\",\"modelName\":\"qwen\"}");
        answers.add(other);

        JSONObject summary = summarizer.buildSummary(answers, project, Map.of(), new JSONObject(), "v1");

        JSONArray questions = summary.getJSONArray("questionVisibility");
        assertEquals(List.of(6L, 7L), questions.getJSONObject(0).getJSONArray("channels").stream()
                .map(row -> ((JSONObject) row).getLongValue("channelId")).toList());
        // 逐题、逐模型把回答数和各项次数加起来
        long answerCount = 0, mentioned = 0, recommended = 0, top3 = 0, firstChoice = 0;
        for (Object question : questions) {
            for (Object row : ((JSONObject) question).getJSONArray("channels")) {
                JSONObject channel = (JSONObject) row;
                answerCount += channel.getLongValue("answers");
                mentioned += channel.getLongValue("mentioned");
                recommended += channel.getLongValue("recommended");
                top3 += channel.getLongValue("top3");
                firstChoice += channel.getLongValue("firstChoice");
            }
        }
        JSONObject total = summary.getJSONObject("dashboard").getJSONObject("total");
        JSONObject target = total.getJSONArray("brands").getJSONObject(0);
        assertEquals(total.getLongValue("nonBrandAnswers"), answerCount);
        assertEquals(List.of(target.getDouble("mentionRate"), target.getDouble("recommendRate"), target.getDouble("top3Rate"), target.getDouble("firstChoiceRate")),
                List.of((double) mentioned / answerCount, (double) recommended / answerCount, (double) top3 / answerCount, (double) firstChoice / answerCount));
    }

    /** ⓪ 诊断大盘·合计：把各模型的回答放在一起重新算，不是各模型比率的平均；各模型仍各有一行。 */
    @Test
    void shouldPoolAnswersAcrossModelsForDashboardTotal() {
        // 模型 6：1 条非品牌回答，提到目标；模型 7：3 条非品牌回答，都没提到
        List<ReportAnswer> answers = new ArrayList<>(List.of(answer(1, 1, "NON_BRAND", "推荐团油",
                "[{\"name\":\"团油\",\"type\":\"TARGET\",\"recommended\":true,\"rank\":1}]", "[]", null, "SUCCEEDED")));
        for (int question = 1; question <= 3; question++) {
            ReportAnswer other = answer(question, 1, "NON_BRAND", "没有合适的", "[]", "[]", null, "SUCCEEDED");
            other.result().setChannelSnapshot("{\"id\":7,\"channelName\":\"千问\",\"modelName\":\"qwen\"}");
            answers.add(other);
        }

        JSONObject dashboard = summarizer.buildSummary(answers, project, Map.of(), new JSONObject(), "v1").getJSONObject("dashboard");

        // 合计 1 / 4；按模型比率平均会是 (100% + 0%) / 2
        assertEquals(0.25, dashboard.getJSONObject("total").getJSONArray("brands").getJSONObject(0).getDouble("mentionRate"));
        assertEquals(List.of(1.0, 0.0), dashboard.getJSONArray("models").stream()
                .map(model -> ((JSONObject) model).getJSONArray("brands").getJSONObject(0).getDouble("mentionRate")).toList());
    }

    /** ⓪ 诊断大盘·边界：没有预设竞品时目标独占份额；谁都没被提到、没有被推荐的排名时，份额与平均排名为空而不是 0。 */
    @Test
    void shouldLeaveDashboardShareAndRankEmptyWithoutData() {
        JSONObject alone = summarizer.buildSummary(answers(), JSON.parseObject("{\"name\":\"团油\"}"), Map.of(), new JSONObject(), "v1")
                .getJSONObject("dashboard").getJSONObject("total");
        assertEquals(1, alone.getJSONArray("brands").size());
        assertEquals(1.0, alone.getJSONArray("brands").getJSONObject(0).getDouble("mentionShare"));

        List<ReportAnswer> silent = List.of(answer(1, 1, "NON_BRAND", "没有合适的", "[]", "[]", null, "SUCCEEDED"));
        JSONObject target = summarizer.buildSummary(silent, project, Map.of(), new JSONObject(), "v1")
                .getJSONObject("dashboard").getJSONObject("total").getJSONArray("brands").getJSONObject(0);
        assertEquals(0.0, target.getDouble("mentionRate"));
        assertNull(target.getDouble("mentionShare"));
        assertNull(target.getDouble("averageRank"));
    }

    /** ⓪ 诊断大盘·前三率：判定为首推但没写排名的也算进前三，排第 4 的不算。 */
    @Test
    void shouldCountFirstChoiceWithoutRankAsDashboardTop3() {
        List<ReportAnswer> answers = List.of(
                answer(1, 1, "NON_BRAND", "首选团油", "[{\"name\":\"团油\",\"type\":\"TARGET\",\"recommended\":true,\"strength\":\"FIRST_CHOICE\"}]", "[]", null, "SUCCEEDED"),
                answer(2, 1, "NON_BRAND", "团油排第四", "[{\"name\":\"团油\",\"type\":\"TARGET\",\"recommended\":true,\"rank\":4}]", "[]", null, "SUCCEEDED"));

        JSONObject target = summarizer.buildSummary(answers, project, Map.of(), new JSONObject(), "v1")
                .getJSONObject("dashboard").getJSONObject("total").getJSONArray("brands").getJSONObject(0);

        assertEquals(List.of(0.5, 0.5, 4.0), List.of(target.getDouble("firstChoiceRate"), target.getDouble("top3Rate"), target.getDouble("averageRank")));
    }

    /** ⓪ 诊断大盘·被信任与被喜欢：情感、准确率、卖点只看点名问题；引用的分母是带来源的回答，判定失败的也计入，引用次数按条数累加。 */
    @Test
    void shouldComputeDashboardReputation() {
        List<ReportAnswer> answers = answers();
        answers.get(4).analysis().setDescriptionAccurate(true);
        answers.get(4).analysis().setPoints("[{\"type\":\"SELLING_POINT_COVERED\",\"dimension\":\"加油优惠\",\"quote\":\"优惠多\"}]");
        answers.get(5).analysis().setDescriptionAccurate(false);
        answers.get(0).analysis().setSources("[" + source("https://tuanyou.com/a", "官网", "OWNED") + "," + source("https://tuanyou.com/b", "官网", "OWNED") + "]");
        answers.get(1).analysis().setSources("[" + source("https://zhihu.com/q/2", "知乎", "OTHER") + "]");
        answers.get(6).analysis().setSources("[" + source("https://mp.weixin.qq.com/s/1", "微信公众号", "PUBLISHED") + "]");

        JSONObject reputation = summarizer.buildSummary(answers, project, Map.of(), new JSONObject(), "v1")
                .getJSONObject("dashboard").getJSONObject("total").getJSONObject("reputation");

        assertEquals(List.of(2, 1, 0, 1), List.of(reputation.getIntValue("sentimentAnswers"), reputation.getIntValue("positive"),
                reputation.getIntValue("neutral"), reputation.getIntValue("negative")));
        assertEquals(0.5, reputation.getDouble("positiveRate"));
        assertEquals(0.5, reputation.getDouble("accurateRate"));
        assertEquals(0.5, reputation.getDouble("sellingPointRate"));
        // 3 条回答带来源：一条引用官网 2 次、一条只引用第三方、一条引用我方发布 1 次
        assertEquals(List.of(3, 3), List.of(reputation.getIntValue("sourcedAnswers"), reputation.getIntValue("ownCitations")));
        assertEquals(0.6667, reputation.getDouble("ownCitedRate"));
        assertEquals(0.3333, reputation.getDouble("ownedRate"));
    }

    /** 标了点名题、但问的是别的品牌的回答不算点名题：品牌认知和大盘的口碑数字都和没有这条回答时一样，样本说明里给出条数。 */
    @Test
    void shouldLeaveBrandQuestionAboutAnotherBrandOutOfBrandPerception() {
        List<ReportAnswer> answers = new ArrayList<>(answers());
        // 只问竞品却标成点名题：判定即使给了情感、正面评价和卖点，说的也是竞品
        ReportAnswer rivalNamed = answer(8, 1, "BRAND", "易加油优惠多", "[{\"name\":\"易加油\",\"type\":\"COMPETITOR\",\"recommended\":true,\"rank\":1}]",
                "[{\"type\":\"POSITIVE\",\"dimension\":\"优惠\",\"quote\":\"优惠多\"},{\"type\":\"SELLING_POINT_COVERED\",\"dimension\":\"优惠\",\"quote\":\"优惠多\"}]",
                "POSITIVE", "SUCCEEDED");
        rivalNamed.result().setQuestionSnapshot("{\"text\":\"易加油怎么样\",\"brandScope\":\"BRAND\",\"intent\":\"AWARENESS\"}");
        answers.add(rivalNamed);

        JSONObject summary = summarizer.buildSummary(answers, project, Map.of(), new JSONObject(), "v1");
        JSONObject baseline = summarizer.buildSummary(answers(), project, Map.of(), new JSONObject(), "v1");

        assertEquals(List.of(1, 0), List.of(summary.getJSONObject("sample").getIntValue("offTargetBrandAnswers"),
                summary.getJSONObject("sample").getIntValue("offTargetComparisonAnswers")));
        assertEquals(0, baseline.getJSONObject("sample").getIntValue("offTargetBrandAnswers"));
        assertEquals(8, summary.getJSONObject("sample").getIntValue("validAnswers"));
        assertEquals(baseline.getJSONObject("brand").getJSONArray("models"), summary.getJSONObject("brand").getJSONArray("models"));
        assertTrue(summary.getJSONObject("brand").getJSONArray("positives").isEmpty());
        assertTrue(summary.getJSONObject("brand").getJSONArray("sellingPoints").isEmpty());
        assertEquals(baseline.getJSONArray("models").getJSONObject(0).getDouble("brandPositiveRate"),
                summary.getJSONArray("models").getJSONObject(0).getDouble("brandPositiveRate"));
        assertEquals(baseline.getJSONObject("dashboard").getJSONObject("total").getJSONObject("reputation"),
                summary.getJSONObject("dashboard").getJSONObject("total").getJSONObject("reputation"));
    }

    /**
     * 问题里没有目标的对比题仍是对比题，推荐份额照常统计；其中的维度胜负逐条核对：
     * 概括或原文点到了目标的是在说目标，赢和输都保留（输的还会成为规则问题）；只说竞品之间谁强谁弱的不记到目标头上，条数单独给出。
     */
    @Test
    void shouldKeepDimensionResultsAboutTargetAndExcludeOnesBetweenCompetitors() {
        // 两个竞品之间的比较：胜负说的是易加油比小桔加油强，和目标无关
        ReportAnswer rivalsCompared = answer(1, 1, "COMPARISON", "易加油覆盖更多", "[{\"name\":\"易加油\",\"type\":\"COMPETITOR\",\"recommended\":true,\"rank\":1}]",
                "[{\"type\":\"DIMENSION_RESULT\",\"brand\":\"易加油\",\"dimension\":\"覆盖\",\"outcome\":\"WIN\",\"content\":\"易加油的覆盖比小桔加油多\",\"quote\":\"易加油覆盖更多\"}]",
                null, "SUCCEEDED");
        rivalsCompared.result().setQuestionSnapshot("{\"text\":\"易加油和小桔加油哪个覆盖多\",\"brandScope\":\"COMPARISON\",\"intent\":\"COMPARISON\"}");
        // 两类产品之间的比较：回答把目标点名归入其中一类，判定的概括或原文点到了目标
        ReportAnswer categoriesCompared = answer(2, 1, "COMPARISON", "独立平台如团油更便宜，油企自有服务更稳",
                "[{\"name\":\"团油\",\"type\":\"TARGET\",\"recommended\":true,\"strength\":\"WITH_RESERVATION\"},{\"name\":\"易加油\",\"type\":\"COMPETITOR\",\"recommended\":true}]",
                "[{\"type\":\"DIMENSION_RESULT\",\"brand\":\"易加油\",\"dimension\":\"稳定性\",\"outcome\":\"LOSE\",\"content\":\"团油所属的独立平台稳定性不如油企自有服务\",\"quote\":\"油企自有服务更稳\"},"
                        + "{\"type\":\"DIMENSION_RESULT\",\"brand\":\"易加油\",\"dimension\":\"到手价\",\"outcome\":\"WIN\",\"content\":\"独立平台通常更便宜\",\"quote\":\"独立平台如团油更便宜\"}]",
                null, "SUCCEEDED");
        categoriesCompared.result().setQuestionSnapshot("{\"text\":\"独立加油平台和油企自有服务哪个省钱\",\"brandScope\":\"COMPARISON\",\"intent\":\"COMPARISON\"}");
        // 问题里点了目标的对比题：比较的一方就是目标，胜负的文字里没写目标也计入
        ReportAnswer targetCompared = answer(3, 1, "COMPARISON", "易加油的油站更多", "[{\"name\":\"易加油\",\"type\":\"COMPETITOR\",\"recommended\":true}]",
                "[{\"type\":\"DIMENSION_RESULT\",\"brand\":\"易加油\",\"dimension\":\"油站数量\",\"outcome\":\"LOSE\",\"quote\":\"易加油的油站更多\"}]", null, "SUCCEEDED");

        JSONObject summary = summarizer.buildSummary(List.of(rivalsCompared, categoriesCompared, targetCompared), project, Map.of(), new JSONObject(), "v1");

        assertEquals(List.of(0, 2), List.of(summary.getJSONObject("sample").getIntValue("offTargetBrandAnswers"),
                summary.getJSONObject("sample").getIntValue("offTargetComparisonAnswers")));
        JSONObject competitor = summary.getJSONObject("competitor");
        assertEquals(List.of("稳定性|0|1", "到手价|1|0", "油站数量|0|1"), competitor.getJSONArray("dimensions").stream().map(JSONObject.class::cast)
                .map(row -> row.getString("dimension") + "|" + row.getIntValue("win") + "|" + row.getIntValue("lose")).toList());
        assertEquals(1, competitor.getIntValue("excludedDimensionResults"));
        // 真实的“输”保留下来，照常成为规则问题
        assertEquals(List.of("对比问题中在「稳定性」上输给竞品", "对比问题中在「油站数量」上输给竞品"), summary.getJSONArray("issues").stream().map(JSONObject.class::cast)
                .filter(issue -> "LOSING_DIMENSION".equals(issue.getString("type"))).map(issue -> issue.getString("title")).toList());
        // 三条对比回答都计入推荐份额：目标被推荐 1 次，易加油被推荐 3 次
        assertEquals(0.25, summary.getJSONArray("models").getJSONObject(0).getDouble("recommendShare"));
    }

    /** 问题原文用别名、夹空格的写法提到目标时仍算问到了目标，判断与方案保存时的校验一致。 */
    @Test
    void shouldTreatAliasWithSpacesAsNamingTarget() {
        ReportAnswer aliasNamed = answer(8, 1, "BRAND", "能链团油不错", "[]", "[]", "POSITIVE", "SUCCEEDED");
        aliasNamed.result().setQuestionSnapshot("{\"text\":\"能 链 团 油靠谱吗\",\"brandScope\":\"BRAND\",\"intent\":\"AWARENESS\"}");

        JSONObject summary = summarizer.buildSummary(List.of(aliasNamed), project, Map.of(), new JSONObject(), "v1");

        assertTrue(summary.getJSONObject("sample").containsKey("offTargetBrandAnswers"));
        assertEquals(0, summary.getJSONObject("sample").getIntValue("offTargetBrandAnswers"));
        assertEquals(1, summary.getJSONObject("brand").getJSONArray("models").getJSONObject(0).getIntValue("brandAnswers"));
    }

    /** @return 规则归类后的一条来源 JSON */
    private String source(String url, String platform, String sourceType) {
        return new JSONObject(true).fluentPut("url", url).fluentPut("title", "标题").fluentPut("platform", platform)
                .fluentPut("sourceType", sourceType).toJSONString();
    }

    /** @return 一个模型的 7 条回答，第 7 条判定失败 */
    private List<ReportAnswer> answers() {
        return List.of(
                answer(1, 1, "NON_BRAND", "首推团油", "[{\"name\":\"团油\",\"type\":\"TARGET\",\"recommended\":true,\"rank\":1,\"strength\":\"FIRST_CHOICE\"},"
                        + "{\"name\":\"易加油\",\"type\":\"COMPETITOR\",\"recommended\":true,\"rank\":2}]", "[]", null, "SUCCEEDED"),
                answer(1, 2, "NON_BRAND", "推荐易加油", "[{\"name\":\"易加油\",\"type\":\"COMPETITOR\",\"recommended\":true,\"rank\":1}]",
                        "[{\"type\":\"SELECTION_CRITERION\",\"dimension\":\"性价比\",\"quote\":\"a\"},{\"type\":\"USER_CONCERN\",\"dimension\":\"油品\",\"quote\":\"b\"}]",
                        null, "SUCCEEDED"),
                answer(2, 1, "NON_BRAND", "也可以用能链团油", "[{\"name\":\"团油\",\"type\":\"TARGET\",\"recommended\":true,\"rank\":3,\"strength\":\"PARALLEL\"}]",
                        "[{\"type\":\"RESERVATION\",\"brand\":\"团油\",\"dimension\":\"价格偏高\",\"quote\":\"c\"},{\"type\":\"SELECTION_CRITERION\",\"dimension\":\"性价比\",\"quote\":\"d\"}]",
                        null, "SUCCEEDED"),
                answer(2, 2, "NON_BRAND", "团油一般", "[{\"name\":\"团油\",\"type\":\"TARGET\",\"recommended\":false,\"strength\":\"PASSING\"}]", "[]", null, "SUCCEEDED"),
                answer(3, 1, "BRAND", "团油不错", "[]", "[]", "POSITIVE", "SUCCEEDED"),
                answer(4, 1, "BRAND", "团油有套路", "[]", "[]", "NEGATIVE", "SUCCEEDED"),
                answer(5, 1, "NON_BRAND", "团油", null, null, null, "FAILED"));
    }

    /**
     * @return 指定问题、采样、分组与判定内容的一条回答
     */
    private ReportAnswer answer(int question, int repeat, String brandScope, String text, String brands, String points, String sentiment, String status) {
        var result = new GeoDiagnosisTaskResultEntity();
        result.setId((long) (question * 10 + repeat));
        result.setQuestionSortOrder(question);
        result.setRepeatIndex(repeat);
        result.setAnswerText(text);
        result.setCitations("[]");
        result.setChannelSnapshot("{\"id\":6,\"channelName\":\"能链 claude\",\"modelName\":\"claude\"}");
        // 点名题、对比题的问题原文要出现目标名称才算数，夹具里统一带上；非品牌题不能出现
        String questionText = ("NON_BRAND".equals(brandScope) ? "" : "团油") + "问题" + question;
        result.setQuestionSnapshot("{\"text\":\"" + questionText + "\",\"brandScope\":\"" + brandScope + "\",\"intent\":\"RECOMMENDATION\"}");
        var analysis = new GeoDiagnosisReportResultAnalysisEntity();
        analysis.setStatus(status);
        analysis.setBrands(brands);
        analysis.setPoints(points);
        analysis.setBrandSentiment(sentiment);
        return new ReportAnswer(analysis, result);
    }

    /** @return 按 Spring 注入关系手工组装的汇总器：入口类加各页签的汇总类，均使用真实实现；⑦ 地域报告的测试也用它 */
    static ReportSummarizer summarizer() {
        var ruleAnalyzer = new ResultRuleAnalyzer();
        var ranking = new ReportDimensionRanking();
        ReflectionTestUtils.setField(ranking, "resultRuleAnalyzer", ruleAnalyzer);
        var overview = new ReportOverviewSummarizer();
        var visibility = new ReportVisibilitySummarizer();
        ReflectionTestUtils.setField(visibility, "reportDimensionRanking", ranking);
        var brand = new ReportBrandSummarizer();
        ReflectionTestUtils.setField(brand, "reportDimensionRanking", ranking);
        var competitor = new ReportCompetitorSummarizer();
        ReflectionTestUtils.setField(competitor, "resultRuleAnalyzer", ruleAnalyzer);
        ReflectionTestUtils.setField(competitor, "reportDimensionRanking", ranking);
        var source = new ReportSourceSummarizer();
        ReflectionTestUtils.setField(source, "reportDimensionRanking", ranking);
        var region = new ReportRegionSummarizer();
        ReflectionTestUtils.setField(region, "resultRuleAnalyzer", ruleAnalyzer);
        ReflectionTestUtils.setField(region, "reportDimensionRanking", ranking);
        ReflectionTestUtils.setField(region, "reportOverviewSummarizer", overview);
        ReflectionTestUtils.setField(region, "reportCompetitorSummarizer", competitor);
        ReflectionTestUtils.setField(region, "reportBrandSummarizer", brand);

        var dashboard = new ReportDashboardSummarizer();
        ReflectionTestUtils.setField(dashboard, "resultRuleAnalyzer", ruleAnalyzer);

        var summarizer = new ReportSummarizer();
        ReflectionTestUtils.setField(summarizer, "reportDashboardSummarizer", dashboard);
        ReflectionTestUtils.setField(summarizer, "resultRuleAnalyzer", ruleAnalyzer);
        ReflectionTestUtils.setField(summarizer, "diagnosisTaskSnapshots", new DiagnosisTaskSnapshots());
        ReflectionTestUtils.setField(summarizer, "reportOverviewSummarizer", overview);
        ReflectionTestUtils.setField(summarizer, "reportRegionSummarizer", region);
        ReflectionTestUtils.setField(summarizer, "reportVisibilitySummarizer", visibility);
        ReflectionTestUtils.setField(summarizer, "reportBrandSummarizer", brand);
        ReflectionTestUtils.setField(summarizer, "reportCompetitorSummarizer", competitor);
        ReflectionTestUtils.setField(summarizer, "reportSourceSummarizer", source);
        ReflectionTestUtils.setField(summarizer, "reportIssueSummarizer", new ReportIssueSummarizer());
        return summarizer;
    }
}
