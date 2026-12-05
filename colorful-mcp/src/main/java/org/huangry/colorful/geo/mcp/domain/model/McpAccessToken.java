package org.huangry.colorful.geo.mcp.domain.model;

import java.time.LocalDateTime;

/**
 * <pre>
 * 一个 MCP 访问令牌：agent 调用本系统 /mcp 时携带的凭据，这里只有可以公开显示的部分
 *
 * 负责：
 * - 承载令牌名称、用于辨认的前几位、创建、最后使用和吊销时间
 *
 * 约束：
 * - 不含令牌明文和哈希；令牌不过期，revokedAt 非空即已吊销
 * </pre>
 *
 * @param id 令牌 ID
 * @param tokenName 令牌名称，写明给谁用
 * @param tokenPrefix 令牌明文的前几位，列表里辨认用
 * @param lastUsedAt 最后一次通过校验的时间，从未使用时为 null；同一令牌一分钟内最多记录一次
 * @param revokedAt 吊销时间，有效令牌为 null
 * @param createdAt 创建时间
 */
public record McpAccessToken(
        Long id,
        String tokenName,
        String tokenPrefix,
        LocalDateTime lastUsedAt,
        LocalDateTime revokedAt,
        LocalDateTime createdAt) {
}
