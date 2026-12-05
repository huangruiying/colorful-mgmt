package org.huangry.colorful.geo.mcp.presentation;

import com.alibaba.fastjson.JSONObject;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.huangry.colorful.geo.content.application.ContentOptimizationBusiness;
import org.huangry.colorful.geo.content.application.ContentPublishBusiness;
import org.huangry.colorful.geo.content.application.model.CreateContentOptimizationRecordRequest;
import org.huangry.colorful.geo.diagnosis.application.DiagnosisPlanBusiness;
import org.huangry.colorful.geo.diagnosis.application.DiagnosisReportBusiness;
import org.huangry.colorful.geo.diagnosis.application.DiagnosisTaskBusiness;
import org.huangry.colorful.geo.diagnosis.application.model.CreateDiagnosisTaskRequest;
import org.huangry.colorful.geo.diagnosis.application.model.DiagnosisQuestion;
import org.huangry.colorful.geo.diagnosis.application.model.DiagnosisReportResponse;
import org.huangry.colorful.geo.diagnosis.application.model.DiagnosisTaskResponse;
import org.huangry.colorful.geo.diagnosis.application.model.SaveDiagnosisPlanRequest;
import org.huangry.colorful.geo.project.application.ProjectBusiness;
import org.huangry.colorful.geo.project.application.model.CreateProjectRequest;
import org.huangry.colorful.geo.project.application.model.ProjectInfoResponse;
import org.huangry.colorful.geo.content.domain.model.ContentOptimizationReference;
import org.huangry.colorful.geo.common.enums.content.ContentOptimizationStrategy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 第 3 步写工具经真实 MCP 传输的契约：标注为非只读、覆盖类标注为破坏性；参数逐个转给业务；
 * 写操作返回的任务与报告去掉快照和内容；业务拒绝与内容优化被拒返回中文原因；入参格式不允许的值不进业务。
 */
class McpWriteToolsTest {
    private static final LocalDateTime TIME = LocalDateTime.of(2026, 12, 3, 10, 0);
    private final ObjectMapper json = Jackson2ObjectMapperBuilder.json().build();
    private final ProjectBusiness projectBusiness = mock(ProjectBusiness.class);
    private final DiagnosisPlanBusiness planBusiness = mock(DiagnosisPlanBusiness.class);
    private final DiagnosisTaskBusiness taskBusiness = mock(DiagnosisTaskBusiness.class);
    private final DiagnosisReportBusiness reportBusiness = mock(DiagnosisReportBusiness.class);
    private final ContentOptimizationBusiness optimizationBusiness = mock(ContentOptimizationBusiness.class);
    private McpTestClient client;

    @BeforeEach
    void setUp() {
        McpToolSupport toolSupport = McpTestClient.toolSupport(json);
        ContentMcpTools contentTools = provider(new ContentMcpTools(), toolSupport, "contentOptimizationBusiness", optimizationBusiness);
        ReflectionTestUtils.setField(contentTools, "contentPublishBusiness", mock(ContentPublishBusiness.class));
        client = new McpTestClient(json, List.of(
                provider(new ProjectMcpTools(), toolSupport, "projectBusiness", projectBusiness),
                provider(new DiagnosisPlanMcpTools(), toolSupport, "diagnosisPlanBusiness", planBusiness),
                provider(new DiagnosisTaskMcpTools(), toolSupport, "diagnosisTaskBusiness", taskBusiness),
                provider(new DiagnosisReportMcpTools(), toolSupport, "diagnosisReportBusiness", reportBusiness),
                contentTools));
    }

    @AfterEach
    void tearDown() {
        client.close();
    }

    /** 7 个写工具都标为非只读；整份覆盖方案、清空失败记录重跑、替换报告内容的标为破坏性，其余不是。 */
    @Test
    void shouldAnnotateWriteToolsAndDestructiveOnes() throws Exception {
        Map<String, Boolean> destructiveByWriteTool = new HashMap<>();
        for (JsonNode tool : client.post("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}").at("/result/tools")) {
            if (!tool.at("/annotations/readOnlyHint").asBoolean()) {
                destructiveByWriteTool.put(tool.at("/name").asText(), tool.at("/annotations/destructiveHint").asBoolean());
            }
        }
        assertEquals(Map.of("create_project", false, "save_diagnosis_plan", true, "start_diagnosis_task", false,
                "restart_diagnosis_task", true, "create_diagnosis_report", false, "continue_diagnosis_report", true,
                "optimize_content", false), destructiveByWriteTool);
    }

    /** 新建项目把每个字段原样交给业务，不填的列表为 null（业务按空处理）。 */
    @Test
    void shouldPassProjectFieldsToBusiness() throws Exception {
        ArgumentCaptor<CreateProjectRequest> request = ArgumentCaptor.forClass(CreateProjectRequest.class);
        ProjectInfoResponse created = new ProjectInfoResponse();
        created.setId(21L);
        when(projectBusiness.createProject(request.capture())).thenReturn(created);

        JsonNode project = client.callToolForJson("create_project", "{\"name\":\"船亿\",\"websiteUrl\":\"https://example.invalid\","
                + "\"industry\":\"航运\",\"coreFeatures\":\"订舱\",\"targetAudience\":\"外贸企业\",\"competitors\":[\"甲\",\"乙\"],"
                + "\"targetMarket\":\"东南亚\"}");

        assertEquals(21, project.at("/id").asInt());
        CreateProjectRequest value = request.getValue();
        assertEquals("船亿", value.getName());
        assertEquals("航运", value.getIndustry());
        assertEquals(List.of("甲", "乙"), value.getCompetitors());
        assertEquals("东南亚", value.getTargetMarket());
        assertNull(value.getAliases());
    }

    /** 保存方案：不带 planId 时新建，带 planId 时覆盖；渠道 ID 与问题对象转成业务模型。 */
    @Test
    void shouldCreateOrOverwritePlanWithConvertedQuestions() throws Exception {
        String plan = "\"name\":\"方案\",\"projectId\":3,\"repeatCount\":2,\"channelIds\":[5,6],\"questions\":[{\"text\":\"哪款好用\","
                + "\"source\":\"GENERATED\",\"intent\":\"RECOMMENDATION\",\"brandScope\":\"NON_BRAND\",\"language\":\"中文\",\"region\":\"美国\"}]";

        client.callTool("save_diagnosis_plan", "{" + plan + "}");
        client.callTool("save_diagnosis_plan", "{\"planId\":7," + plan + "}");

        ArgumentCaptor<SaveDiagnosisPlanRequest> request = ArgumentCaptor.forClass(SaveDiagnosisPlanRequest.class);
        verify(planBusiness).savePlan(eq(null), request.capture());
        verify(planBusiness).savePlan(eq(7L), any());
        SaveDiagnosisPlanRequest value = request.getValue();
        assertEquals(List.of(5L, 6L), value.channelIds());
        assertEquals(2, value.repeatCount());
        assertEquals(new DiagnosisQuestion("哪款好用", DiagnosisQuestion.Source.GENERATED, DiagnosisQuestion.Intent.RECOMMENDATION,
                DiagnosisQuestion.BrandScope.NON_BRAND, "中文", "美国"), value.questions().get(0));
    }

    /** 发起诊断按方案 ID 和提交标识调用业务，重跑按任务 ID；返回的任务都去掉冻结快照。 */
    @Test
    void shouldStartAndRestartTaskWithoutSnapshot() throws Exception {
        DiagnosisTaskResponse task = new DiagnosisTaskResponse(9L, 2L, "方案", 1L, "项目", "PENDING",
                new DiagnosisTaskResponse.ProgressResponse(4, 4, 0, 0, 0), List.of(), new JSONObject(Map.of("questions", "很长")),
                TIME, null, null);
        when(taskBusiness.createTask(new CreateDiagnosisTaskRequest(2L, "req-1"))).thenReturn(task);
        when(taskBusiness.restartTask(9L)).thenReturn(task);

        JsonNode started = client.callToolForJson("start_diagnosis_task", "{\"planId\":2,\"requestId\":\"req-1\"}");
        JsonNode restarted = client.callToolForJson("restart_diagnosis_task", "{\"taskId\":9}");

        assertEquals("PENDING", started.at("/status").asText());
        assertTrue(started.at("/snapshot").isMissingNode());
        assertTrue(restarted.at("/snapshot").isMissingNode());
    }

    /** 生成报告带上报告语言；三种继续处理分别调用对应用例；返回的报告不带内容；业务拒绝原因原样返回。 */
    @Test
    void shouldCreateAndContinueReportWithoutContent() throws Exception {
        DiagnosisReportResponse report = new DiagnosisReportResponse(8L, 9L, "方案", "项目", "PENDING", "JUDGE",
                new DiagnosisReportResponse.ProgressResponse(10, 10, 0, 0), null, null, "v2", "英语",
                new JSONObject(Map.of("dashboard", "内容")), List.of(), null, TIME, null, null);
        when(reportBusiness.createReport(9L, "英语")).thenReturn(report);
        when(reportBusiness.rejudgeReport(8L)).thenReturn(report);
        when(reportBusiness.regenerateReportContent(8L)).thenReturn(report);
        when(reportBusiness.skipReportFailures(8L)).thenThrow(new IllegalArgumentException("只有已暂停的报告可以忽略失败继续"));

        JsonNode created = client.callToolForJson("create_diagnosis_report", "{\"diagnosisTaskId\":9,\"reportLanguage\":\"英语\"}");
        client.callToolForJson("continue_diagnosis_report", "{\"reportId\":8,\"action\":\"REJUDGE_FAILED\"}");
        client.callToolForJson("continue_diagnosis_report", "{\"reportId\":8,\"action\":\"REGENERATE_CONTENT\"}");
        JsonNode rejected = client.callTool("continue_diagnosis_report", "{\"reportId\":8,\"action\":\"SKIP_FAILURES\"}");

        assertEquals("PENDING", created.at("/status").asText());
        assertTrue(created.at("/summary").isMissingNode());
        assertTrue(created.at("/dashboardTrend").isMissingNode());
        verify(reportBusiness).rejudgeReport(8L);
        verify(reportBusiness).regenerateReportContent(8L);
        assertTrue(rejected.at("/isError").asBoolean());
        assertEquals("只有已暂停的报告可以忽略失败继续", rejected.at("/content/0/text").asText());
    }

    /** 优化文章：策略和参考资料转成业务模型；内容优化被拒时返回业务写的原因。 */
    @Test
    void shouldOptimizeContentWithStrategiesAndReferences() throws Exception {
        ArgumentCaptor<CreateContentOptimizationRecordRequest> request = ArgumentCaptor.forClass(CreateContentOptimizationRecordRequest.class);
        when(optimizationBusiness.optimizeAndSave(request.capture()))
                .thenThrow(new IllegalArgumentException("统计、来源或引文优化必须提供可核验的参考资料"));

        JsonNode result = client.callTool("optimize_content", "{\"title\":\"标题\",\"content\":\"正文\","
                + "\"strategies\":[\"CITE_SOURCES\",\"FLUENCY_OPTIMIZATION\"],"
                + "\"references\":[{\"title\":\"报告\",\"url\":\"https://example.invalid/r\",\"excerpt\":\"增长 20%\"}]}");

        assertTrue(result.at("/isError").asBoolean());
        assertEquals("统计、来源或引文优化必须提供可核验的参考资料", result.at("/content/0/text").asText());
        CreateContentOptimizationRecordRequest value = request.getValue();
        assertEquals(List.of(ContentOptimizationStrategy.CITE_SOURCES, ContentOptimizationStrategy.FLUENCY_OPTIMIZATION), value.strategies());
        assertEquals(List.of(new ContentOptimizationReference("报告", "https://example.invalid/r", "增长 20%")), value.references());
    }

    /** 只用于论文对照的“关键词堆砌”不在可选策略里，入参格式先拦下，不调用业务。 */
    @Test
    void shouldRejectComparisonOnlyStrategyBeforeBusiness() throws Exception {
        JsonNode result = client.callTool("optimize_content",
                "{\"title\":\"标题\",\"content\":\"正文\",\"strategies\":[\"KEYWORD_STUFFING\"]}");

        assertTrue(result.at("/isError").asBoolean());
        assertFalse(result.toString().contains("Exception"));
        verifyNoInteractions(optimizationBusiness);
    }

    /**
     * @param tools 工具类
     * @param toolSupport 工具共用包装
     * @param businessField 工具类里业务字段的名称
     * @param business 业务替身
     * @param <T> 工具类类型
     * @return 注入好替身的工具类
     */
    private static <T extends McpToolProvider> T provider(T tools, McpToolSupport toolSupport, String businessField, Object business) {
        ReflectionTestUtils.setField(tools, "toolSupport", toolSupport);
        ReflectionTestUtils.setField(tools, businessField, business);
        return tools;
    }
}
