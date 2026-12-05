package org.huangry.colorful.geo.presentation.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.huangry.colorful.geo.application.project.ProjectBusiness;
import org.huangry.colorful.geo.application.project.model.ProjectInfoResponse;
import org.huangry.colorful.geo.infrastructure.common.model.PageResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 经真实的 MCP 传输和服务调用工具（不经过安全过滤链）：握手与工具列表、list_projects 调用项目列表业务，
 * 业务拒绝返回中文原因、未预期异常不泄露原文、入参格式不对时不进入业务、网页来源被拒绝而浏览器扩展来源放行。
 */
class McpServerConfigTest {
    private final ProjectBusiness projectBusiness = mock(ProjectBusiness.class);
    private final ObjectMapper json = Jackson2ObjectMapperBuilder.json().build();
    private McpTestClient client;

    @BeforeEach
    void setUp() {
        ProjectMcpTools projectTools = new ProjectMcpTools();
        ReflectionTestUtils.setField(projectTools, "projectBusiness", projectBusiness);
        ReflectionTestUtils.setField(projectTools, "toolSupport", McpTestClient.toolSupport(json));
        client = new McpTestClient(json, List.of(projectTools));
    }

    @AfterEach
    void tearDown() {
        client.close();
    }

    /** 握手返回服务名和使用说明；工具列表带 list_projects 及其入参格式。 */
    @Test
    void shouldInitializeAndListProjectToolWithInputSchema() throws Exception {
        JsonNode initialize = client.post("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\","
                + "\"capabilities\":{},\"clientInfo\":{\"name\":\"test\",\"version\":\"0\"}}}");
        assertEquals("colorful-mgmt", initialize.at("/result/serverInfo/name").asText());
        assertTrue(initialize.at("/result/instructions").asText().contains("list_projects"));

        JsonNode tool = client.post("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}").at("/result/tools/0");
        assertEquals("list_projects", tool.at("/name").asText());
        assertEquals(100, tool.at("/inputSchema/properties/size/maximum").asInt());
        assertEquals("string", tool.at("/inputSchema/properties/keyword/type").asText());
    }

    /** list_projects 按参数调用项目列表业务，结果写成 JSON 文本；不填的参数用默认值。 */
    @Test
    void shouldCallListProjectsThroughBusiness() throws Exception {
        ProjectInfoResponse project = new ProjectInfoResponse();
        project.setId(12L);
        project.setName("船亿");
        when(projectBusiness.listProjects("船", 0, 5)).thenReturn(new PageResponse<>(List.of(project), 1, 0, 5));

        JsonNode page = client.callToolForJson("list_projects", "{\"keyword\":\"船\",\"size\":5}");

        assertEquals(12, page.at("/items/0/id").asInt());
        assertEquals("船亿", page.at("/items/0/name").asText());
        assertEquals(1, page.at("/total").asInt());
    }

    /** 业务拒绝（参数错误）返回错误结果和业务写的中文原因。 */
    @Test
    void shouldReturnBusinessRejectionReason() throws Exception {
        when(projectBusiness.listProjects(null, 0, 20)).thenThrow(new IllegalArgumentException("关键词不能超过 200 个字"));

        JsonNode result = client.callTool("list_projects", "{}");

        assertTrue(result.at("/isError").asBoolean());
        assertEquals("关键词不能超过 200 个字", result.at("/content/0/text").asText());
    }

    /** 未预期异常只返回固定提示，不把数据库地址等原文交给 agent。 */
    @Test
    void shouldHideUnexpectedFailureDetails() throws Exception {
        when(projectBusiness.listProjects(null, 0, 20)).thenThrow(new DataAccessResourceFailureException("jdbc:mysql://10.0.0.8/colorful_geo"));

        JsonNode result = client.callTool("list_projects", "{}");

        assertTrue(result.at("/isError").asBoolean());
        assertEquals(McpToolSupport.INTERNAL_ERROR_MESSAGE, result.at("/content/0/text").asText());
        assertFalse(result.toString().contains("jdbc"));
    }

    /** 每页条数超出入参格式时，SDK 先拦下，不进入业务。 */
    @Test
    void shouldRejectSchemaViolationBeforeBusiness() throws Exception {
        JsonNode result = client.callTool("list_projects", "{\"size\":500}");

        assertTrue(result.at("/isError").asBoolean());
        verifyNoInteractions(projectBusiness);
    }

    /** 网页来源的请求（网页借浏览器调用）返回 403，不进入业务。 */
    @Test
    void shouldRejectBrowserOriginRequest() throws Exception {
        MockHttpServletResponse response = client.send("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/list\"}", "https://evil.example");

        assertEquals(403, response.getStatus());
        verifyNoInteractions(projectBusiness);
    }

    /** 浏览器扩展形式的客户端带 chrome-extension 来源，能正常列出工具。 */
    @Test
    void shouldAllowBrowserExtensionOriginRequest() throws Exception {
        MockHttpServletResponse response = client.send("{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/list\"}",
                "chrome-extension://fegljpdmcelggklihkibdkbppbfgnlfa");

        assertEquals(200, response.getStatus(), response.getContentAsString());
        assertEquals("list_projects", json.readTree(response.getContentAsString()).at("/result/tools/0/name").asText());
    }
}
