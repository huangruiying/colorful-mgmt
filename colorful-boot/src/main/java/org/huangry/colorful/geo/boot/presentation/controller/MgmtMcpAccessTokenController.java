package org.huangry.colorful.geo.boot.presentation.controller;

import jakarta.annotation.Resource;
import org.huangry.colorful.geo.mcp.application.McpAccessTokenBusiness;
import org.huangry.colorful.geo.mcp.application.model.CreateMcpAccessTokenRequest;
import org.huangry.colorful.geo.mcp.application.model.CreatedMcpAccessTokenResponse;
import org.huangry.colorful.geo.mcp.application.model.McpAccessTokenResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * <pre>
 * MCP 令牌管理接口：「MCP 令牌」管理页新建、查看、吊销令牌
 *
 * 负责：
 * - GET /mcp/access-tokens 列出全部令牌，POST /mcp/access-tokens 新建令牌，POST /mcp/access-tokens/{id}/revoke 吊销令牌
 *
 * 核心入口：
 * - createMcpAccessToken(...)：管理页「+ 新建令牌」窗口提交时调用，响应里带一次令牌明文
 * - listMcpAccessTokens()、revokeMcpAccessToken(...)：管理页加载列表、点「吊销」时调用
 *
 * 约束：
 * - 走后台登录与跨站令牌校验，和其他管理接口一样；这些接口不能用 MCP 令牌调用
 * - 路径在 /mcp/ 下，但只认 MCP 令牌的过滤链只匹配 /mcp 这一个地址（McpSecurityConfig），本接口归后台过滤链管；
 *   McpSecurityConfigTest 守着这条边界，改任一处的路径匹配都要让它保持通过
 * - 令牌明文不写日志；参数错误 400、令牌不存在 404 由 GlobalExceptionHandler 统一处理
 *
 * 不负责：
 * - 令牌生成、校验与吊销规则（McpAccessTokenBusiness 及其调用的领域服务）
 * </pre>
 */
@RestController
@RequestMapping("/mcp/access-tokens")
public class MgmtMcpAccessTokenController {
    @Resource
    private McpAccessTokenBusiness mcpAccessTokenBusiness;

    /**
     * 列出全部令牌，新建的在前，包括已吊销的。
     *
     * @return 全部令牌
     */
    @GetMapping
    public List<McpAccessTokenResponse> listMcpAccessTokens() {
        return mcpAccessTokenBusiness.listMcpAccessTokens();
    }

    /**
     * 新建令牌，响应里带一次令牌明文，之后无法再取回。
     *
     * @param request 令牌名称
     * @return 令牌资料和明文
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedMcpAccessTokenResponse createMcpAccessToken(@RequestBody CreateMcpAccessTokenRequest request) {
        return mcpAccessTokenBusiness.createMcpAccessToken(request);
    }

    /**
     * 吊销令牌，已吊销的再次吊销不改动。
     *
     * @param id 令牌 ID
     * @return 吊销后的令牌
     */
    @PostMapping("/{id}/revoke")
    public McpAccessTokenResponse revokeMcpAccessToken(@PathVariable("id") long id) {
        return mcpAccessTokenBusiness.revokeMcpAccessToken(id);
    }
}
