package org.huangry.colorful.geo.mcp.application;

import jakarta.annotation.Resource;
import org.huangry.colorful.geo.mcp.application.model.CreateMcpAccessTokenRequest;
import org.huangry.colorful.geo.mcp.application.model.CreatedMcpAccessTokenResponse;
import org.huangry.colorful.geo.mcp.application.model.McpAccessTokenResponse;
import org.huangry.colorful.geo.mcp.domain.model.CreatedMcpAccessToken;
import org.huangry.colorful.geo.mcp.domain.model.McpAccessToken;
import org.huangry.colorful.geo.mcp.domain.service.McpAccessTokenService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * <pre>
 * MCP 访问令牌的应用用例：管理页新建、查看、吊销令牌，/mcp 入口校验令牌
 *
 * 负责：
 * - 把页面请求交给令牌领域服务，把领域模型显式转换为接口输出
 *
 * 核心入口：
 * - createMcpAccessToken(...)、listMcpAccessTokens()、revokeMcpAccessToken(...)：「MCP 令牌」管理页调用
 * - authenticateMcpAccessToken(...)：/mcp 的令牌过滤器在每个请求上调用
 *
 * 不负责：
 * - 令牌生成、哈希、名称校验和有效性判断（McpAccessTokenService）
 * - 读请求头、返回 401（presentation/mcp 的令牌过滤器与过滤链）
 * </pre>
 */
@Service
public class McpAccessTokenBusiness {
    @Resource
    private McpAccessTokenService tokenService;

    /**
     * 新建令牌，明文只在这一次返回。
     *
     * @param request 令牌名称
     * @return 令牌资料和明文
     * @throws IllegalArgumentException 名称为空或过长
     */
    public CreatedMcpAccessTokenResponse createMcpAccessToken(CreateMcpAccessTokenRequest request) {
        CreatedMcpAccessToken created = tokenService.createToken(request == null ? null : request.tokenName());
        return new CreatedMcpAccessTokenResponse(toResponse(created.token()), created.plainToken());
    }

    /**
     * 列出全部令牌，新建的在前，包括已吊销的；令牌数量少，不分页。
     *
     * @return 全部令牌，没有时为空列表
     */
    public List<McpAccessTokenResponse> listMcpAccessTokens() {
        return tokenService.listTokens().stream().map(this::toResponse).toList();
    }

    /**
     * 吊销令牌，吊销后用它的请求立即被拒绝；已吊销的再次吊销不改动。
     *
     * @param tokenId 令牌 ID
     * @return 吊销后的令牌
     * @throws java.util.NoSuchElementException 令牌不存在
     */
    public McpAccessTokenResponse revokeMcpAccessToken(long tokenId) {
        return toResponse(tokenService.revokeToken(tokenId));
    }

    /**
     * 校验 /mcp 请求带来的令牌。
     *
     * @param plainToken 请求头里 Bearer 后面的令牌明文，可为 null
     * @return 有效时为令牌资料，格式不对、不存在或已吊销时为空
     */
    public Optional<McpAccessTokenResponse> authenticateMcpAccessToken(String plainToken) {
        return tokenService.authenticateToken(plainToken).map(this::toResponse);
    }

    /**
     * 领域模型转为接口输出。
     *
     * @param token 令牌资料
     * @return 管理页显示的令牌
     */
    private McpAccessTokenResponse toResponse(McpAccessToken token) {
        return new McpAccessTokenResponse(token.id(), token.tokenName(), token.tokenPrefix(),
                token.lastUsedAt(), token.revokedAt(), token.createdAt());
    }
}
