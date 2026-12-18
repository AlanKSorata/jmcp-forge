# sdk-server

由 [jmcp-forge](https://github.com/AlanKSorata/jmcp-forge) 生成的 MCP server——**纯官方 MCP Java SDK 2.2.1（无 Spring 框架）**，stdio 传输。

依赖最小：仅 `io.modelcontextprotocol.sdk:mcp`（含 stdio/SSE/HTTP 传输与 JSON 序列化），打包为单个可执行 jar（shade）。

## 构建

```bash
mvn verify        # 编译 + 自带测试 + shade 打包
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
    "sdk-server": {
      "command": "java",
      "args": ["-jar", "<项目绝对路径>/target/sdk-server-0.0.1-SNAPSHOT.jar"]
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

## 新增工具（三步）

工具逻辑写在 `src/main/java/com/example/sdk/tools/`（纯 Java 方法）；在 `Application` 中添加：

```java
.toolCall(
    McpSchema.Tool.builder("myTool", schema("""
        {"type":"object","properties":{"input":{"type":"string"}},"required":["input"]}
        """)).description("工具描述").build(),
    (exchange, request) -> result(new ExampleTools().myTool(
        String.valueOf(request.arguments().get("input"))))
)
```

注：无 slf4j 绑定时 SDK 日志静默（stdout 纯净）；如需日志，绑定 slf4j-simple 并输出到 stderr。
