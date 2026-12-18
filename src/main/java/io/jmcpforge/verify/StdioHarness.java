package io.jmcpforge.verify;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * stdio JSON-RPC 冒烟 harness（纯流处理核心，不派生进程——进程由调用方创建）。
 *
 * <p>对 MCP server 的输出流执行 initialize → tools/list → tools/call 全链路断言，
 * 并检查 stdout 纯净度（任何非空行必须是合法 JSON）。零外部依赖。</p>
 */
public class StdioHarness {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final long RESPONSE_TIMEOUT_MS = 20_000;

    /**
     * 执行协议冒烟。
     *
     * @param serverOutput server 的 stdout（JSON-RPC 响应行）
     * @param serverInput  server 的 stdin（写入 JSON-RPC 请求行）
     */
    public Report run(Reader serverOutput, Writer serverInput)
            throws IOException, InterruptedException {
        List<Step> steps = new ArrayList<>();

        LinkedBlockingQueue<JsonNode> inbox = new LinkedBlockingQueue<>();
        // stdout 纯净度：任何非空行必须是合法 JSON
        AtomicReference<String> purityViolation = new AtomicReference<>(null);
        Thread reader = new Thread(() -> readLoop(serverOutput, inbox, purityViolation));
        reader.setDaemon(true);
        reader.start();

        // 1. initialize
        writeLine(serverInput, "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":"
                + "{\"protocolVersion\":\"2024-11-05\",\"capabilities\":{},"
                + "\"clientInfo\":{\"name\":\"jmcpforge-harness\",\"version\":\"0.1.0\"}}}");
        JsonNode init = await(inbox, 1, steps, "initialize");
        if (init != null) {
            JsonNode serverInfo = init.path("result").path("serverInfo");
            String serverName = serverInfo.path("name").asText("");
            String protocol = init.path("result").path("protocolVersion").asText("");
            steps.add(new Step("initialize", !serverName.isEmpty(),
                    "serverInfo.name=" + serverName + ", protocol=" + protocol));

            // 2. initialized 通知（无响应）
            writeLine(serverInput, "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}");

            // 3. tools/list
            writeLine(serverInput, "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}");
            JsonNode tools = await(inbox, 2, steps, "tools/list");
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
            writeLine(serverInput, "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\","
                    + "\"params\":{\"name\":\"weather\",\"arguments\":{\"city\":\"Hangzhou\"}}}");
            JsonNode weather = await(inbox, 3, steps, "tools/call weather");
            if (weather != null) {
                String text = weather.path("result").path("content").path(0).path("text").asText("");
                steps.add(new Step("tools/call weather", text.contains("Hangzhou"),
                        "text=" + text));
            }

            // 5. tools/call echo（中文回显，验证编码链路）
            writeLine(serverInput, "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\","
                    + "\"params\":{\"name\":\"echo\",\"arguments\":{\"text\":\"你好\"}}}");
            JsonNode echo = await(inbox, 4, steps, "tools/call echo");
            if (echo != null) {
                String text = echo.path("result").path("content").path(0).path("text").asText("");
                steps.add(new Step("tools/call echo", "你好".equals(text), "text=" + text));
            }
        }

        steps.add(new Step("stdout 纯净度", purityViolation.get() == null,
                purityViolation.get() == null ? "stdout 全部为合法 JSON-RPC" : purityViolation.get()));

        boolean ok = steps.stream().allMatch(Step::ok);
        return new Report(steps, ok);
    }

    private void writeLine(Writer serverInput, String json) throws IOException {
        serverInput.write(json);
        serverInput.write("\n");
        serverInput.flush();
    }

    /** 取指定 id 的响应；超时/不匹配/报错当场记失败并返回 null（后续步骤跳过） */
    private JsonNode await(LinkedBlockingQueue<JsonNode> inbox, long expectedId,
                           List<Step> steps, String stepName) throws InterruptedException {
        JsonNode node = inbox.poll(RESPONSE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        if (node == null) {
            steps.add(new Step(stepName, false,
                    "超时（" + RESPONSE_TIMEOUT_MS + "ms）内未收到 id=" + expectedId + " 的响应"));
            return null;
        }
        long id = node.path("id").asLong(-1);
        if (id != expectedId) {
            steps.add(new Step(stepName, false, "响应 id 不匹配：期望 " + expectedId + "，收到 " + id));
            return null;
        }
        if (node.has("error")) {
            steps.add(new Step(stepName, false,
                    "server 返回 error: " + node.path("error").path("message").asText()));
            return null;
        }
        return node;
    }

    private void readLoop(Reader serverOutput, LinkedBlockingQueue<JsonNode> inbox,
                          AtomicReference<String> purityViolation) {
        try (BufferedReader reader = new BufferedReader(serverOutput)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                try {
                    JsonNode node = MAPPER.readTree(line);
                    inbox.put(node);
                } catch (JsonProcessingException e) {
                    purityViolation.compareAndSet(null,
                            "非 JSON 输出行: \"" + truncate(line) + "\"");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        } catch (IOException ignored) {
            // 流关闭属正常退出
        }
    }

    private String truncate(String s) {
        return s.length() > 80 ? s.substring(0, 80) + "…" : s;
    }
}
