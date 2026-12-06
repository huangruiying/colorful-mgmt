package org.huangry.colorful.geo.mcp.presentation;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.huangry.colorful.geo.mcp.application.McpAccessTokenBusiness;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * <pre>
 * /mcp 入口的专用安全过滤链：只认请求头里的 MCP 令牌，不认后台登录会话
 *
 * 负责：
 * - 只匹配 /mcp 这一个地址，排在后台过滤链（AdminSecurityConfig）前面；后台原有的登录、会话和跨站令牌校验不改
 * - /mcp/ 下的其他路径不归本链管：令牌管理接口 /mcp/access-tokens 仍走后台登录与跨站令牌校验，不能用 MCP 令牌调用
 * - 每个请求都要带有效令牌，缺少或无效返回 401 并带 WWW-Authenticate: Bearer
 *
 * 核心入口：
 * - mcpSecurityFilterChain(...)：Spring Security 启动时装配
 *
 * 约束：
 * - 不建会话、不保存请求、不认后台 Cookie；后台接口也不认 MCP 令牌
 * - 不做跨站令牌校验（2026-12-03 用户同意）：令牌必须显式写在请求头里，跨站页面带不上，跨站请求伪造不成立
 * - 匹配规则用 AntPathRequestMatcher：/mcp 由 MCP 传输 Servlet 处理，不是 Spring MVC 接口
 * - 匹配范围不能放宽成 /mcp/**：那样令牌管理接口会变成拿着 MCP 令牌就能新建、吊销令牌，而且没有跨站令牌校验
 *
 * 不负责：
 * - 令牌是否有效的判断（McpTokenAuthenticationFilter 调用的 McpAccessTokenBusiness）
 * - 来自浏览器的跨源请求拦截（McpServerConfig 里传输层的 Origin 校验）
 * </pre>
 */
@Configuration
public class McpSecurityConfig {
    /** MCP 入口地址，传输 Servlet 与过滤链共用。 */
    public static final String MCP_ENDPOINT = "/mcp";
    /** 401 响应体，写法与后台接口的 ProblemDetail 一致。 */
    private static final String UNAUTHENTICATED_BODY =
            "{\"type\":\"about:blank\",\"title\":\"Unauthorized\",\"status\":401,\"detail\":\"缺少或无效的 MCP 令牌\"}";

    @Resource
    private McpAccessTokenBusiness mcpAccessTokenBusiness;

    /**
     * 组装 /mcp 专用过滤链：令牌校验、未登录处理与响应头。
     *
     * @param http Spring Security 配置入口
     * @return 只作用于 /mcp 的过滤链
     * @throws Exception Spring Security 组装失败
     */
    @Bean
    @Order(1)
    public SecurityFilterChain mcpSecurityFilterChain(HttpSecurity http) throws Exception {
        // 1. 范围与授权：只管 /mcp，每个请求都要通过令牌校验
        http.securityMatcher(new AntPathRequestMatcher(MCP_ENDPOINT))
                .authorizeHttpRequests(authorize -> authorize.anyRequest().hasAuthority(McpTokenAuthenticationFilter.MCP_ROLE));
        // 2. 无状态：不建会话、不保存请求；令牌在请求头里，不需要跨站令牌
        http.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .csrf(csrf -> csrf.disable());
        // 3. 令牌校验放在匿名身份之前；没有通过的请求由未登录处理返回 401
        http.addFilterBefore(new McpTokenAuthenticationFilter(mcpAccessTokenBusiness), AnonymousAuthenticationFilter.class)
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(this::rejectUnauthenticated)
                        .accessDeniedHandler((request, response, error) -> writeUnauthenticated(response)));
        // 4. 与后台一致，声明不被搜索引擎收录
        http.headers(headers -> headers.addHeaderWriter(new StaticHeadersWriter("X-Robots-Tag", "noindex, nofollow")));
        return http.build();
    }

    /**
     * 未通过令牌校验：返回 401。
     *
     * @param request /mcp 请求
     * @param response 响应
     * @param exception 未登录原因，不写进响应
     * @throws IOException 写响应失败
     */
    private void rejectUnauthenticated(HttpServletRequest request, HttpServletResponse response,
                                       AuthenticationException exception) throws IOException {
        writeUnauthenticated(response);
    }

    /**
     * 写 401 响应：带 WWW-Authenticate: Bearer，告诉客户端用 Bearer 令牌；不区分缺少、无效还是已吊销。
     *
     * @param response 响应
     * @throws IOException 写响应失败
     */
    private void writeUnauthenticated(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(UNAUTHENTICATED_BODY);
    }
}
