# Contributing to jmcp-forge

Thanks for your interest! This is an experimental project maintained by one person —
issues and PRs are handled best-effort, with no response-time guarantees.

## Development

```bash
git clone https://github.com/AlanKSorata/jmcp-forge.git
cd jmcp-forge
mvn clean verify          # scaffold tests (JDK 17+)
mvn package -DskipTests   # build target/jmcpforge.jar
java -jar target/jmcpforge.jar --help
```

## Ground rules for changes

- **New templates must pass all three acceptance layers**: generated project builds
  (`mvn verify` in the generated dir), `jmcpforge verify` protocol smoke is green,
  and (for http templates) the official conformance suite passes with an explicitly
  justified baseline in `conformance/expected-failures.yml`.
- The `dns-rebinding-protection` security scenario may **never** be added to a baseline file.
- Version pins for templates live in `NewCommand.TEMPLATE_PROFILES` — one place, documented.
- Keep templates logic-free (jmustache); business logic belongs in generated project code.

## Commit / PR conventions

- Commit messages in **English**, imperative mood (`fix: ...`, `feat: ...`, `docs: ...`).
- One logical change per PR; include the acceptance evidence (CI run or local output).
- CI runs the scaffold tests plus a three-template E2E matrix; all jobs must be green.

## Reporting issues

- Bugs: use the bug report template (include OS, JDK, template, transport, and steps).
- Ideas / questions: GitHub Discussions.
- Security vulnerabilities: see [SECURITY.md](SECURITY.md) — do not open a public issue.
