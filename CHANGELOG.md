# Changelog

格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，版本遵循[语义化版本](https://semver.org/lang/zh-CN/)。

## [0.1.0] - 2026-12-18

首个公开版本。核心主张：**生成即验证**——一条命令生成 MCP server，三条命令证明它能用。

### Added

- **三套模板**：
  - `spring-ai-stdio`（默认）：Spring Boot 3.5.16 + Spring AI 2.1.1，stdio 传输
  - `spring-ai-http`：Spring Boot 4.2.1 + Spring AI 2.1.1 webmvc，Streamable HTTP + 内置 DNS-rebinding 防护（LocalhostGuardFilter）
  - `java-sdk-stdio`：纯官方 MCP Java SDK 2.2.1（无 Spring），shade 单 jar
- **`jmcpforge new`**：`--transport stdio|http`、`--template` 直选、`--dry-run` 预览、结构化错误提示
- **`jmcpforge verify`**：三验收层
  - 协议冒烟：initialize → tools/list → tools/call（确定性断言 + 中文回显）
  - stdio 专属：stdout 纯净度断言
  - http 专属：官方 `@modelcontextprotocol/conformance` 套件接入 + 能力面基线（`conformance/expected-failures.yml`）
  - 真实客户端：`--clients claude`（claude headless，stdio/http 双传输，`--claude-model` 透传网关模型名）
- **`jmcpforge upgrade`**：模板演进后的项目升级，三态分类（未变更/新增/用户已修改），默认保留用户版 + `--take-template` 显式覆盖，报告落盘
- 生成物元数据 `.jmcpforge/metadata.json`（验收路由与升级基础）
- TTFC 实测：依赖缓存后 7 秒（目标 ≤5 分钟）

### Notes

- 当前仅实测 Linux（WSL2）；Windows/macOS 支持在路线图中
- JDK 17+；claude 冒烟需本机 claude CLI 已登录
