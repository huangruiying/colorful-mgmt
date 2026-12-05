package org.huangry.colorful.geo.presentation.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletStatelessServerTransport;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 测试用的 MCP 客户端：用真实的 McpServerConfig 装出传输和服务，按 agent 的方式发 JSON-RPC 请求（不经过安全过滤链）。
 * 令牌名称按令牌过滤器的做法放进请求属性。
 */
final class McpTestClient implements AutoCloseable {
    private final ObjectMapper json;
    private final HttpServletStatelessServerTransport transport;
    private final McpStatelessSyncServer server;

    /**
     * @param json 与 Spring 一致的 JSON 配置，同时交给 McpToolSupport 写工具结果
     * @param providers 要注册的工具类，处理函数里的业务用替身
     */
    McpTestClient(ObjectMapper json, List<McpToolProvider> providers) {
        this.json = json;
        McpServerConfig config = new McpServerConfig();
        this.transport = config.mcpServerTransport();
        this.server = config.mcpServer(transport, providers);
    }

    /**
     * @param json 与 Spring 一致的 JSON 配置
     * @return 注入了该 JSON 配置的工具共用包装
     */
    static McpToolSupport toolSupport(ObjectMapper json) {
        McpToolSupport toolSupport = new McpToolSupport();
        ReflectionTestUtils.setField(toolSupport, "objectMapper", json);
        return toolSupport;
    }

    /**
     * 调用一个工具。
     *
     * @param name 工具名
     * @param arguments 参数 JSON
     * @return 工具调用结果（JSON-RPC 的 result）
     */
    JsonNode callTool(String name, String arguments) throws Exception {
        return post("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"" + name
                + "\",\"arguments\":" + arguments + "}}").at("/result");
    }

    /**
     * 调用一个工具，并把成功结果的文本解析成 JSON。
     *
     * @param name 工具名
     * @param arguments 参数 JSON
     * @return 工具返回的业务结果
     */
    JsonNode callToolForJson(String name, String arguments) throws Exception {
        JsonNode result = callTool(name, arguments);
        assertEquals(false, result.at("/isError").asBoolean(), result.toString());
        return json.readTree(result.at("/content/0/text").asText());
    }

    /**
     * @param body JSON-RPC 请求
     * @return 响应体 JSON，要求 HTTP 200
     */
    JsonNode post(String body) throws Exception {
        MockHttpServletResponse response = send(body, null);
        assertEquals(200, response.getStatus(), response.getContentAsString());
        return json.readTree(response.getContentAsString(StandardCharsets.UTF_8));
    }

    /**
     * @param body JSON-RPC 请求
     * @param origin Origin 请求头，没有时为 null
     * @return 传输写出的响应
     */
    MockHttpServletResponse send(String body, String origin) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", McpSecurityConfig.MCP_ENDPOINT);
        request.setContentType("application/json");
        request.addHeader("Accept", "application/json, text/event-stream");
        request.addHeader("MCP-Protocol-Version", "2025-06-18");
        if (origin != null) {
            request.addHeader("Origin", origin);
        }
        request.setAttribute(McpTokenAuthenticationFilter.TOKEN_NAME_ATTRIBUTE, "测试令牌");
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        transport.service(request, response);
        return response;
    }

    @Override
    public void close() {
        server.close();
    }
}
