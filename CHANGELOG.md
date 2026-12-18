# Changelog

Format based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), versions follow [Semantic Versioning](https://semver.org/).

## [0.2.1] - 2026-12-18

### Fixed

- `--version` now reads the real jar version from `META-INF/maven` (pom.properties) via a
  picocli VersionProvider — the previously hardcoded string drifted from the pom version.
- `install.sh` resolves the latest tag via the `releases/latest` redirect instead of the
  unauthenticated GitHub API (API rate limiting produced an empty tag and a 404 download).

## [0.2.0] - 2026-12-18

### Added

- `--jdk 17|21` option for `jmcpforge new` (runtime JDK must match or exceed the target)
- Cross-platform CI matrix: ubuntu/macos/windows × JDK 17/21, plus a platform E2E subset (stdio) to catch OS-specific issues
- Windows-safe JVM charset flags on all harness-spawned processes (`-Dfile.encoding=UTF-8`, `-Dstdout.encoding=UTF-8`)
- Community health files: CONTRIBUTING, SECURITY, issue templates, PR template; GitHub Discussions enabled
- English documentation (README, guides, changelog); Chinese available as `README.zh-CN.md`

## [0.1.0] - 2026-12-18

First public release. Core claim: **generated = verified** — one command to generate an MCP server, three commands to prove it works.

### Added

- **Three templates**:
  - `spring-ai-stdio` (default): Spring Boot 3.5.16 + Spring AI 2.1.1, stdio transport
  - `spring-ai-http`: Spring Boot 4.2.1 + Spring AI 2.1.1 webmvc, Streamable HTTP + built-in DNS-rebinding protection (LocalhostGuardFilter)
  - `java-sdk-stdio`: pure official MCP Java SDK 2.2.1 (no Spring), single shaded jar
- **`jmcpforge new`**: `--transport stdio|http`, direct `--template` selection, `--dry-run` preview, structured errors
- **`jmcpforge verify`**: three acceptance layers
  - Protocol smoke: initialize → tools/list → tools/call (deterministic assertions + Chinese round-trip)
  - stdio-specific: stdout purity assertion
  - http-specific: official `@modelcontextprotocol/conformance` suite + capability baseline (`conformance/expected-failures.yml`)
  - Real client: `--clients claude` (claude headless, stdio/http, `--claude-model` passthrough)
- **`jmcpforge upgrade`**: three-state classification (unchanged/added/modified-by-you), user edits kept by default, `--take-template` explicit override, report on disk
- Generated-project metadata `.jmcpforge/metadata.json` (verify routing and upgrades)
- TTFC measured at 7 seconds (target ≤5 minutes)
