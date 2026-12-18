# L3 手动验收清单：真实 GUI 客户端接入

> 自动化冒烟（`jmcpforge verify . --clients claude`）已覆盖 Claude Code headless。
> 本清单覆盖无法从 CLI 自动化的 GUI 客户端。逐项打勾即可完成 L3 矩阵。

## 1. Claude Desktop（Windows / macOS）

配置：`claude_desktop_config.json`（设置 → 开发者 → 编辑配置）

**stdio 模板（spring-ai-stdio / java-sdk-stdio）**

```json
{
  "mcpServers": {
    "<项目名>": {
      "command": "java",
      "args": ["-jar", "<项目绝对路径>/target/<项目名>-0.0.1-SNAPSHOT.jar"]
    }
  }
}
```

**http 模板（spring-ai-http）**：先 `mvn spring-boot:run` 启动 server，然后：

```json
{
  "mcpServers": {
    "<项目名>": {
      "type": "http",
      "url": "http://localhost:8080/mcp"
    }
  }
}
```

验收步骤：
- [ ] 重启 Claude Desktop，对话输入框下方出现工具图标（锤子）
- [ ] 问"查一下 Hangzhou 的天气"→ 回答包含 `Hangzhou: 晴, 18°C (mock)`
- [ ] 问"帮我原样回显：你好"→ echo 工具被调用
- [ ] 修改工具代码重新打包后，重启客户端能拿到新行为

## 2. Cursor

配置：Cursor Settings → MCP → Add MCP Server（或项目根 `.cursor/mcp.json`）

- stdio：`{"command": "java", "args": ["-jar", "<jar 绝对路径>"]}`
- http：`{"url": "http://localhost:8080/mcp"}`

验收步骤：
- [ ] MCP 面板显示 server 为绿色（connected）
- [ ] Agent 模式问"查 Hangzhou 天气"→ 工具调用可见且结果正确
- [ ] 手动允许工具权限后重复调用稳定

## 3. VS Code（Copilot Chat MCP）

- [ ] `code --add-mcp '{"name":"<项目名>","command":"java","args":["-jar","<jar>"]}'`（或 GUI 配置）
- [ ] Copilot Chat agent 模式验证同上

## 已知注意事项

- stdio server 由客户端作为子进程拉起：**每次修改代码后必须重新打包**（`mvn verify`），并重启客户端会话。
- http server 是长驻进程：客户端接入前先启动；端口冲突用 `--server.port` 换端口。
- stdout 纯净度：stdio 生成物已内置（日志走 stderr/静默），如果自己加了打印请确认不落 stdout。
- 中文回显断言（echo "你好"）已在自动化验收中覆盖编码链路。
