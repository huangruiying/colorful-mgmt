package org.huangry.colorful.geo.mcp.infrastructure.repository.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * <pre>
 * 一个 MCP 访问令牌的数据库记录：令牌名称、令牌哈希、用于辨认的前几位、最后使用和吊销时间
 *
 * 负责：
 * - 映射表 geo_mcp_access_token，只在持久化能力 GeoMcpAccessTokenRepository 内使用
 *
 * 约束：
 * - 不保存令牌明文，只存 SHA-256；令牌不过期，revokedAt 非空即已吊销
 * </pre>
 */
@Data
@TableName("geo_mcp_access_token")
public class GeoMcpAccessTokenEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    /** 令牌名称，写明给谁用，如“本机 Cursor”。 */
    private String tokenName;
    /** 令牌明文的 SHA-256（十六进制小写），按它查找令牌，唯一。 */
    private String tokenHash;
    /** 令牌明文的前几位，列表里辨认用，不能用来调用。 */
    private String tokenPrefix;
    /** 最后一次通过校验的时间；从未使用时为 null。 */
    private LocalDateTime lastUsedAt;
    /** 吊销时间；为 null 表示有效。 */
    private LocalDateTime revokedAt;
    /** 由数据库生成的创建时间，插入后重新查询回读。 */
    private LocalDateTime createdAt;
}
