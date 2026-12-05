package org.huangry.colorful.geo.presentation.mcp;

import com.alibaba.fastjson.JSONObject;
import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import jakarta.annotation.Resource;
import org.huangry.colorful.geo.application.diagnosis.DiagnosisReportBusiness;
import org.huangry.colorful.geo.application.diagnosis.model.DiagnosisReportResponse;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * <pre>
 * 诊断报告模块开放给 agent 的 MCP 工具：查报告列表，按部分读取报告内容，生成报告，暂停或完成后继续处理
 *
 * 负责：
 * - list_diagnosis_reports：与诊断报告页同一条查询，不含报告内容
 * - get_diagnosis_report：读取报告详情，只保留 agent 指定的部分；不指定时只给诊断大盘、概览和优化建议
 * - create_diagnosis_report、continue_diagnosis_report：与诊断报告页的“生成报告”“重判失败的回答”“重新生成报告内容”
 *   “忽略失败继续”同一个用例，立即返回，后台执行；返回时不带报告内容，内容用 get_diagnosis_report 读取
 *
 * 核心入口：
 * - listTools()：McpServerConfig 启动时收集
 *
 * 约束：
 * - 报告内容（summary）整份最大约 20 万字，其中地域报告约 11 万字（本机数据 2026-12-03），整份交给 agent 会占满它的上下文，
 *   所以按部分读取；部分名就是 summary 的键，对应页面页签见 diagnosis-report-view.js 的 DiagnosisReportView.tabs
 * - 生成和继续处理会让后台调用判定模型、产生费用；“重新生成报告内容”会替换原有内容，标注为破坏性
 *
 * 不负责：
 * - 报告的生成、各状态下可做哪些操作的判断与读取（DiagnosisReportBusiness 与后台执行器）
 * </pre>
 */
@Component
public class DiagnosisReportMcpTools implements McpToolProvider {
    private static final List<String> REPORT_STATUSES = List.of("PENDING", "RUNNING", "PAUSED", "SUCCEEDED", "FAILED");
    /** 暂停或完成后的三种继续处理，与诊断报告页的三个按钮一一对应。 */
    private static final List<String> REPORT_ACTIONS = List.of("REJUDGE_FAILED", "REGENERATE_CONTENT", "SKIP_FAILURES");
    /** 历次诊断的大盘趋势不在 summary 里，是报告详情的单独字段，也按部分名读取。 */
    private static final String DASHBOARD_TREND = "dashboardTrend";
    /** 可读取的部分及写给 agent 的含义，顺序即页面页签顺序。 */
    private static final Map<String, String> SECTIONS = sections();
    /** 不指定部分时返回的：诊断大盘、概览和优化建议，合计约 2 万字以内。 */
    private static final List<String> DEFAULT_SECTIONS = List.of("dashboard", "sample", "models", "advice", "issues");

    @Resource
    private DiagnosisReportBusiness diagnosisReportBusiness;
    @Resource
    private McpToolSupport toolSupport;

    /** @return 诊断报告模块的工具 */
    @Override
    public List<McpStatelessServerFeatures.SyncToolSpecification> listTools() {
        return List.of(
                toolSupport.tool("list_diagnosis_reports",
                        "分页查询诊断报告，最新的在前。诊断报告由一轮诊断任务生成：先逐条判定每个回答，再写统计、优化建议和地域策略。"
                                + "返回报告 ID、所属任务、状态、所处阶段、进度和时间，不含报告内容；读内容用 get_diagnosis_report。",
                        McpToolSchema.object()
                                .optionalId("diagnosisTaskId", "只看这个诊断任务的报告；不填看全部")
                                .optionalEnum("status", "只看这个状态的报告：PENDING 排队中、RUNNING 生成中、PAUSED 有失败已暂停（等用户重试或忽略）、"
                                        + "SUCCEEDED 完成、FAILED 失败；不填看全部", REPORT_STATUSES)
                                .paging(),
                        arguments -> diagnosisReportBusiness.listReports(arguments.optionalId("diagnosisTaskId"),
                                arguments.optionalString("status"), arguments.page(), arguments.pageSize())),
                toolSupport.tool("get_diagnosis_report",
                        "读取一份诊断报告：状态、阶段、进度、报告语言，以及 summary 里指定的部分。报告内容很长，按部分读取；"
                                + "不指定 sections 时返回 dashboard、sample、models、advice、issues。各部分：" + describeSections()
                                + "。报告未完成时 summary 可能为空。",
                        McpToolSchema.object()
                                .requiredId("reportId", "诊断报告 ID，从 list_diagnosis_reports 取得")
                                .optionalEnumArray("sections", "要读取的部分，可多选；不填返回 dashboard、sample、models、advice、issues",
                                        List.copyOf(SECTIONS.keySet())),
                        arguments -> selectSections(diagnosisReportBusiness.getReport(arguments.requiredId("reportId")),
                                arguments.optionalStringList("sections"))),
                toolSupport.writeTool("create_diagnosis_report",
                        "为一个已结束的诊断任务生成报告，立即返回报告（状态 PENDING），后台执行：先逐条判定每个有效回答（每条调用一次判定模型），"
                                + "再写统计、优化建议和地域策略（再调用几次模型），有费用，发起前先和用户确认。任务需已结束且有有效回答；"
                                + "同一任务同时只能有一份报告在生成。之后用 get_diagnosis_report 查进度和读内容。",
                        McpToolSchema.object()
                                .requiredId("diagnosisTaskId", "诊断任务 ID，任务状态需为 SUCCEEDED 或 PARTIAL_FAILED")
                                .optionalString("reportLanguage", "报告语言，模型写的分析内容用这种语言，如“中文”“英语”；不填为中文", 50),
                        false,
                        arguments -> withoutContent(diagnosisReportBusiness.createReport(
                                arguments.requiredId("diagnosisTaskId"), arguments.optionalString("reportLanguage")))),
                toolSupport.writeTool("continue_diagnosis_report",
                        "继续处理一份已暂停（PAUSED）或已完成（SUCCEEDED）的报告，三选一：REJUDGE_FAILED 重判没判定成功的回答"
                                + "（已暂停或已完成的报告可用，成功的保留，重判后接着生成内容，会调用模型）；REGENERATE_CONTENT 重新生成报告内容"
                                + "（停在内容段的已暂停报告或已完成报告可用，判定结果不动，原有内容会被替换，会调用模型）；SKIP_FAILURES 忽略失败继续"
                                + "（只对已暂停报告可用：判定段失败的回答不计入指标、进入内容段；内容段按已生成的内容直接完成，失败部分显示为生成失败）。"
                                + "立即返回，后台执行，用 get_diagnosis_report 查进度。",
                        McpToolSchema.object()
                                .requiredId("reportId", "诊断报告 ID")
                                .requiredEnum("action", "操作：REJUDGE_FAILED、REGENERATE_CONTENT、SKIP_FAILURES，含义见工具说明", REPORT_ACTIONS),
                        true,
                        arguments -> withoutContent(continueReport(arguments.requiredId("reportId"), arguments.requiredString("action")))));
    }

    /**
     * 按操作调用对应的报告用例。
     *
     * @param reportId 诊断报告 ID
     * @param action 操作，已由入参格式限定为三种之一
     * @return 处理后的报告
     * @throws IllegalArgumentException 报告当前状态不能做这个操作（原因由业务给出）
     */
    private DiagnosisReportResponse continueReport(long reportId, String action) {
        return switch (action) {
            case "REJUDGE_FAILED" -> diagnosisReportBusiness.rejudgeReport(reportId);
            case "REGENERATE_CONTENT" -> diagnosisReportBusiness.regenerateReportContent(reportId);
            case "SKIP_FAILURES" -> diagnosisReportBusiness.skipReportFailures(reportId);
            default -> throw new IllegalArgumentException("操作只能是 REJUDGE_FAILED、REGENERATE_CONTENT 或 SKIP_FAILURES");
        };
    }

    /**
     * 写操作返回的报告去掉内容和趋势，只留状态、阶段与进度；内容用 get_diagnosis_report 按部分读取。
     *
     * @param report 报告详情
     * @return 不含 summary 和 dashboardTrend 的报告副本
     */
    private DiagnosisReportResponse withoutContent(DiagnosisReportResponse report) {
        return new DiagnosisReportResponse(report.id(), report.diagnosisTaskId(), report.planName(), report.projectName(),
                report.status(), report.stage(), report.progress(), report.contentProgress(), report.judgeChannel(),
                report.promptVersion(), report.reportLanguage(), null, null,
                report.errorMessage(), report.createdAt(), report.startedAt(), report.finishedAt());
    }

    /**
     * 只保留指定的部分，其余字段原样返回；指定了报告里没有的部分时跳过（早期报告缺少较新的部分）。
     *
     * @param report 报告详情
     * @param requested agent 指定的部分，不填时为 null
     * @return 只含指定部分的报告副本
     */
    private DiagnosisReportResponse selectSections(DiagnosisReportResponse report, List<String> requested) {
        List<String> sections = requested == null || requested.isEmpty() ? DEFAULT_SECTIONS : requested;
        JSONObject summary = null;
        if (report.summary() != null) {
            summary = new JSONObject(new LinkedHashMap<>());
            for (String section : sections) {
                if (report.summary().containsKey(section)) {
                    summary.put(section, report.summary().get(section));
                }
            }
        }
        return new DiagnosisReportResponse(report.id(), report.diagnosisTaskId(), report.planName(), report.projectName(),
                report.status(), report.stage(), report.progress(), report.contentProgress(), report.judgeChannel(),
                report.promptVersion(), report.reportLanguage(), summary,
                sections.contains(DASHBOARD_TREND) ? report.dashboardTrend() : null,
                report.errorMessage(), report.createdAt(), report.startedAt(), report.finishedAt());
    }

    /** @return 工具说明里的部分清单，如“dashboard 诊断大盘……” */
    private static String describeSections() {
        StringBuilder text = new StringBuilder();
        SECTIONS.forEach((name, meaning) -> text.append(text.isEmpty() ? "" : "；").append(name).append(" ").append(meaning));
        return text.toString();
    }

    /** @return 可读取的部分及含义；含义按页面页签写，地域报告注明体积大 */
    private static Map<String, String> sections() {
        Map<String, String> sections = new LinkedHashMap<>();
        sections.put("dashboard", "诊断大盘：总体指标与要点");
        sections.put("sample", "诊断概览：样本量、判定渠道、搜索与引用情况");
        sections.put("models", "各模型的提及率、推荐率、首推率等");
        sections.put("strength", "各模型推荐目标的强度");
        sections.put("questionVisibility", "逐题可见度（较新的报告才有）");
        sections.put("reservations", "目标被推荐时附带的缺点");
        sections.put("criteria", "没提到目标的回答强调的选择标准");
        sections.put("concerns", "没提到目标的回答提醒的顾虑");
        sections.put("brand", "品牌认知：正负面、事实错误、卖点");
        sections.put("competitor", "竞品对比");
        sections.put("source", "引用来源与内容缺口");
        sections.put("advice", "优化建议：主要发现与建议");
        sections.put("issues", "规则统计出的问题清单，是优化建议的依据");
        sections.put("region", "地域报告：各地域的机会与策略，体积很大，需要时才读");
        sections.put(DASHBOARD_TREND, "历次诊断的大盘趋势");
        return sections;
    }
}
