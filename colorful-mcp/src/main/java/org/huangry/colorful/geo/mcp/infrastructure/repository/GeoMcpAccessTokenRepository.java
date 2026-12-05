package org.huangry.colorful.geo.mcp.infrastructure.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import jakarta.annotation.Resource;
import org.huangry.colorful.geo.mcp.infrastructure.repository.model.GeoMcpAccessTokenEntity;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * <pre>
 * MCP 访问令牌的持久化能力：新增令牌、按哈希或 ID 查找、列出全部令牌、条件更新吊销时间和最后使用时间
 *
 * 负责：
 * - 封装 GeoMcpAccessTokenDao 的查询条件与条件更新，领域服务不直接调用 DAO
 * - 新增后回读，取得数据库生成的 ID 和创建时间
 *
 * 核心入口：
 * - createToken(...)：McpAccessTokenService 新建令牌时调用
 * - findByHash(...)、updateLastUsed(...)：每次 MCP 请求校验令牌时调用
 * - findById(...)、listTokens()、updateRevoked(...)：令牌管理页查看和吊销时调用
 *
 * 约束：
 * - 条件更新只改目标字段，以当前状态为条件，重复调用不覆盖已有结果
 *
 * 不负责：
 * - 令牌生成、哈希计算、名称校验和“是否有效”的判断（McpAccessTokenService）
 * </pre>
 */
@Repository
public class GeoMcpAccessTokenRepository {
    @Resource
    private GeoMcpAccessTokenDao tokenDao;

    /**
     * 新增一个令牌并回读，取得数据库生成的 ID 和创建时间。
     *
     * @param tokenName 令牌名称，已校验
     * @param tokenHash 令牌明文的 SHA-256
     * @param tokenPrefix 令牌明文的前几位
     * @return 已保存的令牌记录
     */
    public GeoMcpAccessTokenEntity createToken(String tokenName, String tokenHash, String tokenPrefix) {
        // 1. 只写名称、哈希和前几位，创建时间由数据库生成
        GeoMcpAccessTokenEntity token = new GeoMcpAccessTokenEntity();
        token.setTokenName(tokenName);
        token.setTokenHash(tokenHash);
        token.setTokenPrefix(tokenPrefix);
        tokenDao.insert(token);

        // 2. 回读取得数据库生成的创建时间，页面要显示
        return tokenDao.selectById(token.getId());
    }

    /**
     * 按令牌哈希查找令牌，包括已吊销的。
     *
     * @param tokenHash 令牌明文的 SHA-256
     * @return 令牌记录，不存在时为 null
     */
    public GeoMcpAccessTokenEntity findByHash(String tokenHash) {
        return tokenDao.selectOne(new LambdaQueryWrapper<GeoMcpAccessTokenEntity>()
                .eq(GeoMcpAccessTokenEntity::getTokenHash, tokenHash));
    }

    /**
     * 按 ID 查找令牌，包括已吊销的。
     *
     * @param tokenId 令牌 ID
     * @return 令牌记录，不存在时为 null
     */
    public GeoMcpAccessTokenEntity findById(long tokenId) {
        return tokenDao.selectById(tokenId);
    }

    /**
     * 列出全部令牌，新建的在前；令牌数量少，不分页。
     *
     * @return 全部令牌，没有时为空列表
     */
    public List<GeoMcpAccessTokenEntity> listTokens() {
        return tokenDao.selectList(new LambdaQueryWrapper<GeoMcpAccessTokenEntity>()
                .orderByDesc(GeoMcpAccessTokenEntity::getId));
    }

    /**
     * 吊销令牌：只在尚未吊销时写入吊销时间，已吊销的保留第一次吊销的时间。
     *
     * @param tokenId 令牌 ID
     * @param revokedAt 吊销时间
     * @return 本次是否写入；令牌不存在或已吊销时为 false
     */
    public boolean updateRevoked(long tokenId, LocalDateTime revokedAt) {
        return tokenDao.update(null, new LambdaUpdateWrapper<GeoMcpAccessTokenEntity>()
                .set(GeoMcpAccessTokenEntity::getRevokedAt, revokedAt)
                .eq(GeoMcpAccessTokenEntity::getId, tokenId)
                .isNull(GeoMcpAccessTokenEntity::getRevokedAt)) > 0;
    }

    /**
     * 记录最后使用时间：只在令牌未吊销、且上次记录早于给定时间（或从未记录）时更新，避免每次调用都写库。
     *
     * @param tokenId 令牌 ID
     * @param usedAt 本次使用时间
     * @param staleBefore 上次记录早于这个时间才更新
     * @return 本次是否写入
     */
    public boolean updateLastUsed(long tokenId, LocalDateTime usedAt, LocalDateTime staleBefore) {
        return tokenDao.update(null, new LambdaUpdateWrapper<GeoMcpAccessTokenEntity>()
                .set(GeoMcpAccessTokenEntity::getLastUsedAt, usedAt)
                .eq(GeoMcpAccessTokenEntity::getId, tokenId)
                .isNull(GeoMcpAccessTokenEntity::getRevokedAt)
                .and(stale -> stale.isNull(GeoMcpAccessTokenEntity::getLastUsedAt)
                        .or().lt(GeoMcpAccessTokenEntity::getLastUsedAt, staleBefore))) > 0;
    }
}
