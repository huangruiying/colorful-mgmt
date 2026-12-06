package org.huangry.colorful.geo.boot.presentation.controller;

import org.huangry.colorful.geo.mcp.application.McpAccessTokenBusiness;
import org.huangry.colorful.geo.mcp.application.model.CreateMcpAccessTokenRequest;
import org.huangry.colorful.geo.mcp.application.model.CreatedMcpAccessTokenResponse;
import org.huangry.colorful.geo.mcp.application.model.McpAccessTokenResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** MCP 令牌管理接口契约：新建返回 201 并带一次明文，列表与吊销不带明文和哈希，名称不合规 400，令牌不存在 404。 */
class MgmtMcpAccessTokenControllerTest {
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 3, 10, 0);
    private final McpAccessTokenBusiness business = mock(McpAccessTokenBusiness.class);
    private final MockMvc mvc = createMvc();

    /** 新建返回 201，响应里带令牌资料和明文，不带哈希。 */
    @Test
    void shouldCreateTokenAndReturnPlainTokenOnce() throws Exception {
        when(business.createMcpAccessToken(new CreateMcpAccessTokenRequest("本机 Cursor")))
                .thenReturn(new CreatedMcpAccessTokenResponse(token(null), "cmgmt_plain"));

        mvc.perform(post("/mcp/access-tokens").contentType(MediaType.APPLICATION_JSON).content("{\"tokenName\":\"本机 Cursor\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.plainToken").value("cmgmt_plain"))
                .andExpect(jsonPath("$.token.tokenName").value("本机 Cursor"))
                .andExpect(jsonPath("$.token.tokenPrefix").value("cmgmt_abcdef"))
                .andExpect(jsonPath("$.token.tokenHash").doesNotExist());
    }

    /** 列表和吊销只返回可公开的字段；吊销后带吊销时间。 */
    @Test
    void shouldListAndRevokeTokens() throws Exception {
        when(business.listMcpAccessTokens()).thenReturn(List.of(token(null)));
        when(business.revokeMcpAccessToken(3L)).thenReturn(token(CREATED_AT.plusHours(1)));

        mvc.perform(get("/mcp/access-tokens")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(3))
                .andExpect(jsonPath("$[0].tokenPrefix").value("cmgmt_abcdef"))
                .andExpect(jsonPath("$[0].revokedAt").doesNotExist())
                .andExpect(jsonPath("$[0].plainToken").doesNotExist());
        mvc.perform(post("/mcp/access-tokens/3/revoke")).andExpect(status().isOk())
                .andExpect(jsonPath("$.revokedAt").exists());
    }

    /** 名称不合规返回 400 并带原因，吊销不存在的令牌返回 404。 */
    @Test
    void shouldExplainRejectedNameAndMissingToken() throws Exception {
        when(business.createMcpAccessToken(any())).thenThrow(new IllegalArgumentException("请填写令牌名称"));
        when(business.revokeMcpAccessToken(9L)).thenThrow(new NoSuchElementException("MCP 令牌不存在"));

        mvc.perform(post("/mcp/access-tokens").contentType(MediaType.APPLICATION_JSON).content("{\"tokenName\":\" \"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("请填写令牌名称"));
        mvc.perform(post("/mcp/access-tokens/9/revoke"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.detail").value("MCP 令牌不存在"));
    }

    /**
     * @param revokedAt 吊销时间，有效令牌为 null
     * @return 管理页显示的令牌
     */
    private static McpAccessTokenResponse token(LocalDateTime revokedAt) {
        return new McpAccessTokenResponse(3L, "本机 Cursor", "cmgmt_abcdef", null, revokedAt, CREATED_AT);
    }

    /** @return 注入模拟业务的独立 MVC */
    private MockMvc createMvc() {
        var controller = new MgmtMcpAccessTokenController();
        ReflectionTestUtils.setField(controller, "mcpAccessTokenBusiness", business);
        return MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler()).build();
    }
}
