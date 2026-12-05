package org.huangry.colorful.geo.diagnosis.domain.service.report.content.summary;

import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;

import static org.huangry.colorful.geo.diagnosis.domain.service.report.content.summary.ReportMetrics.countMatching;
import static org.huangry.colorful.geo.diagnosis.domain.service.report.content.summary.ReportMetrics.groupByChannel;

/**
 * <pre>
 * 诊断报告 ② 可见度与推荐的统计：目标被怎么推荐、用户在意什么，以及每道题上目标有没有被提到
 *
 * 负责：
 * - 推荐强度分布：各模型在非品牌问题里提到目标时，首推、强推、并列等各有多少条
 * - 保留意见、用户选择标准、用户顾虑三个维度排行
 * - 逐题可见度：每道非品牌题在每个模型上问了几次，其中提到、推荐、进前三、首推目标各几次，并各留一条可以查看的回答；
 *   ⓪ 诊断大盘的提及率、首推率等卡片点进来看的就是它
 *
 * 核心入口：
 * - buildVisibility(...)：ReportSummarizer 在报告第 2 段统计步骤里调用，结果直接并入 summary
 *
 * 约束：
 * - 纯计算，不调用模型、不访问数据库
 * - 只统计判定成功的回答
 * - 逐题可见度的提到、推荐、首推、前三与 ⓪ 诊断大盘、① 概览用同一套判断（见 ReportAnswerFacts），逐题加起来等于大盘的合计
 *
 * 不负责：
 * - 各模型的提及率、推荐率等核心指标（ReportOverviewSummarizer，① 概览与 ② 的第一张表共用）
 * - 目标与竞品合在一起的被看见数字（ReportDashboardSummarizer）
 * </pre>
 */
@Component
public class ReportVisibilitySummarizer {
    @Resource
    private ReportDimensionRanking reportDimensionRanking;

    /**
     * ② 可见度与推荐：推荐强度分布、保留意见与用户关注点排行、逐题可见度；各模型核心指标在 ① 概览中计算。
     * @param judged 判定成功的回答
     * @param targetNames 目标名称与别名，保留意见只统计针对目标的
     * @param dimensionMapping 维度归一映射
     * @return strength、reservations、criteria、concerns、questionVisibility 五个字段，直接并入 summary
     */
    public JSONObject buildVisibility(List<ReportAnswerFacts> judged, List<String> targetNames, Map<String, String> dimensionMapping) {
        return new JSONObject(true)
                .fluentPut("strength", listStrengthDistribution(judged))
                // 保留意见看所有问题里针对目标的缺点；选择标准与顾虑只看非品牌且没提到目标的回答，反映用户自己在意什么
                .fluentPut("reservations", reportDimensionRanking.listDimensionRanking(judged, fact -> true, "RESERVATION", targetNames, dimensionMapping))
                .fluentPut("criteria", reportDimensionRanking.listDimensionRanking(judged, fact -> fact.isNonBrandQuestion() && !fact.mentioned(),
                        "SELECTION_CRITERION", null, dimensionMapping))
                .fluentPut("concerns", reportDimensionRanking.listDimensionRanking(judged, fact -> fact.isNonBrandQuestion() && !fact.mentioned(),
                        "USER_CONCERN", null, dimensionMapping))
                .fluentPut("questionVisibility", listQuestionVisibility(judged));
    }

    /**
     * 推荐强度分布：各模型在非品牌问题中提到目标的回答里，各强度的回答数。
     * <p>点名与对比问题本身带着目标品牌，回答必然提到目标，强度不能反映模型的主动推荐，因此不计入。</p>
     * @param judged 判定成功的回答
     * @return 每个模型一行，distribution 为强度到数量的映射
     */
    private JSONArray listStrengthDistribution(List<ReportAnswerFacts> judged) {
        JSONArray rows = new JSONArray();
        for (List<ReportAnswerFacts> channelFacts : groupByChannel(judged).values()) {
            Map<String, Long> distribution = new TreeMap<>(channelFacts.stream()
                    .filter(ReportAnswerFacts::isNonBrandQuestion)
                    .filter(fact -> fact.target() != null && fact.target().getString("strength") != null)
                    .collect(Collectors.groupingBy(fact -> fact.target().getString("strength"), Collectors.counting())));
            rows.add(new JSONObject(true)
                    .fluentPut("channelId", channelFacts.get(0).channelId())
                    .fluentPut("channelName", channelFacts.get(0).channelName())
                    .fluentPut("distribution", distribution));
        }
        return rows;
    }

    /**
     * 逐题可见度：每道非品牌题在每个模型上的结果，页面用它回答“哪些题没提到目标、哪些题首推了目标”。
     * <p>一道题的回答全部判定失败时，说不出提没提到，这道题不列出；所以这里的题数可能少于大盘的非品牌题数。</p>
     * @param judged 判定成功的回答
     * @return 每道题一行，按问题序号排：sortOrder（问题序号）、text（问题原文）、region（问题面向的地域，不分地域时为 null）、
     *         channels（每个模型一行，字段见 {@link #buildQuestionChannelRow}）
     */
    private JSONArray listQuestionVisibility(List<ReportAnswerFacts> judged) {
        // 1. 取非品牌回答，按题分组，题按序号从小到大
        Map<Integer, List<ReportAnswerFacts>> byQuestion = judged.stream().filter(ReportAnswerFacts::isNonBrandQuestion)
                .collect(Collectors.groupingBy(ReportAnswerFacts::questionSortOrder, TreeMap::new, Collectors.toList()));
        JSONArray rows = new JSONArray();
        for (List<ReportAnswerFacts> questionFacts : byQuestion.values()) {
            // 2. 一道题里再按模型分组，每个模型算一行
            JSONArray channels = new JSONArray();
            for (List<ReportAnswerFacts> channelFacts : groupByChannel(questionFacts).values()) {
                channels.add(buildQuestionChannelRow(channelFacts));
            }
            // 3. 题目本身的信息取这道题的任意一条回答，同一道题的原文和地域都相同
            ReportAnswerFacts first = questionFacts.get(0);
            rows.add(new JSONObject(true)
                    .fluentPut("sortOrder", first.questionSortOrder())
                    .fluentPut("text", first.questionText())
                    .fluentPut("region", first.region())
                    .fluentPut("channels", channels));
        }
        return rows;
    }

    /**
     * 一道题在一个模型上的结果：问了几次，提到、推荐、进前三、首推目标各几次。
     * @param channelFacts 同一道题、同一个模型的判定成功的回答，至少一条
     * @return channelId、channelName、answers（回答数）、mentioned、recommended、top3、firstChoice（各自的回答数）、
     *         rankSum 与 rankedAnswers（被推荐且有明确排名的回答的排名之和与条数，页面把各模型的加起来再相除得平均排名）、
     *         missedResultId（一条没提到目标的回答的诊断结果 ID，供页面查看原文；每条都提到时为 null）、
     *         mentionedResultId（一条提到目标的回答的诊断结果 ID；每条都没提到时为 null）
     */
    private JSONObject buildQuestionChannelRow(List<ReportAnswerFacts> channelFacts) {
        ReportAnswerFacts first = channelFacts.get(0);
        List<Integer> ranks = channelFacts.stream().map(fact -> ReportAnswerFacts.rankWhenRecommended(fact.target()))
                .filter(Objects::nonNull).toList();
        return new JSONObject(true)
                .fluentPut("channelId", first.channelId())
                .fluentPut("channelName", first.channelName())
                .fluentPut("answers", channelFacts.size())
                .fluentPut("mentioned", countMatching(channelFacts, ReportAnswerFacts::mentioned))
                .fluentPut("recommended", countMatching(channelFacts, ReportAnswerFacts::isTargetRecommended))
                .fluentPut("top3", countMatching(channelFacts, fact -> ReportAnswerFacts.isTop3(fact.target())))
                .fluentPut("firstChoice", countMatching(channelFacts, ReportAnswerFacts::isTargetFirstChoice))
                .fluentPut("rankSum", ranks.stream().mapToInt(Integer::intValue).sum())
                .fluentPut("rankedAnswers", ranks.size())
                .fluentPut("missedResultId", findResultId(channelFacts, false))
                .fluentPut("mentionedResultId", findResultId(channelFacts, true));
    }

    /**
     * 在一组回答里找一条提到（或没提到）目标的，取它的诊断结果 ID。
     * @param channelFacts 同一道题、同一个模型的回答
     * @param mentioned true 找提到目标的，false 找没提到的
     * @return 按回答顺序找到的第一条的诊断结果 ID；没有这样的回答时为 null
     */
    private Long findResultId(List<ReportAnswerFacts> channelFacts, boolean mentioned) {
        return channelFacts.stream().filter(fact -> fact.mentioned() == mentioned)
                .map(fact -> fact.answer().result().getId()).findFirst().orElse(null);
    }
}
