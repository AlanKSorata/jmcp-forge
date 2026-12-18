package io.jmcpforge.verify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用 JDK 内置 HttpServer 内嵌脚本化 server 验证 HttpHarness，
 * 行为按实测复刻：initialize=application/json + Mcp-Session-Id 响应头；
 * tools 调用=text/event-stream（SSE data 行）。
 */
class HttpHarnessTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void passesAgainstEmbeddedServer() throws Exception {
        AtomicBoolean sawSessionHeader = new AtomicBoolean(false);
        HttpServer server = scriptServer(sawSessionHeader, false);
        server.start();
        try {
            Report report = new HttpHarness().run(HttpClient.newHttpClient(),
                    URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/mcp"));

            assertTrue(report.ok(), () -> "有步骤未通过: " + report.steps());
            assertEquals(5, report.steps().size(), "应有 5 个验收步骤");
            assertTrue(sawSessionHeader.get(), "harness 应在会话内请求中携带 Mcp-Session-Id");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void detectsNonJsonResponse() throws Exception {
        HttpServer server = scriptServer(new AtomicBoolean(false), true);
        server.start();
        try {
            Report report = new HttpHarness().run(HttpClient.newHttpClient(),
                    URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/mcp"));

            assertFalse(report.ok(), "非 JSON 响应体应当判失败");
            assertTrue(report.steps().stream().anyMatch(s -> !s.ok() && s.name().equals("initialize")),
                    "initialize 步骤应失败: " + report.steps());
        } finally {
            server.stop(0);
        }
    }

    /**
     * @param broken true 时 initialize 返回 HTML（模拟非 JSON 响应）
     */
    private HttpServer scriptServer(AtomicBoolean sawSessionHeader, boolean broken) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicReference<String> session = new AtomicReference<>(UUID.randomUUID().toString());
        server.createContext("/mcp", exchange -> {
            try {
                String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                JsonNode req = MAPPER.readTree(request);
                String contentType = "application/json";
                String body = "{}";

                if (!req.has("id")) {
                    // notifications/initialized：202 无响应体
                    exchange.sendResponseHeaders(202, -1);
                    exchange.close();
                    return;
                }
                if (session.get() != null && exchange.getRequestHeaders().containsKey("Mcp-Session-Id")) {
                    sawSessionHeader.set(true);
                }
                long id = req.path("id").asLong(-1);
                if (id == 1) {
                    body = broken
                            ? "<html>502 Bad Gateway</html>"
                            : "{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{\"protocolVersion\":\"2024-11-05\","
                                    + "\"capabilities\":{\"tools\":{}},\"serverInfo\":{\"name\":\"fake-http\",\"version\":\"0.0.1\"}}}";
                    exchange.getResponseHeaders().add("Mcp-Session-Id", session.get());
                } else {
                    contentType = "text/event-stream";
                    String json = switch ((int) id) {
                        case 2 -> "{\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"tools\":[{\"name\":\"echo\"},{\"name\":\"weather\"}]}}";
                        case 3 -> "{\"jsonrpc\":\"2.0\",\"id\":3,\"result\":{\"content\":[{\"type\":\"text\","
                                + "\"text\":\"Hangzhou: 晴, 18°C (mock)\"}]}}";
                        case 4 -> "{\"jsonrpc\":\"2.0\",\"id\":4,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"你好\"}]}}";
                        default -> "{}";
                    };
                    body = "event:message\nid:" + session.get() + "\ndata: " + json + "\n\n";
                }
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", contentType);
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            } catch (IOException ignored) {
                // 客户端断开属正常
            }
        });
        return server;
    }
}
