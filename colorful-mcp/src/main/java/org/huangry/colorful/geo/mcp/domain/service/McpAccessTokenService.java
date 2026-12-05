package org.huangry.colorful.geo.mcp.domain.service;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.huangry.colorful.geo.mcp.domain.model.CreatedMcpAccessToken;
import org.huangry.colorful.geo.mcp.domain.model.McpAccessToken;
import org.huangry.colorful.geo.mcp.infrastructure.repository.GeoMcpAccessTokenRepository;
import org.huangry.colorful.geo.mcp.infrastructure.repository.model.GeoMcpAccessTokenEntity;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

/**
 * <pre>
 * MCP 访问令牌的领域服务：生成令牌、列出令牌、吊销令牌，以及校验 agent 带来的令牌是否有效
 *
 * 负责：
 * - 生成令牌：32 字节安全随机数转成 URL 安全的 Base64，加前缀 cmgmt_；只保存 SHA-256 和前几位
 * - 校验令牌：按 SHA-256 查找，不存在或已吊销都算无效；有效时记录最后使用时间
 * - 吊销令牌：已吊销的再次吊销保留第一次的时间
 *
 * 核心入口：
 * - createToken(...)：管理页新建令牌时调用，明文只在返回值里出现这一次
 * - listTokens()、revokeToken(...)：管理页查看和吊销令牌时调用
 * - authenticateToken(...)：每个 /mcp 请求经过令牌过滤器时调用
 *
 * 约束：
 * - 令牌明文不落库、不进日志；令牌不过期，只能手动吊销（2026-12-03 用户确认）
 * - 只有一种令牌，不分权限；所有令牌都归唯一的管理员，操作同一份数据（2026-12-03 用户确认）
 *
 * 不负责：
 * - 读请求头、写入登录身份、返回 401（presentation/mcp 的令牌过滤器与过滤链）
 * - 数据库查询条件与条件更新（GeoMcpAccessTokenRepository）
 *
 * 说明：
 * - 用 SHA-256 而不是 BCrypt：令牌是 256 位随机数，无法穷举；BCrypt 每次校验要几十到上百毫秒，而每次工具调用都要校验
 * - 不做失败锁定，理由同上；校验失败由过滤器记 warn 日志
 * </pre>
 */
@Service
@Slf4j
public class McpAccessTokenService {
    /** 令牌明文的固定前缀，便于一眼认出是本系统的令牌，也用来在查库前排除格式不对的输入。 */
    static final String TOKEN_PREFIX = "cmgmt_";
    /** 令牌随机部分的字节数：32 字节即 256 位。 */
    private static final int TOKEN_RANDOM_BYTES = 32;
    /** 保存并显示的明文前几位：前缀加 6 个随机字符，够辨认，剩下的随机部分仍远超穷举范围。 */
    private static final int DISPLAY_PREFIX_LENGTH = 12;
    /** 合法令牌的长度：前缀加 32 字节 Base64（无填充）的 43 个字符。 */
    private static final int TOKEN_LENGTH = TOKEN_PREFIX.length() + 43;
    /** 令牌名称的长度上限，与表字段一致。 */
    private static final int TOKEN_NAME_MAX_LENGTH = 64;
    /** 最后使用时间的最短记录间隔：同一令牌一分钟内最多写一次库。 */
    private static final Duration LAST_USED_RECORD_INTERVAL = Duration.ofMinutes(1);

    private final SecureRandom secureRandom = new SecureRandom();
    /** 时间来源，测试可替换为固定时钟。 */
    private Clock clock = Clock.systemDefaultZone();

    @Resource
    private GeoMcpAccessTokenRepository tokenRepository;

    /**
     * 新建令牌：校验名称，生成明文，只保存哈希和前几位，明文随返回值交给管理页显示一次。
     *
     * @param tokenName 令牌名称，写明给谁用；去掉首尾空白后不能为空，不超过 64 个字
     * @return 令牌资料和明文
     * @throws IllegalArgumentException 名称为空或过长
     */
    public CreatedMcpAccessToken createToken(String tokenName) {
        // 1. 校验名称
        String name = validateTokenName(tokenName);

        // 2. 生成明文；库里只存哈希和前几位，泄露数据库也拿不到可用的令牌
        String plainToken = generatePlainToken();
        GeoMcpAccessTokenEntity saved = tokenRepository.createToken(name, hashToken(plainToken),
                plainToken.substring(0, DISPLAY_PREFIX_LENGTH));

        // 3. 明文只在这一次返回
        log.info("创建 MCP 令牌 tokenId={} tokenName={}", saved.getId(), saved.getTokenName());
        return new CreatedMcpAccessToken(toToken(saved), plainToken);
    }

    /**
     * 列出全部令牌，新建的在前，包括已吊销的。
     *
     * @return 全部令牌，没有时为空列表
     */
    public List<McpAccessToken> listTokens() {
        return tokenRepository.listTokens().stream().map(this::toToken).toList();
    }

    /**
     * 吊销令牌，吊销后用它的请求立即被拒绝；已吊销的再次吊销不改动，保留第一次的吊销时间。
     *
     * @param tokenId 令牌 ID
     * @return 吊销后的令牌
     * @throws NoSuchElementException 令牌不存在
     */
    public McpAccessToken revokeToken(long tokenId) {
        // 1. 确认令牌存在
        GeoMcpAccessTokenEntity token = tokenRepository.findById(tokenId);
        if (token == null) {
            throw new NoSuchElementException("MCP 令牌不存在");
        }

        // 2. 已吊销的直接返回，不覆盖第一次的吊销时间
        if (token.getRevokedAt() != null) {
            return toToken(token);
        }

        // 3. 以“尚未吊销”为条件写入吊销时间，再回读最新状态
        tokenRepository.updateRevoked(tokenId, LocalDateTime.now(clock));
        log.info("吊销 MCP 令牌 tokenId={} tokenName={}", tokenId, token.getTokenName());
        return toToken(tokenRepository.findById(tokenId));
    }

    /**
     * 校验 agent 带来的令牌：格式不对、不存在、已吊销都算无效；有效时记录最后使用时间。
     *
     * @param plainToken 请求头里 Bearer 后面的令牌明文，可为 null
     * @return 有效时为令牌资料，无效时为空
     */
    public Optional<McpAccessToken> authenticateToken(String plainToken) {
        // 1. 格式不对直接判无效，不查库
        if (plainToken == null || plainToken.length() != TOKEN_LENGTH || !plainToken.startsWith(TOKEN_PREFIX)) {
            return Optional.empty();
        }

        // 2. 按哈希查找；不存在和已吊销同样判无效，调用方不区分原因
        GeoMcpAccessTokenEntity token = tokenRepository.findByHash(hashToken(plainToken));
        if (token == null || token.getRevokedAt() != null) {
            return Optional.empty();
        }

        // 3. 记录最后使用时间，失败不影响本次校验
        recordTokenUsed(token.getId());
        return Optional.of(toToken(token));
    }

    /**
     * 记录最后使用时间：一分钟内已记录过的不再写库；写库失败只记 warn，最后使用时间只用于页面显示，不能因此拒绝请求。
     *
     * @param tokenId 令牌 ID
     */
    private void recordTokenUsed(long tokenId) {
        LocalDateTime now = LocalDateTime.now(clock);
        try {
            tokenRepository.updateLastUsed(tokenId, now, now.minus(LAST_USED_RECORD_INTERVAL));
        } catch (DataAccessException exception) {
            log.warn("记录 MCP 令牌最后使用时间失败 tokenId={} exceptionType={}", tokenId, exception.getClass().getSimpleName());
        }
    }

    /**
     * 校验并整理令牌名称。
     *
     * @param tokenName 页面填写的名称
     * @return 去掉首尾空白后的名称
     * @throws IllegalArgumentException 名称为空或超过 64 个字
     */
    private String validateTokenName(String tokenName) {
        String name = tokenName == null ? "" : tokenName.trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("请填写令牌名称");
        }
        if (name.length() > TOKEN_NAME_MAX_LENGTH) {
            throw new IllegalArgumentException("令牌名称不能超过 " + TOKEN_NAME_MAX_LENGTH + " 个字");
        }
        return name;
    }

    /** @return 新的令牌明文：前缀加 32 字节安全随机数的 URL 安全 Base64（无填充） */
    private String generatePlainToken() {
        byte[] random = new byte[TOKEN_RANDOM_BYTES];
        secureRandom.nextBytes(random);
        return TOKEN_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    /**
     * 计算令牌明文的 SHA-256，库里按它查找令牌。
     *
     * @param plainToken 令牌明文
     * @return 十六进制小写的 SHA-256，64 个字符
     */
    static String hashToken(String plainToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(plainToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            // Java 平台规范要求必须提供 SHA-256，走到这里说明运行环境异常
            throw new IllegalStateException("运行环境缺少 SHA-256 算法", exception);
        }
    }

    /**
     * 数据库记录转为领域模型，去掉哈希。
     *
     * @param token 令牌记录
     * @return 令牌资料
     */
    private McpAccessToken toToken(GeoMcpAccessTokenEntity token) {
        return new McpAccessToken(token.getId(), token.getTokenName(), token.getTokenPrefix(),
                token.getLastUsedAt(), token.getRevokedAt(), token.getCreatedAt());
    }
}
