package com.example.weather.tools;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

/**
 * 示例工具类：演示 @McpTool 注解声明 MCP 工具。
 * 新增工具：新建 @Component 类，用 @McpTool 声明方法即可，JSON Schema 自动生成。
 */
@Component
public class ExampleTools {

    @McpTool(name = "echo", description = "回显输入文本")
    public String echo(@McpToolParam(description = "要回显的文本") String text) {
        return text;
    }

    @McpTool(name = "weather", description = "查询城市天气（演示用确定性 mock 数据）")
    public String weather(@McpToolParam(description = "城市名，如 Hangzhou") String city) {
        return city + ": 晴, 18°C (mock)";
    }
}
