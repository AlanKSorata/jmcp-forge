English | [中文](README.zh-CN.md)

# jmcp-forge

[![CI](https://github.com/AlanKSorata/jmcp-forge/actions/workflows/ci.yml/badge.svg)](https://github.com/AlanKSorata/jmcp-forge/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
![JDK](https://img.shields.io/badge/JDK-17%2B-orange)

The MCP server scaffold for the Java ecosystem: **generate a ready-to-run, verifiable MCP server with one command**. Three templates:

| Template | Transport | Stack | How to select |
|---|---|---|---|
| `spring-ai-stdio` | stdio | Spring Boot 3.5.16 + Spring AI 2.1.1 | `--transport stdio` (default) |
| `spring-ai-http` | Streamable HTTP | Spring Boot 4.2.1 + Spring AI 2.1.1 (webmvc) | `--transport http` |
| `java-sdk-stdio` | stdio | Official MCP Java SDK 2.2.1 (no Spring, single shaded jar) | `--template java-sdk-stdio` |

## Why

A GitHub survey (2026-12) found no dedicated MCP server scaffold CLI in the Java ecosystem. Hand-writing a Spring AI MCP server means knowing the starter coordinates, the stdout-purity pitfalls of stdio mode, the `@McpTool` package names... jmcp-forge turns all of that into templates — and **proves "generated = working" with reproducible acceptance** (protocol smoke, official conformance suite, real AI client).

## Quick start (TTFC measured at 7 seconds)

```bash
# 0. Install the scaffold (Linux/macOS; on Windows download the Release jar manually)
curl -fsSL https://raw.githubusercontent.com/AlanKSorata/jmcp-forge/main/install.sh | bash
# or a specific version: curl ... | bash -s -- v0.2.0
# or build from source: mvn package -DskipTests, then java -jar target/jmcpforge.jar

# 1. Generate (--transport stdio default | http = Streamable HTTP; --template picks directly)
jmcpforge new weather-server --pkg com.example.weather
jmcpforge new blog-mcp --pkg com.example.blog --transport http
jmcpforge new sdk-server --pkg com.example.sdk --template java-sdk-stdio

# 2. Verify (build + tests + package + protocol smoke; http supports the official conformance suite;
#    --clients claude adds a real AI client smoke)
jmcpforge verify weather-server
jmcpforge verify blog-mcp --conformance
jmcpforge verify blog-mcp --clients claude --claude-model <model>

# 3. Follow README.md inside the generated project to connect Claude Desktop / Cursor
```

TTFC (Time To First Call, from `new` to a green `verify`): **7 seconds with cached dependencies; ~2 minutes cold**. Target was ≤5 minutes.

## Acceptance matrix

stdio (5 steps):
```
✅ initialize        — capability negotiation, validates serverInfo
✅ tools/list        — must discover echo and weather
✅ tools/call weather— deterministic mock data assertion
✅ tools/call echo   — Chinese round-trip (encoding chain)
✅ stdout purity     — every non-blank line must be valid JSON (stdio lifeline)
```

http (5 steps + official suite):
```
✅ initialize / notifications / tools/list / tools/call ×2   — same, dual-format parsing (JSON + SSE)
✅ conformance    — official @modelcontextprotocol/conformance suite, "Baseline check passed";
                    the dns-rebinding-protection security check may NOT be baselined away
                    (the template ships LocalhostGuardFilter as a real fix)
```

## Commands

| Command | Description |
|---|---|
| `jmcpforge new <name> [--transport stdio\|http] [--template <id>] [--jdk 17\|21] [--pkg <basePackage>] [--dir <parent>] [--dry-run]` | Generate a project. Default package `io.jmcpforge.<name>`; `--template` overrides `--transport` mapping |
| `jmcpforge verify <dir> [--skip-build] [--conformance] [--clients claude] [--claude-model <model>]` | Accept the generated project: `mvn verify` → launch → JSON-RPC assertions; http adds the official conformance suite (baseline in `conformance/expected-failures.yml`); `--clients claude` adds a real AI client smoke |
| `jmcpforge upgrade <dir> [--apply] [--take-template]` | Upgrade a generated project to the current template: three-state classification (unchanged/added/modified-by-you); your edits are kept by default; report written to `.jmcpforge/upgrade-report.md` |
| `jmcpforge --version` / `--help` | Version / help |

## Project status (honest statement)

- This is an **experimental project maintained by one person**: issues and PRs are handled best-effort, with no response-time guarantees.
- Verified on Linux (WSL2, JDK 17); Windows/macOS coverage is being added via CI. Feedback via issues is welcome.
- Evaluate production use yourself; generated version combinations follow upstream docs (see "Known adjustment points" in the Chinese README).

## License

[Apache License 2.0](LICENSE)
