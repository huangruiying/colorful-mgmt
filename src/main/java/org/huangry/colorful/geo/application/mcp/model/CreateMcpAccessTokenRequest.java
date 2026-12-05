package org.huangry.colorful.geo.application.mcp.model;

/**
 * <pre>
 * 管理页新建 MCP 令牌时提交的内容：只有令牌名称
 * </pre>
 *
 * @param tokenName 令牌名称，写明给谁用，如“本机 Cursor”；不能为空，不超过 64 个字
 */
public record CreateMcpAccessTokenRequest(String tokenName) {
}
