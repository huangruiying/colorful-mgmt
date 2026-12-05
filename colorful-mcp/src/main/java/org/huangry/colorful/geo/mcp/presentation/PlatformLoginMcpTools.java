package org.huangry.colorful.geo.mcp.presentation;

import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import jakarta.annotation.Resource;
import org.huangry.colorful.geo.platform.application.login.PlatformBrowserLoginBusiness;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * <pre>
 * 平台登录模块开放给 agent 的 MCP 工具：只读查询各内容平台的登录状态
 *
 * 负责：
 * - list_platform_login_statuses：读数据库里保存的登录状态，不访问平台网站
 *
 * 核心入口：
 * - listTools()：McpServerConfig 启动时收集
 *
 * 约束：
 * - 平台登录由人在后台完成，登录、短信、扫码、主动检测都不做成工具（2026-12-03 用户确认）
 *
 * 不负责：
 * - 状态读取与转换（PlatformBrowserLoginBusiness）
 * </pre>
 */
@Component
public class PlatformLoginMcpTools implements McpToolProvider {
    @Resource
    private PlatformBrowserLoginBusiness platformBrowserLoginBusiness;
    @Resource
    private McpToolSupport toolSupport;

    /** @return 平台登录模块的工具 */
    @Override
    public List<McpStatelessServerFeatures.SyncToolSpecification> listTools() {
        return List.of(toolSupport.tool("list_platform_login_statuses",
                "列出各内容平台在本系统里保存的登录状态：NOT_SUPPORTED 未接入、NOT_LOGGED_IN 未登录、LOGGED_IN 已登录、EXPIRED 已失效，"
                        + "以及账号名和最后确认时间。只是已保存的结论，不访问平台网站。平台没有登录时，请用户到后台「浏览器登录管理」登录，"
                        + "agent 不能代为登录。",
                McpToolSchema.object(),
                arguments -> platformBrowserLoginBusiness.listPlatformLoginStatuses()));
    }
}
