package org.huangry.colorful.geo.mcp.presentation;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.jackson2.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletStatelessServerTransport;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * <pre>
 * MCP 服务的装配：在本服务里挂出 /mcp，agent 连上后能列出并调用各模块开放的工具
 *
 * 负责：
 * - 创建官方 MCP Java SDK 的无会话传输（HttpServletStatelessServerTransport），作为 Servlet 注册到 /mcp
 * - 收集所有 McpToolProvider 的工具，创建 MCP 服务
 * - 把令牌过滤器放进请求属性的令牌 ID、名称带进工具上下文，供调用日志使用
 * - 挂上来源校验 McpOriginValidator：网页（http/https）和 null 来源返回 403；没带 Origin 的、浏览器扩展和应用自己协议的客户端放行
 *
 * 核心入口：
 * - mcpServerTransport()、mcpServer(...)、mcpServlet(...)：Spring 启动时装配
 *
 * 约束：
 * - 选无会话传输：服务端不在内存里保存会话，服务重启后 agent 不用重新握手；只需要“agent 问、服务答”，不需要服务端主动推送
 * - 协议消息用单独新建的 ObjectMapper，不注册成 Spring Bean：注册后会顶掉 Spring 默认的 JSON 配置，影响所有现有接口
 * - 令牌校验在 /mcp 专用过滤链里完成（McpSecurityConfig），请求到这里时已经通过
 *
 * 不负责：
 * - 工具的业务内容（各模块的 McpToolProvider）
 * - 工具调用的异常转换与日志（McpToolSupport）
 *
 * 说明：
 * - 支持的协议版本 2025-03-26 到 2025-11-25（SDK 2.2.0，2026-12-03 实测）；客户端只支持 2024-11-05 或 2026-07-28 时连不上
 * </pre>
 */
@Configuration
@Slf4j
public class McpServerConfig {
    /** 握手时告诉 agent 的服务名称和版本。 */
    private static final String SERVER_NAME = "colorful-mgmt";
    private static final String SERVER_VERSION = "1.0.0";
    /** 握手时给 agent 的使用说明。 */
    private static final String SERVER_INSTRUCTIONS = "内容运营工作台：管理品牌或产品的项目档案，"
            + "做 AI 搜索可见度（GEO）诊断、生成诊断报告，并优化与投放内容。先用 list_projects 找到项目 ID，再调用其他工具。"
            + "说明里写着“会调用大模型”的工具有费用、耗时较长，调用前先和用户确认。";

    /**
     * 创建无会话的 MCP 传输，处理 /mcp 上的 JSON-RPC 请求。
     *
     * @return MCP 传输，同时是一个 Servlet
     */
    @Bean
    public HttpServletStatelessServerTransport mcpServerTransport() {
        return HttpServletStatelessServerTransport.builder()
                .jsonMapper(new JacksonMcpJsonMapper(new ObjectMapper()))
                .messageEndpoint(McpSecurityConfig.MCP_ENDPOINT)
                .contextExtractor(this::extractTokenContext)
                // 只拒绝网页来源，防止网页借浏览器调用；浏览器扩展等客户端带的 Origin 放行。不限制 Host，部署地址由运维决定
                .httpHeaderValidator(new McpOriginValidator())
                .build();
    }

    /**
     * 收集所有模块的工具，创建 MCP 服务；服务关闭时一并关闭。
     *
     * @param transport MCP 传输
     * @param toolProviders 各模块的工具清单
     * @return MCP 服务
     */
    @Bean(destroyMethod = "close")
    public McpStatelessSyncServer mcpServer(HttpServletStatelessServerTransport transport, List<McpToolProvider> toolProviders) {
        // 1. 收集各模块的工具；工具名重复时 SDK 在创建服务时报错，启动失败
        List<McpStatelessServerFeatures.SyncToolSpecification> tools = toolProviders.stream()
                .flatMap(provider -> provider.listTools().stream())
                .toList();
        log.info("MCP 服务装配完成 endpoint={} toolNames={}", McpSecurityConfig.MCP_ENDPOINT,
                tools.stream().map(tool -> tool.tool().name()).toList());

        // 2. 创建服务：握手时告诉 agent 名称、版本和使用说明，只提供工具能力
        return McpServer.sync(transport)
                .serverInfo(SERVER_NAME, SERVER_VERSION)
                .instructions(SERVER_INSTRUCTIONS)
                .capabilities(McpSchema.ServerCapabilities.builder().tools(false).build())
                .tools(tools)
                .build();
    }

    /**
     * 把 MCP 传输注册为 /mcp 上的 Servlet；与 Spring MVC 的 DispatcherServlet 并列，精确路径优先匹配。
     *
     * @param transport MCP 传输
     * @return Servlet 注册
     */
    @Bean
    public ServletRegistrationBean<HttpServletStatelessServerTransport> mcpServlet(HttpServletStatelessServerTransport transport) {
        ServletRegistrationBean<HttpServletStatelessServerTransport> registration =
                new ServletRegistrationBean<>(transport, McpSecurityConfig.MCP_ENDPOINT);
        registration.setName("mcpServlet");
        registration.setAsyncSupported(true);
        return registration;
    }

    /**
     * 把令牌过滤器写入的令牌 ID、名称带进工具上下文。
     *
     * @param request /mcp 请求，已通过令牌校验
     * @return 工具上下文
     */
    private McpTransportContext extractTokenContext(HttpServletRequest request) {
        Map<String, Object> metadata = new HashMap<>();
        for (String key : List.of(McpTokenAuthenticationFilter.TOKEN_ID_ATTRIBUTE, McpTokenAuthenticationFilter.TOKEN_NAME_ATTRIBUTE)) {
            Object value = request.getAttribute(key);
            if (value != null) {
                metadata.put(key, value);
            }
        }
        return McpTransportContext.create(metadata);
    }
}
