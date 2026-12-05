package org.huangry.colorful.geo.application.mcp.model;

import java.time.LocalDateTime;

/**
 * <pre>
 * 管理页上显示的一个 MCP 令牌
 *
 * 约束：
 * - 不含令牌明文和哈希；revokedAt 非空即已吊销，令牌不过期
 * </pre>
 *
 * @param id 令牌 ID
 * @param tokenName 令牌名称
 * @param tokenPrefix 令牌明文的前几位，辨认用
 * @param lastUsedAt 最后一次通过校验的时间，从未使用时为 null；一分钟内的多次调用只记一次
 * @param revokedAt 吊销时间，有效令牌为 null
 * @param createdAt 创建时间
 */
public record McpAccessTokenResponse(
        Long id,
        String tokenName,
        String tokenPrefix,
        LocalDateTime lastUsedAt,
        LocalDateTime revokedAt,
        LocalDateTime createdAt) {
}
