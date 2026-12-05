package org.huangry.colorful.geo.mcp.domain.service;

import org.huangry.colorful.geo.mcp.domain.model.CreatedMcpAccessToken;
import org.huangry.colorful.geo.mcp.domain.model.McpAccessToken;
import org.huangry.colorful.geo.mcp.infrastructure.repository.GeoMcpAccessTokenRepository;
import org.huangry.colorful.geo.mcp.infrastructure.repository.model.GeoMcpAccessTokenEntity;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** MCP 令牌规则：只存哈希和前几位、名称校验、无效令牌一律拒绝、最后使用时间写失败不影响校验、吊销保留第一次的时间。 */
class McpAccessTokenServiceTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 3, 10, 0);
    private final GeoMcpAccessTokenRepository repository = mock(GeoMcpAccessTokenRepository.class);
    private final McpAccessTokenService service = createService();

    /** 明文是前缀加 43 位 URL 安全字符，库里只存它的 SHA-256 和前 12 位；名称去掉首尾空白；每次生成的明文不同。 */
    @Test
    void shouldCreateTokenAndStoreOnlyHashAndPrefix() {
        when(repository.createToken(anyString(), anyString(), anyString())).thenAnswer(invocation ->
                entity(7L, invocation.getArgument(0), invocation.getArgument(2), null));

        CreatedMcpAccessToken created = service.createToken("  本机 Cursor  ");
        String plainToken = created.plainToken();

        assertTrue(plainToken.matches("cmgmt_[A-Za-z0-9_-]{43}"), plainToken);
        verify(repository).createToken("本机 Cursor", McpAccessTokenService.hashToken(plainToken), plainToken.substring(0, 12));
        assertEquals(64, McpAccessTokenService.hashToken(plainToken).length());
        assertEquals(7L, created.token().id());
        assertEquals("本机 Cursor", created.token().tokenName());
        assertNotEquals(plainToken, service.createToken("另一台电脑").plainToken());
    }

    /** 名称为空、只有空白或超过 64 个字时拒绝，不写库。 */
    @Test
    void shouldRejectBlankOrTooLongTokenName() {
        assertEquals("请填写令牌名称", assertThrows(IllegalArgumentException.class, () -> service.createToken(null)).getMessage());
        assertEquals("请填写令牌名称", assertThrows(IllegalArgumentException.class, () -> service.createToken("   ")).getMessage());
        assertEquals("令牌名称不能超过 64 个字",
                assertThrows(IllegalArgumentException.class, () -> service.createToken("名".repeat(65))).getMessage());
        verifyNoInteractions(repository);
    }

    /** 有效令牌通过校验，并以“一分钟前”为界记录最后使用时间。 */
    @Test
    void shouldAuthenticateTokenAndRecordUseAtMostOncePerMinute() {
        String plainToken = token('a');
        when(repository.findByHash(McpAccessTokenService.hashToken(plainToken))).thenReturn(entity(3L, "本机 Cursor", "cmgmt_aaaaaa", null));

        Optional<McpAccessToken> token = service.authenticateToken(plainToken);

        assertEquals(3L, token.orElseThrow().id());
        verify(repository).updateLastUsed(3L, NOW, NOW.minusMinutes(1));
    }

    /** 格式不对的不查库；不存在、已吊销的同样判无效，已吊销的不记录使用时间。 */
    @Test
    void shouldRejectMalformedUnknownAndRevokedTokens() {
        assertTrue(service.authenticateToken(null).isEmpty());
        assertTrue(service.authenticateToken("abc").isEmpty());
        assertTrue(service.authenticateToken("other_" + "a".repeat(43)).isEmpty());
        assertTrue(service.authenticateToken(token('a') + "x").isEmpty());
        verify(repository, never()).findByHash(any());

        String revokedToken = token('c');
        GeoMcpAccessTokenEntity revoked = entity(4L, "已吊销", "cmgmt_cccccc", NOW.minusDays(1));
        when(repository.findByHash(McpAccessTokenService.hashToken(revokedToken))).thenReturn(revoked);

        assertTrue(service.authenticateToken(token('b')).isEmpty());
        assertTrue(service.authenticateToken(revokedToken).isEmpty());
        verify(repository, never()).updateLastUsed(anyLong(), any(), any());
    }

    /** 最后使用时间只用于显示，写库失败不能把有效令牌判成无效。 */
    @Test
    void shouldKeepAuthenticationWhenRecordingUseFails() {
        String plainToken = token('d');
        when(repository.findByHash(McpAccessTokenService.hashToken(plainToken))).thenReturn(entity(5L, "本机", "cmgmt_dddddd", null));
        when(repository.updateLastUsed(anyLong(), any(), any())).thenThrow(new DataAccessResourceFailureException("connection refused"));

        assertEquals(5L, service.authenticateToken(plainToken).orElseThrow().id());
    }

    /** 有效令牌写入吊销时间后回读；已吊销的不再更新，保留第一次的时间；不存在的令牌报 404 原因。 */
    @Test
    void shouldRevokeTokenOnceAndKeepFirstRevokedTime() {
        when(repository.findById(5L)).thenReturn(entity(5L, "本机", "cmgmt_eeeeee", null), entity(5L, "本机", "cmgmt_eeeeee", NOW));
        assertEquals(NOW, service.revokeToken(5L).revokedAt());
        verify(repository).updateRevoked(5L, NOW);

        LocalDateTime firstRevokedAt = NOW.minusDays(2);
        when(repository.findById(6L)).thenReturn(entity(6L, "旧电脑", "cmgmt_ffffff", firstRevokedAt));
        assertEquals(firstRevokedAt, service.revokeToken(6L).revokedAt());
        verify(repository, never()).updateRevoked(eq(6L), any());

        assertEquals("MCP 令牌不存在", assertThrows(NoSuchElementException.class, () -> service.revokeToken(9L)).getMessage());
    }

    /** @return 注入模拟持久化能力和固定时钟的领域服务 */
    private McpAccessTokenService createService() {
        McpAccessTokenService tokenService = new McpAccessTokenService();
        ReflectionTestUtils.setField(tokenService, "tokenRepository", repository);
        ZoneId zone = ZoneId.systemDefault();
        ReflectionTestUtils.setField(tokenService, "clock", Clock.fixed(NOW.atZone(zone).toInstant(), zone));
        return tokenService;
    }

    /**
     * @param fill 随机部分统一用的字符
     * @return 格式合法的令牌明文
     */
    private static String token(char fill) {
        return McpAccessTokenService.TOKEN_PREFIX + String.valueOf(fill).repeat(43);
    }

    /**
     * @param id 令牌 ID
     * @param name 令牌名称
     * @param prefix 前几位
     * @param revokedAt 吊销时间，有效令牌为 null
     * @return 令牌记录
     */
    private static GeoMcpAccessTokenEntity entity(Long id, String name, String prefix, LocalDateTime revokedAt) {
        GeoMcpAccessTokenEntity token = new GeoMcpAccessTokenEntity();
        token.setId(id);
        token.setTokenName(name);
        token.setTokenPrefix(prefix);
        token.setRevokedAt(revokedAt);
        token.setCreatedAt(NOW.minusDays(3));
        return token;
    }
}
