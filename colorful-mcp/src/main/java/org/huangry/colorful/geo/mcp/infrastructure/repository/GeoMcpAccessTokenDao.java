package org.huangry.colorful.geo.mcp.infrastructure.repository;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.huangry.colorful.geo.mcp.infrastructure.repository.model.GeoMcpAccessTokenEntity;

/**
 * <pre>
 * MCP 访问令牌表 geo_mcp_access_token 的读写入口：只用 BaseMapper 的增删改查
 *
 * 约束：
 * - 令牌哈希由数据库唯一键保证不重复
 *
 * 不负责：
 * - 查询条件与条件更新（GeoMcpAccessTokenRepository）；领域服务不直接调用本接口
 * </pre>
 */
@Mapper
public interface GeoMcpAccessTokenDao extends BaseMapper<GeoMcpAccessTokenEntity> {
}
