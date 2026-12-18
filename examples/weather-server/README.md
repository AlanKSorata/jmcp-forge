# weather-server

由 [jmcp-forge](https://github.com/AlanKSorata/jmcp-forge) 生成的 MCP server（Spring Boot 3.5.16 + Spring AI 2.1.1，stdio 传输）。

## 构建

```bash
mvn verify        # 编译 + 自带测试 + 打包
```

## 协议冒烟（可选）

```bash
jmcpforge verify .   # initialize → tools/list → tools/call 全链路断言
```

## 接入 Claude Desktop / Cursor

stdio MCP server 由客户端作为子进程拉起，无需手动启动。以 Claude Desktop 为例，在 `claude_desktop_config.json` 中加入：

```json
{
  "mcpServers": {
    "weather-server": {
      "command": "java",
      "args": ["-jar", "<项目绝对路径>/target/weather-server-0.0.1-SNAPSHOT.jar"]
    }
  }
}
```

> 修改工具后需重新打包并重启客户端会话。

## 提供的工具

| 工具 | 说明 |
|---|---|
| echo | 回显输入文本 |
| weather | 城市天气（演示用确定性 mock 数据） |

## 新增工具

在 `src/main/java/com/example/weather/tools/` 下新建 `@Component` 类，用 `@McpTool` 声明方法即可，JSON Schema 自动生成：

```java
@McpTool(name = "myTool", description = "工具描述")
public String myTool(@McpToolParam(description = "参数说明") String input) {
    return input;
}
```
