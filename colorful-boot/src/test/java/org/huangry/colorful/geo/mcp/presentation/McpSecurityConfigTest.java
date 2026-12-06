package org.huangry.colorful.geo.mcp.presentation;

import jakarta.servlet.http.HttpServletRequest;
import org.huangry.colorful.geo.mcp.application.McpAccessTokenBusiness;
import org.huangry.colorful.geo.mcp.application.model.McpAccessTokenResponse;
import org.huangry.colorful.geo.boot.infrastructure.config.security.AdminHomePageConfig;
import org.huangry.colorful.geo.boot.infrastructure.config.security.AdminSecurityConfig;
import org.huangry.colorful.geo.boot.infrastructure.config.security.LoginAttemptLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 在真实的 Spring Security 过滤链上验证 /mcp 专用链与后台链并存：/mcp 只认 MCP 令牌、不要跨站令牌、不建会话；
 * 后台登录会话进不了 /mcp，MCP 令牌也进不了后台接口，包括路径在 /mcp/ 下的令牌管理接口。
 * 只加载两套安全配置与探针接口，令牌校验用模拟业务，不连接数据库。
 */
@SpringJUnitWebConfig(McpSecurityConfigTest.TestConfig.class)
class McpSecurityConfigTest {
    private static final String PASSWORD = "correct-password";
    private static final String VALID_TOKEN = "cmgmt_" + "v".repeat(43);

    @Autowired
    private WebApplicationContext context;
    /** 模拟的令牌校验用例；用 @MockBean 注册，不会被 Spring 当成真实 Business 去注入它的依赖，每个测试后自动重置。 */
    @MockBean
    private McpAccessTokenBusiness business;
    private MockMvc mvc;

    @DynamicPropertySource
    static void adminAccount(DynamicPropertyRegistry registry) {
        registry.add("admin.login.username", () -> "admin");
        registry.add("admin.login.password-hash", () -> new BCryptPasswordEncoder().encode(PASSWORD));
    }

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(business.authenticateMcpAccessToken(VALID_TOKEN)).thenReturn(Optional.of(
                new McpAccessTokenResponse(3L, "本机 Cursor", "cmgmt_vvvvvv", null, null, LocalDateTime.of(2026, 12, 3, 10, 0))));
    }

    /** 不带令牌返回 401，告诉客户端用 Bearer 令牌，不查库。 */
    @Test
    void shouldRejectMcpRequestWithoutToken() throws Exception {
        mvc.perform(post("/mcp").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.detail").value("缺少或无效的 MCP 令牌"));
        verify(business, never()).authenticateMcpAccessToken(any());
    }

    /** 无效或已吊销的令牌返回 401，响应不区分原因。 */
    @Test
    void shouldRejectInvalidOrRevokedToken() throws Exception {
        mvc.perform(post("/mcp").header(HttpHeaders.AUTHORIZATION, "Bearer cmgmt_" + "x".repeat(43))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("缺少或无效的 MCP 令牌"));
    }

    /** 有效令牌不需要跨站令牌即可调用，认证方案名不区分大小写；令牌名称带给后续处理，不建会话。 */
    @Test
    void shouldAcceptValidTokenWithoutCsrfOrSession() throws Exception {
        MvcResult result = mvc.perform(post("/mcp").header(HttpHeaders.AUTHORIZATION, "bearer " + VALID_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(content().string("本机 Cursor"))
                .andReturn();
        assertNull(result.getRequest().getSession(false));
    }

    /** 已登录后台的会话不带 MCP 令牌也进不了 /mcp。 */
    @Test
    void shouldNotAcceptAdminSessionOnMcp() throws Exception {
        MockHttpSession session = (MockHttpSession) mvc.perform(formLogin("/login").user("admin").password(PASSWORD))
                .andReturn().getRequest().getSession();

        mvc.perform(post("/mcp").session(session).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    /** MCP 令牌进不了后台接口：后台链不认 Bearer 令牌，也不会去校验它。 */
    @Test
    void shouldNotAcceptMcpTokenOnAdminApi() throws Exception {
        mvc.perform(get("/probe").header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
        verify(business, never()).authenticateMcpAccessToken(any());
    }

    /**
     * 令牌管理接口的路径在 /mcp/ 下，但仍归后台过滤链管：拿着有效的 MCP 令牌进不去，令牌也不会被拿去校验；
     * 要后台登录，写操作还要带跨站令牌。MCP 链的匹配范围一旦被放宽到 /mcp/ 下的路径，本用例会失败。
     */
    @Test
    void shouldKeepAccessTokenManagementUnderAdminLoginInsteadOfMcpToken() throws Exception {
        mvc.perform(get("/mcp/access-tokens").header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
        // 没有跨站令牌的写请求在后台链上先被拒绝；如果落到 MCP 链，有效令牌会直接放行
        mvc.perform(post("/mcp/access-tokens").header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
        verify(business, never()).authenticateMcpAccessToken(any());

        MockHttpSession session = (MockHttpSession) mvc.perform(formLogin("/login").user("admin").password(PASSWORD))
                .andReturn().getRequest().getSession();
        mvc.perform(get("/mcp/access-tokens").session(session).accept(MediaType.APPLICATION_JSON)).andExpect(status().isOk());
        mvc.perform(post("/mcp/access-tokens").session(session).accept(MediaType.APPLICATION_JSON)).andExpect(status().isForbidden());
        mvc.perform(post("/mcp/access-tokens").session(session).with(csrf().asHeader()).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({AdminSecurityConfig.class, AdminHomePageConfig.class, LoginAttemptLimiter.class, McpSecurityConfig.class, ProbeController.class})
    static class TestConfig {
    }

    /** /mcp 代表 MCP 传输（返回过滤器写入的令牌名称），/probe 代表任意需要后台登录的接口，/mcp/access-tokens 代表令牌管理接口。 */
    @RestController
    static class ProbeController {
        @PostMapping(value = "/mcp", produces = "text/plain;charset=UTF-8")
        String mcp(HttpServletRequest request) {
            return String.valueOf(request.getAttribute(McpTokenAuthenticationFilter.TOKEN_NAME_ATTRIBUTE));
        }

        @GetMapping("/probe")
        String read() {
            return "{}";
        }

        @GetMapping("/mcp/access-tokens")
        String listTokens() {
            return "[]";
        }

        @PostMapping("/mcp/access-tokens")
        String createToken() {
            return "{}";
        }
    }
}
