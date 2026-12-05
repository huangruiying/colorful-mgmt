package org.huangry.colorful.geo.presentation.mcp;

import io.modelcontextprotocol.server.McpStatelessServerFeatures;

import java.util.List;

/**
 * <pre>
 * 一个业务模块提供给 agent 的 MCP 工具清单
 *
 * 负责：
 * - 每个模块一个实现（如 ProjectMcpTools），列出本模块对外开放的工具
 *
 * 核心入口：
 * - listTools()：McpServerConfig 启动时收集所有实现的工具，注册到 MCP 服务
 *
 * 约束：
 * - 工具统一用 McpToolSupport.tool(...) 创建，异常转换和调用日志由它负责，工具只调用一次 Business
 * - 删除类、密钥类操作不做成工具
 * </pre>
 */
public interface McpToolProvider {

    /**
     * @return 本模块对外开放的工具，名称在全部模块中唯一
     */
    List<McpStatelessServerFeatures.SyncToolSpecification> listTools();
}
