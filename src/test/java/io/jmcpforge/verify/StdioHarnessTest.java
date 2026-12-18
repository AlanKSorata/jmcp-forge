package io.jmcpforge.verify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.PipedReader;
import java.io.PipedWriter;
import java.io.Writer;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用管道双工流内嵌脚本化 server 验证 harness 逻辑，不派生真实进程。
 */
class StdioHarnessTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void passesAgainstScriptedServer() throws Exception {
        PipedReader fromServer = new PipedReader();
        PipedWriter serverOut = new PipedWriter(fromServer);
        PipedWriter toServer = new PipedWriter();
        PipedReader serverIn = new PipedReader(toServer);

        AtomicReference<String> lastWeatherCall = new AtomicReference<>(null);
        Thread fake = new Thread(() ->
                scriptServer(new BufferedReader(serverIn), serverOut, lastWeatherCall, false));
        fake.setDaemon(true);
        fake.start();

        Report report = new StdioHarness().run(
                new BufferedReader(fromServer), toServer);

        assertTrue(report.ok(), () -> "有步骤未通过: " + report.steps());
        assertEquals(5, report.steps().size(), "应有 5 个验收步骤");
        assertEquals("Hangzhou", lastWeatherCall.get(), "harness 应传参 city=Hangzhou");
    }

    @Test
    void detectsNonJsonStdout() throws Exception {
        PipedReader fromServer = new PipedReader();
        PipedWriter serverOut = new PipedWriter(fromServer);
        PipedWriter toServer = new PipedWriter();
        PipedReader serverIn = new PipedReader(toServer);

        Thread fake = new Thread(() ->
                scriptServer(new BufferedReader(serverIn), serverOut, new AtomicReference<>(null), true));
        fake.setDaemon(true);
        fake.start();

        Report report = new StdioHarness().run(
                new BufferedReader(fromServer), toServer);

        assertFalse(report.ok(), "stdout 混入日志行应当判失败");
        assertTrue(report.steps().stream().anyMatch(s -> !s.ok() && s.name().contains("纯净度")),
                "应记 stdout 纯净度违例: " + report.steps());
    }

    /**
     * 脚本化 MCP server：按请求 id 回固定响应。
     *
     * @param noisy true 时在响应间混入非 JSON 日志行（模拟 stdout 污染）
     */
    private void scriptServer(BufferedReader in, Writer out,
                              AtomicReference<String> lastWeatherCall, boolean noisy) {
        try {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                JsonNode req = MAPPER.readTree(line);
                long id = req.path("id").asLong(-1);
                String response = switch ((int) id) {
                    case 1 -> "{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{\"protocolVersion\":\"2024-11-05\","
                            + "\"capabilities\":{\"tools\":{}},\"serverInfo\":{\"name\":\"fake-server\",\"version\":\"0.0.1\"}}}";
                    case 2 -> "{\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"tools\":[{\"name\":\"echo\"},{\"name\":\"weather\"}]}}";
                    case 3 -> {
                        lastWeatherCall.set(req.path("params").path("arguments").path("city").asText());
                        yield "{\"jsonrpc\":\"2.0\",\"id\":3,\"result\":{\"content\":[{\"type\":\"text\","
                                + "\"text\":\"Hangzhou: 晴, 18°C (mock)\"}]}}";
                    }
                    case 4 -> "{\"jsonrpc\":\"2.0\",\"id\":4,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"你好\"}]}}";
                    default -> null;
                };
                if (response != null) {
                    if (noisy) {
                        out.write("INFO  log line that must not appear on stdout\n");
                    }
                    out.write(response);
                    out.write("\n");
                    out.flush();
                }
            }
            out.close();
        } catch (Exception ignored) {
            // 测试线程随管道关闭退出
        }
    }
}
