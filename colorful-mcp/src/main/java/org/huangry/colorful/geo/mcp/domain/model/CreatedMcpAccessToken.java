package org.huangry.colorful.geo.mcp.domain.model;

/**
 * <pre>
 * 刚创建的 MCP 访问令牌：令牌资料加上只在这一次返回的令牌明文
 *
 * 约束：
 * - 明文不落库、不进日志，只交给创建令牌的管理页显示一次；之后无法再取回，丢失只能吊销重建
 * </pre>
 *
 * @param token 令牌资料
 * @param plainToken 令牌明文，agent 调用时放在请求头 Authorization: Bearer 后面
 */
public record CreatedMcpAccessToken(McpAccessToken token, String plainToken) {
}
