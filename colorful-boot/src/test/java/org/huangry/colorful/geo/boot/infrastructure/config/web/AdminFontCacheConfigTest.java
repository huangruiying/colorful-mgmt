package org.huangry.colorful.geo.boot.infrastructure.config.web;

import org.huangry.colorful.geo.boot.infrastructure.config.security.AdminSecurityConfig;
import org.huangry.colorful.geo.boot.infrastructure.config.security.LoginAttemptLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 在真实的 Spring Security 过滤链上验证字体文件的缓存：登录后能取到并带 30 天缓存，未登录取不到，其他响应仍然不缓存。
 * 读的是项目里真实的字体文件；只加载安全配置、字体缓存配置与一个探针接口，不连接数据库。
 */
@SpringJUnitWebConfig(AdminFontCacheConfigTest.TestConfig.class)
class AdminFontCacheConfigTest {
    private static final String PASSWORD = "correct-password";
    /** 页面样式里引用的常规字重字体文件；换字体文件时文件名会变，这里跟着改。 */
    private static final String FONT_URL = "/admin/vendor/fonts/noto-sans-sc-5.3.1-400.woff2";

    @Autowired
    private WebApplicationContext context;
    private MockMvc mvc;

    @DynamicPropertySource
    static void adminAccount(DynamicPropertyRegistry registry) {
        registry.add("admin.login.username", () -> "admin");
        registry.add("admin.login.password-hash", () -> new BCryptPasswordEncoder().encode(PASSWORD));
    }

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void shouldServeFontWithThirtyDayPrivateCacheWhenLoggedIn() throws Exception {
        mvc.perform(get(FONT_URL).session(login()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=2592000, private"))
                // 取回的确实是字体文件本身（约 1.1MB），不是登录页或空响应
                .andExpect(result -> assertTrue(result.getResponse().getContentAsByteArray().length > 1_000_000));
    }

    @Test
    void shouldRequireLoginForFont() throws Exception {
        mvc.perform(get(FONT_URL).accept(MediaType.TEXT_HTML))
                .andExpect(redirectedUrl("http://localhost/admin/login.html"));
    }

    /** 字体之外的响应仍由安全配置加上“不缓存”，发版后页面和接口立即取到新内容。 */
    @Test
    void shouldKeepOtherResponsesUncached() throws Exception {
        mvc.perform(get("/probe").session(login()).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")));
    }

    /** @return 已登录的会话 */
    private MockHttpSession login() throws Exception {
        return (MockHttpSession) mvc.perform(formLogin("/login").user("admin").password(PASSWORD))
                .andReturn().getRequest().getSession();
    }

    /** 只装配安全配置、字体缓存配置、限流器与探针接口。 */
    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({AdminSecurityConfig.class, AdminFontCacheConfig.class, LoginAttemptLimiter.class, ProbeController.class})
    static class TestConfig {
    }

    /** 代表任意需要登录的业务接口。 */
    @RestController
    static class ProbeController {
        @GetMapping("/probe")
        String read() {
            return "{}";
        }
    }
}
