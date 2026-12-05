package org.huangry.colorful.geo.presentation.mcp;

import io.modelcontextprotocol.server.transport.HeaderAccessor;
import io.modelcontextprotocol.server.transport.ServerTransportSecurityException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * /mcp 来源校验：没带 Origin、浏览器扩展和应用自己的协议放行；网页来源、null 和格式不对的来源返回 403。
 */
class McpOriginValidatorTest {
    private final McpOriginValidator validator = new McpOriginValidator();

    /** 命令行、桌面端等不带 Origin 的客户端放行，空白值同样视为没带。 */
    @Test
    void shouldAllowRequestWithoutOrigin() {
        assertDoesNotThrow(() -> validator.validate(headers(null)));
        assertDoesNotThrow(() -> validator.validate(headers("  ")));
    }

    /** 浏览器扩展和应用自己的协议，网页伪造不出来，放行。 */
    @Test
    void shouldAllowBrowserExtensionAndAppOrigins() {
        assertDoesNotThrow(() -> validator.validate(headers("chrome-extension://fegljpdmcelggklihkibdkbppbfgnlfa")));
        assertDoesNotThrow(() -> validator.validate(headers("moz-extension://3f1e2d4c-0000-4000-8000-000000000000")));
        assertDoesNotThrow(() -> validator.validate(headers("vscode-webview://abc123")));
    }

    /** 网页来源一律拒绝，协议大小写不影响判断，本机地址的网页也不例外。 */
    @Test
    void shouldRejectWebOrigins() {
        assertRejected("https://evil.example");
        assertRejected("http://127.0.0.1:3000");
        assertRejected("HTTPS://EVIL.EXAMPLE");
    }

    /** 不透明来源 null（网页用沙箱 iframe 就能造出）和格式不对的值拒绝。 */
    @Test
    void shouldRejectOpaqueAndMalformedOrigins() {
        assertRejected("null");
        assertRejected("evil.example");
        assertRejected("://no-scheme");
    }

    /**
     * @param origin 请求带的来源
     */
    private void assertRejected(String origin) {
        ServerTransportSecurityException exception = assertThrows(ServerTransportSecurityException.class,
                () -> validator.validate(headers(origin)), origin);
        assertEquals(403, exception.getStatusCode(), origin);
    }

    /**
     * @param origin Origin 请求头，没有时为 null
     * @return 只带这一个请求头的请求头读取器
     */
    private static HeaderAccessor headers(String origin) {
        return new HeaderAccessor() {
            @Override
            public List<String> getHeader(String name) {
                return origin != null && "Origin".equalsIgnoreCase(name) ? List.of(origin) : List.of();
            }

            @Override
            public List<String> getHeaderNames() {
                return origin == null ? List.of() : List.of("Origin");
            }
        };
    }
}
