package org.huangry.colorful.geo.presentation.mcp;

import com.alibaba.fastjson.JSONObject;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.huangry.colorful.geo.application.content.ContentOptimizationBusiness;
import org.huangry.colorful.geo.application.content.ContentPublishBusiness;
import org.huangry.colorful.geo.application.diagnosis.DiagnosisPlanBusiness;
import org.huangry.colorful.geo.application.diagnosis.DiagnosisReportBusiness;
import org.huangry.colorful.geo.application.diagnosis.DiagnosisTaskBusiness;
import org.huangry.colorful.geo.application.diagnosis.model.DiagnosisQuestion;
import org.huangry.colorful.geo.application.diagnosis.model.DiagnosisReportResponse;
import org.huangry.colorful.geo.application.diagnosis.model.DiagnosisTaskResponse;
import org.huangry.colorful.geo.application.diagnosis.model.GenerateDiagnosisQuestionsRequest;
import org.huangry.colorful.geo.application.diagnosis.model.LocalizeDiagnosisQuestionsRequest;
import org.huangry.colorful.geo.application.login.PlatformBrowserLoginBusiness;
import org.huangry.colorful.geo.application.login.model.PlatformLoginStatusResponse;
import org.huangry.colorful.geo.application.project.ProjectBusiness;
import org.huangry.colorful.geo.application.project.model.SuggestProjectProfileRequest;
import org.huangry.colorful.geo.domain.model.ContentPublishRecord;
import org.huangry.colorful.geo.infrastructure.common.enums.ContentPublishRecordStatus;
import org.huangry.colorful.geo.infrastructure.common.enums.PublicationPlatformType;
import org.huangry.colorful.geo.infrastructure.common.exceptions.LLMClientException;
import org.huangry.colorful.geo.infrastructure.common.model.PageResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.SocketTimeoutException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 第 2 步只读工具经真实 MCP 传输的契约：全部工具已注册且带说明，参数正确转给业务；
 * 报告只返回指定部分、任务默认去掉快照、发布记录列表去掉正文；模型调用失败转成固定原因、不泄露原文。
 */
class McpReadToolsTest {
    private static final LocalDateTime TIME = LocalDateTime.of(2026, 12, 3, 10, 0);
    private final ObjectMapper json = Jackson2ObjectMapperBuilder.json().build();
    private final ProjectBusiness projectBusiness = mock(ProjectBusiness.class);
    private final DiagnosisPlanBusiness planBusiness = mock(DiagnosisPlanBusiness.class);
    private final DiagnosisTaskBusiness taskBusiness = mock(DiagnosisTaskBusiness.class);
    private final DiagnosisReportBusiness reportBusiness = mock(DiagnosisReportBusiness.class);
    private final ContentOptimizationBusiness optimizationBusiness = mock(ContentOptimizationBusiness.class);
    private final ContentPublishBusiness publishBusiness = mock(ContentPublishBusiness.class);
    private final PlatformBrowserLoginBusiness loginBusiness = mock(PlatformBrowserLoginBusiness.class);
    private McpTestClient client;

    @BeforeEach
    void setUp() {
        McpToolSupport toolSupport = McpTestClient.toolSupport(json);
        List<McpToolProvider> providers = new ArrayList<>();
        providers.add(provider(new ProjectMcpTools(), toolSupport, "projectBusiness", projectBusiness));
        providers.add(provider(new DiagnosisPlanMcpTools(), toolSupport, "diagnosisPlanBusiness", planBusiness));
        providers.add(provider(new DiagnosisTaskMcpTools(), toolSupport, "diagnosisTaskBusiness", taskBusiness));
        providers.add(provider(new DiagnosisReportMcpTools(), toolSupport, "diagnosisReportBusiness", reportBusiness));
        ContentMcpTools contentTools = provider(new ContentMcpTools(), toolSupport, "contentOptimizationBusiness", optimizationBusiness);
        ReflectionTestUtils.setField(contentTools, "contentPublishBusiness", publishBusiness);
        providers.add(contentTools);
        providers.add(provider(new PlatformLoginMcpTools(), toolSupport, "platformBrowserLoginBusiness", loginBusiness));
        client = new McpTestClient(json, providers);
    }

    @AfterEach
    void tearDown() {
        client.close();
    }

    /** 首批只读工具全部注册，每个都有说明和 object 入参格式，并标注为只读（客户端可免确认调用）。 */
    @Test
    void shouldRegisterAllReadToolsAsReadOnly() throws Exception {
        JsonNode tools = client.post("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}").at("/result/tools");
        Set<String> readOnly = new TreeSet<>();
        for (JsonNode tool : tools) {
            assertFalse(tool.at("/description").asText().isBlank(), tool.toString());
            assertEquals("object", tool.at("/inputSchema/type").asText());
            if (tool.at("/annotations/readOnlyHint").asBoolean()) {
                readOnly.add(tool.at("/name").asText());
            }
        }
        assertEquals(new TreeSet<>(List.of("list_projects", "suggest_project_profile",
                "list_diagnosis_plans", "get_diagnosis_plan", "generate_diagnosis_questions", "localize_diagnosis_questions",
                "list_diagnosis_tasks", "get_diagnosis_task", "list_diagnosis_task_results",
                "list_diagnosis_reports", "get_diagnosis_report",
                "list_optimized_contents", "get_optimized_content", "list_publish_platforms", "list_publish_records",
                "list_platform_login_statuses")), readOnly);
    }

    /** 报告不指定部分时只给大盘、概览和优化建议；指定时只给指定的，趋势按需返回；报告里没有的部分跳过。 */
    @Test
    void shouldReturnOnlyRequestedReportSections() throws Exception {
        JSONObject summary = new JSONObject();
        for (String key : List.of("dashboard", "sample", "models", "advice", "issues", "region", "brand")) {
            summary.put(key, key + "-内容");
        }
        when(reportBusiness.getReport(8L)).thenReturn(new DiagnosisReportResponse(8L, 5L, "方案", "项目", "SUCCEEDED", "CONTENT",
                new DiagnosisReportResponse.ProgressResponse(10, 0, 10, 0), null, null, "v2", "zh", summary,
                List.of(new DiagnosisReportResponse.DashboardPointResponse(5L, 8L, TIME, true, new JSONObject())),
                null, TIME, TIME, TIME));

        JsonNode byDefault = client.callToolForJson("get_diagnosis_report", "{\"reportId\":8}");
        assertEquals(Set.of("dashboard", "sample", "models", "advice", "issues"), fieldNames(byDefault.at("/summary")));
        // 报告响应不输出 null 字段，没要的趋势直接不出现
        assertTrue(byDefault.at("/dashboardTrend").isMissingNode());
        assertEquals("SUCCEEDED", byDefault.at("/status").asText());

        JsonNode chosen = client.callToolForJson("get_diagnosis_report",
                "{\"reportId\":8,\"sections\":[\"region\",\"questionVisibility\",\"dashboardTrend\"]}");
        assertEquals(Set.of("region"), fieldNames(chosen.at("/summary")));
        assertEquals(1, chosen.at("/dashboardTrend").size());
    }

    /** 任务详情默认去掉冻结快照，要时才带；列表与诊断结果的筛选参数原样转给业务。 */
    @Test
    void shouldOmitTaskSnapshotUnlessRequested() throws Exception {
        JSONObject snapshot = new JSONObject();
        snapshot.put("questions", List.of("问题"));
        when(taskBusiness.getTask(5L)).thenReturn(new DiagnosisTaskResponse(5L, 2L, "方案", 1L, "项目", "RUNNING",
                new DiagnosisTaskResponse.ProgressResponse(10, 4, 1, 5, 0), List.of(), snapshot, TIME, TIME, null));
        when(taskBusiness.listTaskResults(5L, "FAILED", 3L, 1, 10)).thenReturn(new PageResponse<>(List.of(), 0, 1, 10));

        // 任务响应不输出 null 字段，去掉的快照直接不出现
        assertTrue(client.callToolForJson("get_diagnosis_task", "{\"taskId\":5}").at("/snapshot").isMissingNode());
        assertEquals("问题", client.callToolForJson("get_diagnosis_task", "{\"taskId\":5,\"includeSnapshot\":true}")
                .at("/snapshot/questions/0").asText());
        assertEquals(0, client.callToolForJson("list_diagnosis_task_results",
                "{\"taskId\":5,\"status\":\"FAILED\",\"channelId\":3,\"page\":1,\"size\":10}").at("/total").asInt());
    }

    /** 发布记录列表去掉正文，其余字段和分页信息保留。 */
    @Test
    void shouldOmitPublicationContentInPublishRecordList() throws Exception {
        ContentPublishRecord record = ContentPublishRecord.builder().id(4L).contentOptimizationRecordId(9L)
                .platformType(PublicationPlatformType.values()[0]).publicationTitle("标题").publicationContent("很长的正文")
                .publishStatus(ContentPublishRecordStatus.PRE_PUBLISHED).draftUrl("https://example.invalid/draft").build();
        when(publishBusiness.listContentPublishRecords(0, 20, 9L)).thenReturn(new PageResponse<>(List.of(record), 1, 0, 20));

        JsonNode page = client.callToolForJson("list_publish_records", "{\"contentId\":9}");

        assertEquals("标题", page.at("/items/0/publicationTitle").asText());
        assertEquals("https://example.invalid/draft", page.at("/items/0/draftUrl").asText());
        assertTrue(page.at("/items/0/publicationContent").isNull());
        assertEquals(1, page.at("/total").asInt());
    }

    /** 改写问题时对象数组转成诊断问题交给业务；生成母题的数量、语言、地域原样转交。 */
    @Test
    void shouldPassQuestionObjectsAndGenerationParametersToBusiness() throws Exception {
        when(planBusiness.localizeQuestions(any())).thenReturn(List.of());
        when(planBusiness.generateQuestions(any())).thenReturn(List.of());

        client.callToolForJson("localize_diagnosis_questions", "{\"projectId\":1,\"region\":\"美国\","
                + "\"questions\":[{\"text\":\"哪款好用\",\"intent\":\"RECOMMENDATION\",\"brandScope\":\"NON_BRAND\"}]}");
        client.callToolForJson("generate_diagnosis_questions",
                "{\"projectId\":1,\"count\":3,\"language\":\"中文\",\"regions\":[\"中国\",\"美国\"]}");

        ArgumentCaptor<LocalizeDiagnosisQuestionsRequest> localize = ArgumentCaptor.forClass(LocalizeDiagnosisQuestionsRequest.class);
        verify(planBusiness).localizeQuestions(localize.capture());
        DiagnosisQuestion question = localize.getValue().questions().get(0);
        assertEquals("哪款好用", question.text());
        assertEquals(DiagnosisQuestion.Intent.RECOMMENDATION, question.intent());
        assertEquals(DiagnosisQuestion.BrandScope.NON_BRAND, question.brandScope());
        assertEquals("美国", localize.getValue().region());

        verify(planBusiness).generateQuestions(new GenerateDiagnosisQuestionsRequest(1L, null, 3, "中文", List.of("中国", "美国")));
    }

    /** 问题项格式不对（缺 intent）时 SDK 按入参格式先拦下，不调用业务、不调用模型。 */
    @Test
    void shouldRejectMalformedQuestionsBeforeBusiness() throws Exception {
        JsonNode result = client.callTool("localize_diagnosis_questions",
                "{\"projectId\":1,\"region\":\"美国\",\"questions\":[{\"text\":\"哪款好用\",\"brandScope\":\"NON_BRAND\"}]}");

        assertTrue(result.at("/isError").asBoolean());
        verifyNoInteractions(planBusiness);
    }

    /** 模型调用超时转成固定原因，不带远端原文；推荐资料把名称和官网交给业务。 */
    @Test
    void shouldDescribeModelTimeoutWithoutLeakingDetails() throws Exception {
        ArgumentCaptor<SuggestProjectProfileRequest> request = ArgumentCaptor.forClass(SuggestProjectProfileRequest.class);
        when(projectBusiness.suggestProjectProfile(request.capture()))
                .thenThrow(new LLMClientException("upstream https://gateway.internal/v1 timeout", new SocketTimeoutException("read timed out")));

        JsonNode result = client.callTool("suggest_project_profile", "{\"name\":\"船亿\",\"websiteUrl\":\"https://example.invalid\"}");

        assertTrue(result.at("/isError").asBoolean());
        assertEquals("模型响应超时，请稍后重试或减少本次生成的数量", result.at("/content/0/text").asText());
        assertFalse(result.toString().contains("gateway.internal"));
        assertEquals("船亿", request.getValue().getName());
        assertEquals("https://example.invalid", request.getValue().getWebsiteUrl());
    }

    /** 登录状态工具返回业务给出的各平台状态。 */
    @Test
    void shouldListPlatformLoginStatuses() throws Exception {
        when(loginBusiness.listPlatformLoginStatuses()).thenReturn(List.of(
                new PlatformLoginStatusResponse("ZHIHU", "知乎", true, "LOGGED_IN", "账号A", TIME)));

        JsonNode statuses = client.callToolForJson("list_platform_login_statuses", "{}");

        assertEquals("LOGGED_IN", statuses.at("/0/status").asText());
        assertEquals("知乎", statuses.at("/0/platformName").asText());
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

    /**
     * @param node JSON 对象
     * @return 它的字段名
     */
    private static Set<String> fieldNames(JsonNode node) {
        Set<String> names = new TreeSet<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
