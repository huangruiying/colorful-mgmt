package org.huangry.colorful.geo.mcp.presentation;

import io.modelcontextprotocol.server.transport.HeaderAccessor;
import io.modelcontextprotocol.server.transport.ServerHttpHeaderValidator;
import io.modelcontextprotocol.server.transport.ServerTransportSecurityException;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * <pre>
 * /mcp 请求的来源（Origin 请求头）校验：挡住网页借浏览器调用本服务，命令行、桌面端和浏览器扩展里的 agent 都能连
 *
 * 负责：
 * - 没带 Origin：放行。命令行、桌面端、IDE 里的 agent 一般不带，不存在网页借浏览器调用的风险
 * - 网页来源（http://、https://）和不透明来源 null：返回 403。DNS 重绑定和沙箱 iframe 带出的只会是这几类
 * - 浏览器扩展（chrome-extension:// 等）和应用自己的协议：放行，网页伪造不出这类来源
 * - 既不是「协议://…」也不是 null 的值：返回 403，浏览器不会发这种值
 *
 * 核心入口：
 * - validate(...)：MCP 传输处理每个 /mcp 请求前调用，由 McpServerConfig 装配
 *
 * 约束：
 * - 令牌校验在它之前完成（McpTokenAuthenticationFilter），这里放行不代表可以不带令牌
 * - 不维护允许名单、不加配置项：目前没有网页形式的客户端；以后要接，再给 http(s) 来源加名单
 * - 不校验 Host，部署地址由运维决定
 *
 * 说明：
 * - MCP 规范要求服务端校验 Origin，来源不合格时返回 403；没带 Origin 的请求不拒绝（TypeScript SDK 按 2025-11-25 规范同样处理）
 * - 2026-12-03 实测：Chrome 扩展形式的 MCP 客户端带 Origin: chrome-extension://扩展ID，原来“带 Origin 一律拒绝”的做法会让它收到 403
 * </pre>
 */
@Slf4j
public class McpOriginValidator implements ServerHttpHeaderValidator {
    private static final String ORIGIN_HEADER = "Origin";
    /** 浏览器给沙箱 iframe、本地文件等不透明来源发的值，网页可以主动造出来。 */
    private static final String OPAQUE_ORIGIN = "null";
    /** 网页才有的来源协议。 */
    private static final Set<String> WEB_SCHEMES = Set.of("http", "https");
    private static final String SCHEME_SEPARATOR = "://";
    /** 不合格时的 HTTP 状态，MCP 规范要求 403。 */
    private static final int REJECTED_STATUS = 403;
    /** 拒绝时给客户端的原因，与 SDK 自带校验的提示一致。 */
    private static final String REJECTED_MESSAGE = "Invalid Origin header";

    /**
     * 校验一个 /mcp 请求的来源，不合格时拒绝，请求不进入 MCP 服务。
     *
     * @param headers 请求头
     * @throws ServerTransportSecurityException 来源是网页、不透明来源或格式不对，状态码 403
     */
    @Override
    public void validate(HeaderAccessor headers) throws ServerTransportSecurityException {
        // 1. 没带 Origin 的是非浏览器客户端，不存在网页借浏览器调用的风险
        String origin = readOrigin(headers);
        if (origin == null) {
            return;
        }

        // 2. 网页、不透明来源和格式不对的来源拒绝；浏览器扩展和应用自己的协议放行
        if (shouldRejectOrigin(origin)) {
            log.warn("MCP 请求来源被拒绝 origin={}", origin);
            throw new ServerTransportSecurityException(REJECTED_STATUS, REJECTED_MESSAGE);
        }
    }

    /**
     * 取请求带的 Origin；浏览器只会发一个，有多个时按第一个判断，与 SDK 自带校验一致。
     *
     * @param headers 请求头
     * @return 去掉首尾空白的来源，没带或为空白时为 null
     */
    private String readOrigin(HeaderAccessor headers) {
        List<String> values = headers.getHeader(ORIGIN_HEADER);
        if (values == null || values.isEmpty() || values.get(0) == null || values.get(0).isBlank()) {
            return null;
        }
        return values.get(0).trim();
    }

    /**
     * 判断来源是否要拒绝：不透明来源 null、写不成「协议://…」的值、http 和 https 网页来源。
     *
     * @param origin 请求带的来源，非空白
     * @return 要拒绝时为 true
     */
    private boolean shouldRejectOrigin(String origin) {
        // 不透明来源不能放行：网页用沙箱 iframe 就能带出 null
        if (OPAQUE_ORIGIN.equalsIgnoreCase(origin)) {
            return true;
        }
        // 写不成「协议://…」的值浏览器不会发，按不合格处理
        int separator = origin.indexOf(SCHEME_SEPARATOR);
        if (separator <= 0) {
            return true;
        }
        // 剩下的只按协议区分：网页协议拒绝，浏览器扩展和应用自己的协议放行
        String scheme = origin.substring(0, separator).toLowerCase(Locale.ROOT);
        return WEB_SCHEMES.contains(scheme);
    }
}
