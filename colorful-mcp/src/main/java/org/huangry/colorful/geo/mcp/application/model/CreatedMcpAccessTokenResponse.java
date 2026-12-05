package org.huangry.colorful.geo.mcp.application.model;

/**
 * <pre>
 * 新建 MCP 令牌的结果：令牌资料加上只返回这一次的令牌明文
 *
 * 约束：
 * - 明文不落库，之后无法再取回；管理页显示一次，丢失只能吊销重建
 * </pre>
 *
 * @param token 令牌资料
 * @param plainToken 令牌明文，agent 调用时放在请求头 Authorization: Bearer 后面
 */
public record CreatedMcpAccessTokenResponse(McpAccessTokenResponse token, String plainToken) {
}
