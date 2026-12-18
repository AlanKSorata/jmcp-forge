[English](README.md) | 中文

# jmcp-forge

Java 生态的 MCP server 脚手架：**一条命令生成开箱即用、可通过协议冒烟验证的 MCP server 项目**。三套模板：

| 模板 | 传输 | 技术栈 | 选择方式 |
|---|---|---|---|
| `spring-ai-stdio` | stdio | Spring Boot 3.5.16 + Spring AI 2.1.1 | `--transport stdio`（默认） |
| `spring-ai-http` | Streamable HTTP | Spring Boot 4.2.1 + Spring AI 2.1.1（webmvc） | `--transport http` |
| `java-sdk-stdio` | stdio | 纯官方 MCP Java SDK 2.2.1（无 Spring，shade 单 jar） | `--template java-sdk-stdio` |

## 为什么需要它

调研 GitHub（2026-12）：Java 生态没有专门的 MCP server 脚手架 CLI（最接近的是 protoc-gen-mcp 与通用脚手架）。手写一个 Spring AI MCP server 需要知道 starter 坐标、stdio 模式 stdout 纯净度的坑、`@McpTool` 注解包名……jmcp-forge 把这些固化成模板，并用**可复现的验收**证明"生成即能用"（协议冒烟、官方 conformance 套件、真实 AI 客户端三层）。

## 快速开始（TTFC 实测 7 秒）

```bash
# 0. 安装脚手架（Linux/macOS；Windows 请手动下载 Release jar）
curl -fsSL https://raw.githubusercontent.com/AlanKSorata/jmcp-forge/main/install.sh | bash
# 或指定版本：curl ... | bash -s -- v0.2.0
# 也可从源码构建：mvn package -DskipTests 后直接 java -jar target/jmcpforge.jar

# 1. 生成（--transport stdio 默认 | http 为 Streamable HTTP；--template 直选模板）
jmcpforge new weather-server --pkg com.example.weather
jmcpforge new blog-mcp --pkg com.example.blog --transport http
jmcpforge new sdk-server --pkg com.example.sdk --template java-sdk-stdio

# 2. 验收（构建 + 测试 + 打包 + 协议冒烟；http 可加 --conformance 跑官方一致性套件；
#    --clients claude 追加真实 AI 客户端冒烟）
jmcpforge verify weather-server
jmcpforge verify blog-mcp --conformance
jmcpforge verify blog-mcp --clients claude --claude-model <model>

# 3. 按生成项目内 README 的片段接入 Claude Desktop / Cursor
```

TTFC（Time To First Call，从 new 到 verify 全绿）：**依赖缓存后 7 秒；首次冷启动约 2 分钟**。目标 ≤5 分钟。

## 验收矩阵

stdio（5 步）：
```
✅ initialize        — 能力协商，校验 serverInfo
✅ tools/list        — 必须发现 echo、weather
✅ tools/call weather— 确定性 mock 数据断言
✅ tools/call echo   — 中文回显（编码链路）
✅ stdout 纯净度     — 任何非空行必须是合法 JSON（stdio 命脉）
```

http（5 步 + 官方套件）：
```
✅ initialize / notifications / tools/list / tools/call ×2   — 同上，双格式解析（JSON + SSE）
✅ conformance    — 官方 @modelcontextprotocol/conformance 套件，"Baseline check passed"
                    安全项 dns-rebinding-protection 不允许基线豁免（模板内置 LocalhostGuardFilter 真修）
```

## 命令

| 命令 | 说明 |
|---|---|
| `jmcpforge new <name> [--transport stdio\|http] [--template <id>] [--jdk 17\|21] [--pkg <basePackage>] [--dir <parent>] [--dry-run]` | 生成项目。默认包名 `io.jmcpforge.<name>`；`--template` 直选（如 java-sdk-stdio），覆盖 `--transport` 映射 |
| `jmcpforge verify <dir> [--skip-build] [--conformance] [--clients claude] [--claude-model <model>]` | 验收生成物：`mvn verify` → 启动 → JSON-RPC 断言；http 追加官方 conformance 套件（基线见生成物 `conformance/expected-failures.yml`）；`--clients claude` 追加真实 AI 客户端冒烟 |
| `jmcpforge upgrade <dir> [--apply] [--take-template]` | 升级已生成项目到当前模板：三态分类（未变更/新增/用户已修改），默认保留用户版 + `--take-template` 显式覆盖 |
| `jmcpforge --version` / `--help` | 版本 / 帮助 |

## 已知调整点（✱）

| 编号 | 内容 |
|---|---|
| ✱B1 | 版本组合按模板分 profile：stdio=Boot 3.5.16（实证可用）、http=Boot 4.2.1（Spring AI 2.1.1 webmvc 传输按 Framework 7 编译）；升级改 `NewCommand.TEMPLATE_PROFILES` |
| ✱B2 | 兼容矩阵冲突时的降级预案：锁对应 Boot 线 |
| ✱C2 | --jdk 选项支持 17/21（SDKMAN 升级后同样适用） |
| ✱D1 | http 响应双格式实测结论：initialize=application/json，tools 调用=text/event-stream；HttpHarness 已按此实现 |
| ✱D2 | conformance 版本 pin 0.1.16（`VerifyCommand.CONFORMANCE_VERSION`） |
| ✱E1 | 模板能力面扩展（resources/prompts 示例）后同步收缩 conformance/expected-failures.yml 基线 |

## 设计要点

- **模板引擎**：jmustache 无逻辑模板；模板清单在 `src/main/resources/templates/<id>/_files.txt`，路径变量用 `{{packagePath}}`
- **版本 pin**：`NewCommand.TEMPLATE_PROFILES`（调整点集中地）
- **stdout 纯净度方案**：`spring.main.banner-mode=off` + `logging.threshold.console=off`
- **verify harness**：`StdioHarness`/`HttpHarness` 纯流处理核心（不派生进程），进程创建收敛在 `VerifyCommand`
- **零外部依赖验收**：协议冒烟纯 Java JSON-RPC；conformance 需 Node；claude 冒烟需 claude CLI

## 项目状态（诚实声明）

- 这是一个**实验性项目，单人维护**：issues 与 PR 会尽力响应，但无响应时效承诺（SLA）。
- 验证均在 Linux（WSL2，JDK 17）完成；Windows/macOS 覆盖正在通过 CI 补齐，欢迎 issue 反馈。
- 生产使用请自行评估；生成物的版本组合随官方文档演进。

## Roadmap（全部完成 ✅）

- [x] `--transport http` 模板（Streamable HTTP + DNS-rebinding 防护）
- [x] 官方 conformance 套件接入 + 能力面基线机制
- [x] 纯 MCP Java SDK 模板（java-sdk-stdio）
- [x] 真实客户端矩阵（claude headless 自动化 + GUI 手动清单）
- [x] 模板升级策略（jmcpforge upgrade 三态分类）
- [x] P0 公开前置（LICENSE/CI/分发/文档/版本）

## License

[Apache License 2.0](LICENSE)
