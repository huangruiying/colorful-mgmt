package org.huangry.colorful.geo.mcp.presentation;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.huangry.colorful.geo.mcp.application.McpAccessTokenBusiness;
import org.huangry.colorful.geo.mcp.application.model.McpAccessTokenResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * <pre>
 * /mcp 请求的令牌过滤器：读请求头 Authorization: Bearer 里的 MCP 令牌，有效时把请求标记为已登录
 *
 * 负责：
 * - 取 Bearer 令牌交给 McpAccessTokenBusiness 校验；有效时写入登录身份，并把令牌 ID、名称放进请求属性，供工具调用日志使用
 * - 缺少或无效时不写身份、只记 warn，交给过滤链的未登录处理返回 401
 *
 * 核心入口：
 * - doFilterInternal(...)：由 McpSecurityConfig 放进 /mcp 专用过滤链，每个 /mcp 请求调用一次
 *
 * 约束：
 * - 不注册成 Spring Bean：注册后 Spring Boot 会把它挂到所有请求上，后台页面也会经过它
 * - 令牌明文不写日志；“不存在”和“已吊销”不区分，日志与响应都不告诉对方原因
 *
 * 不负责：
 * - 令牌是否有效的判断（McpAccessTokenService）
 * - 返回 401 响应（McpSecurityConfig 的未登录处理）
 * </pre>
 */
@Slf4j
public class McpTokenAuthenticationFilter extends OncePerRequestFilter {
    /** 请求属性与工具上下文里令牌 ID 的键。 */
    public static final String TOKEN_ID_ATTRIBUTE = McpTokenAuthenticationFilter.class.getName() + ".tokenId";
    /** 请求属性与工具上下文里令牌名称的键。 */
    public static final String TOKEN_NAME_ATTRIBUTE = McpTokenAuthenticationFilter.class.getName() + ".tokenName";
    /** 通过校验的 MCP 请求的角色；只用于 /mcp 过滤链，后台接口不认。 */
    static final String MCP_ROLE = "ROLE_MCP";
    private static final String BEARER_SCHEME = "Bearer ";

    private final McpAccessTokenBusiness mcpAccessTokenBusiness;

    /**
     * @param mcpAccessTokenBusiness 令牌校验用例
     */
    public McpTokenAuthenticationFilter(McpAccessTokenBusiness mcpAccessTokenBusiness) {
        this.mcpAccessTokenBusiness = mcpAccessTokenBusiness;
    }

    /**
     * 校验请求带来的令牌，有效时写入登录身份；无论结果如何都继续过滤链，由后面的授权判断决定放行还是 401。
     *
     * @param request /mcp 请求
     * @param response 响应
     * @param filterChain 后续过滤器
     * @throws ServletException 后续过滤器失败
     * @throws IOException 后续过滤器读写失败
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        // 1. 取 Bearer 令牌；没有时不查库
        String plainToken = readBearerToken(request);
        if (plainToken == null) {
            log.warn("MCP 请求缺少令牌 clientIp={}", request.getRemoteAddr());
            filterChain.doFilter(request, response);
            return;
        }

        // 2. 校验令牌；无效时不写身份，交给未登录处理返回 401
        Optional<McpAccessTokenResponse> token = mcpAccessTokenBusiness.authenticateMcpAccessToken(plainToken);
        if (token.isEmpty()) {
            log.warn("MCP 令牌无效或已吊销 clientIp={}", request.getRemoteAddr());
            filterChain.doFilter(request, response);
            return;
        }

        // 3. 写入登录身份和令牌信息，继续处理
        authenticateRequest(request, token.get());
        filterChain.doFilter(request, response);
    }

    /**
     * 读取 Authorization 请求头里的 Bearer 令牌；认证方案名不区分大小写。
     *
     * @param request /mcp 请求
     * @return 令牌明文，没有 Bearer 令牌时为 null
     */
    private String readBearerToken(HttpServletRequest request) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.regionMatches(true, 0, BEARER_SCHEME, 0, BEARER_SCHEME.length())) {
            return null;
        }
        String plainToken = authorization.substring(BEARER_SCHEME.length()).trim();
        return plainToken.isEmpty() ? null : plainToken;
    }

    /**
     * 把通过校验的令牌写成本次请求的登录身份；过滤链不建会话，身份只在本次请求内有效。
     *
     * @param request /mcp 请求
     * @param token 通过校验的令牌
     */
    private void authenticateRequest(HttpServletRequest request, McpAccessTokenResponse token) {
        SecurityContext context = SecurityContextHolder.getContextHolderStrategy().createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "mcp-token:" + token.id(), null, AuthorityUtils.createAuthorityList(MCP_ROLE)));
        SecurityContextHolder.getContextHolderStrategy().setContext(context);
        request.setAttribute(TOKEN_ID_ATTRIBUTE, token.id());
        request.setAttribute(TOKEN_NAME_ATTRIBUTE, token.tokenName());
    }
}
