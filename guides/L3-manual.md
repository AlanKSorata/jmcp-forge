English | [中文](../README.zh-CN.md)

# L3 manual acceptance checklist: real GUI clients

> Automated smoke (`jmcpforge verify . --clients claude`) already covers Claude Code headless.
> This checklist covers GUI clients that cannot be automated from the CLI. Work top to bottom
> to complete the L3 matrix.

## 1. Claude Desktop (Windows / macOS)

Config: `claude_desktop_config.json` (Settings → Developer → Edit Config)

**stdio templates (spring-ai-stdio / java-sdk-stdio)**

```json
{
  "mcpServers": {
    "<project-name>": {
      "command": "java",
      "args": ["-jar", "<absolute-path>/target/<project-name>-0.0.1-SNAPSHOT.jar"]
    }
  }
}
```

**http template (spring-ai-http)**: start the server first (`mvn spring-boot:run`), then:

```json
{
  "mcpServers": {
    "<project-name>": {
      "type": "http",
      "url": "http://localhost:8080/mcp"
    }
  }
}
```

Acceptance steps:
- [ ] Restart Claude Desktop; a tool icon (hammer) appears under the chat input
- [ ] Ask "check the weather in Hangzhou" → answer contains `Hangzhou: 晴, 18°C (mock)`
- [ ] Ask "echo this text exactly: hello" → echo tool invoked
- [ ] After changing tool code and repackaging, a client restart picks up the new behavior

## 2. Cursor

Config: Cursor Settings → MCP → Add MCP Server (or project-level `.cursor/mcp.json`)

- stdio: `{"command": "java", "args": ["-jar", "<absolute jar path>"]}`
- http: `{"url": "http://localhost:8080/mcp"}`

Acceptance steps:
- [ ] MCP panel shows the server as green (connected)
- [ ] In Agent mode ask "check the weather in Hangzhou" → tool call visible with correct result
- [ ] Repeat after granting tool permission — stable

## 3. VS Code (Copilot Chat MCP)

- [ ] `code --add-mcp '{"name":"<project-name>","command":"java","args":["-jar","<jar>"]}'` (or via GUI)
- [ ] Verify in Copilot Chat agent mode as above

## Known gotchas

- stdio servers are spawned as child processes by the client: **repackage after every code change**
  (`mvn verify`) and restart the client session.
- http servers are long-running: start them before connecting; switch ports via `--server.port` on conflicts.
- stdout purity: stdio generated projects already suppress logs (stderr/silent). If you add prints,
  keep them off stdout.
- The Chinese round-trip assertion (`echo 你好`) is covered by automated acceptance for the encoding chain.
