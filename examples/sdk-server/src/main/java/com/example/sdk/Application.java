package com.example.sdk;

import com.example.sdk.tools.ExampleTools;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema;

import java.util.List;
import java.util.Map;

/**
 * 纯 SDK stdio MCP server 入口：stdio 传输由客户端（如 Claude Desktop）作为子进程拉起。
 * 主线程随 stdio 关闭退出；stdout 只承载 JSON-RPC 协议（✱F3：SDK 无 slf4j 绑定时日志静默）。
 */
public class Application {

    public static void main(String[] args) {
        var transport = new StdioServerTransportProvider(McpJsonDefaults.getMapper());
        McpServer.sync(transport)
                .serverInfo("sdk-server", "0.0.1-SNAPSHOT")
                .capabilities(McpSchema.ServerCapabilities.builder()
                        .tools(true)
                        .build())
                .toolCall(echoTool(), (exchange, request) -> result(
                        new ExampleTools().echo(String.valueOf(request.arguments().get("text")))))
                .toolCall(weatherTool(), (exchange, request) -> result(
                        new ExampleTools().weather(String.valueOf(request.arguments().get("city")))))
                .build();
    }

    /** 回显工具：单参数 text（string） */
    static McpSchema.Tool echoTool() {
        return McpSchema.Tool.builder("echo", schema(
                Map.of("text", Map.of("type", "string", "description", "要回显的文本")),
                List.of("text")))
                .description("回显输入文本")
                .build();
    }

    /** 天气工具：单参数 city（string），返回确定性 mock 数据 */
    static McpSchema.Tool weatherTool() {
        return McpSchema.Tool.builder("weather", schema(
                Map.of("city", Map.of("type", "string", "description", "城市名，如 Hangzhou")),
                List.of("city")))
                .description("查询城市天气（演示用确定性 mock 数据）")
                .build();
    }

    private static McpSchema.CallToolResult result(String text) {
        return McpSchema.CallToolResult.builder()
                .content(List.of(new McpSchema.TextContent(text)))
                .build();
    }

    /** ✱F1 实测：Tool.builder(name, inputSchema) 第二参数是 JSON Schema 的 Map 形态（type/properties/required） */
    private static Map<String, Object> schema(Map<String, Object> properties, List<String> required) {
        return Map.of(
                "type", "object",
                "properties", properties,
                "required", required);
    }
}
