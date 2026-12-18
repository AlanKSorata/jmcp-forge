package io.jmcpforge.verify;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Streamable HTTP JSON-RPC 冒烟 harness（✱D1/D3 按实测行为实现）。
 *
 * <p>实测（Spring AI webmvc starter + STREAMABLE）：
 * initialize 响应为 application/json；tools 调用响应为 text/event-stream（SSE，取 data: 行）；
 * initialize 响应头返回 Mcp-Session-Id，后续请求必须携带。</p>
 *
 * <p>验收目标固定为 jmcpforge 自己拉起的本机 server（127.0.0.1 随机端口），
 * 本类不接收用户输入 URL——不提供通用远程抓取能力。</p>
 */
public class HttpHarness {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(20);

    public Report run(HttpClient client, URI endpoint) {
        List<Step> steps = new ArrayList<>();
        // Mcp-Session-Id（✱D3：initialize 响应头返回，后续请求必带）
        String[] session = new String[]{null};

        // 1. initialize
        JsonNode init = post(client, endpoint, session, 1,
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":"
                        + "{\"protocolVersion\":\"2024-11-05\",\"capabilities\":{},"
                        + "\"clientInfo\":{\"name\":\"jmcpforge-harness\",\"version\":\"0.1.0\"}}}",
                steps, "initialize");
        if (init != null) {
            String serverName = init.path("result").path("serverInfo").path("name").asText("");
            String protocol = init.path("result").path("protocolVersion").asText("");
            steps.add(new Step("initialize", !serverName.isEmpty(),
                    "serverInfo.name=" + serverName + ", protocol=" + protocol));

            // 2. initialized 通知（无 id，期望 2xx）
            notifyInitialized(client, endpoint, session, steps);

            // 3. tools/list
            JsonNode tools = post(client, endpoint, session, 2,
                    "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}", steps, "tools/list");
            if (tools != null) {
                List<String> names = new ArrayList<>();
                for (JsonNode t : tools.path("result").path("tools")) {
                    names.add(t.path("name").asText());
                }
                boolean found = names.contains("echo") && names.contains("weather");
                steps.add(new Step("tools/list", found,
                        "发现工具: " + names + (found ? "" : "（缺少 echo/weather）")));
            }

            // 4. tools/call weather（确定性 mock）
            JsonNode weather = post(client, endpoint, session, 3,
                    "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\","
                            + "\"params\":{\"name\":\"weather\",\"arguments\":{\"city\":\"Hangzhou\"}}}",
                    steps, "tools/call weather");
            if (weather != null) {
                String text = weather.path("result").path("content").path(0).path("text").asText("");
                steps.add(new Step("tools/call weather", text.contains("Hangzhou"), "text=" + text));
            }

            // 5. tools/call echo（中文回显，验证编码链路）
            JsonNode echo = post(client, endpoint, session, 4,
                    "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\","
                            + "\"params\":{\"name\":\"echo\",\"arguments\":{\"text\":\"你好\"}}}",
                    steps, "tools/call echo");
            if (echo != null) {
                String text = echo.path("result").path("content").path(0).path("text").asText("");
                steps.add(new Step("tools/call echo", "你好".equals(text), "text=" + text));
            }
        }

        boolean ok = steps.stream().allMatch(Step::ok);
        return new Report(steps, ok);
    }

    /** 发送请求并按 id 匹配响应；失败当场记步骤并返回 null（后续步骤跳过） */
    private JsonNode post(HttpClient client, URI endpoint, String[] session, long expectId,
                          String body, List<Step> steps, String stepName) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(endpoint)
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            if (session[0] != null) {
                builder.header("Mcp-Session-Id", session[0]);
            }
            HttpResponse<String> resp = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            if (session[0] == null) {
                resp.headers().firstValue("Mcp-Session-Id").ifPresent(v -> session[0] = v);
            }
            if (resp.statusCode() >= 300) {
                steps.add(new Step(stepName, false,
                        "HTTP " + resp.statusCode() + ": " + truncate(resp.body())));
                return null;
            }
            JsonNode node = parseBody(resp, steps, stepName);
            if (node == null) {
                return null;
            }
            long id = node.path("id").asLong(-1);
            if (id != expectId) {
                steps.add(new Step(stepName, false, "响应 id 不匹配：期望 " + expectId + "，收到 " + id));
                return null;
            }
            if (node.has("error")) {
                steps.add(new Step(stepName, false,
                        "server 返回 error: " + node.path("error").path("message").asText()));
                return null;
            }
            return node;
        } catch (java.io.IOException e) {
            steps.add(new Step(stepName, false, "请求异常: " + e.getMessage()));
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            steps.add(new Step(stepName, false, "请求被中断"));
            return null;
        }
    }

    private void notifyInitialized(HttpClient client, URI endpoint, String[] session, List<Step> steps) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(endpoint)
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}",
                            StandardCharsets.UTF_8));
            if (session[0] != null) {
                builder.header("Mcp-Session-Id", session[0]);
            }
            HttpResponse<String> resp = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            steps.add(new Step("notifications/initialized", resp.statusCode() < 300,
                    "HTTP " + resp.statusCode()));
        } catch (java.io.IOException e) {
            steps.add(new Step("notifications/initialized", false, "请求异常: " + e.getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            steps.add(new Step("notifications/initialized", false, "请求被中断"));
        }
    }

    /** ✱D1：按 Content-Type 双格式解析——application/json 直接解析；text/event-stream 取最后一条 data: 行 */
    private JsonNode parseBody(HttpResponse<String> resp, List<Step> steps, String stepName) {
        String contentType = resp.headers().firstValue("Content-Type").orElse("").toLowerCase();
        String body = resp.body();
        try {
            if (contentType.contains("text/event-stream")) {
                String data = null;
                for (String line : body.split("\r?\n")) {
                    if (line.startsWith("data:")) {
                        data = line.substring("data:".length()).trim();
                    }
                }
                if (data == null || data.isEmpty()) {
                    steps.add(new Step(stepName, false, "SSE 响应中没有 data 行: " + truncate(body)));
                    return null;
                }
                return MAPPER.readTree(data);
            }
            return MAPPER.readTree(body);
        } catch (JsonProcessingException e) {
            steps.add(new Step(stepName, false, "响应体不是合法 JSON: " + truncate(body)));
            return null;
        }
    }

    private String truncate(String s) {
        return s.length() > 80 ? s.substring(0, 80) + "…" : s;
    }
}
