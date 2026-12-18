# blog-mcp

由 [jmcp-forge](https://github.com/AlanKSorata/jmcp-forge) 生成的 MCP server（Spring Boot 4.2.1 + Spring AI 2.1.1，Streamable HTTP 传输）。

## 构建

```bash
mvn verify        # 编译 + 自带测试 + 打包
```

## 运行

```bash
mvn spring-boot:run        # 或：java -jar target/blog-mcp-0.0.1-SNAPSHOT.jar
# MCP 端点：http://localhost:8080/mcp（server.port 可在 application.yml 修改）
```

## 验收与官方一致性测试

```bash
jmcpforge verify .                  # 构建后自动起服务，跑协议冒烟
jmcpforge verify . --conformance    # 追加官方 @modelcontextprotocol/conformance 套件（需 Node.js）
```

## 接入 Claude Desktop / Cursor

HTTP 传输是长驻服务，先启动 server 再接入。以 Claude Desktop 为例，在 `claude_desktop_config.json` 中加入：

```json
{
  "mcpServers": {
    "blog-mcp": {
      "type": "http",
      "url": "http://localhost:8080/mcp"
    }
  }
}
```

## 提供的工具

| 工具 | 说明 |
|---|---|
| echo | 回显输入文本 |
| weather | 城市天气（演示用确定性 mock 数据） |

## 新增工具

在 `src/main/java/com/example/blog/tools/` 下新建 `@Component` 类，用 `@McpTool` 声明方法即可，JSON Schema 自动生成：

```java
@McpTool(name = "myTool", description = "工具描述")
public String myTool(@McpToolParam(description = "参数说明") String input) {
    return input;
}
```
