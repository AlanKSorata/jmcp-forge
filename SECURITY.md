# Security Policy

## Reporting a vulnerability

Do **not** open a public issue for security vulnerabilities.

- Preferred: GitHub [Security Advisories](https://github.com/AlanKSorata/jmcp-forge/security/advisories/new) (private disclosure).
- Or email the maintainer (see GitHub profile @AlanKSorata).

You will get an acknowledgment within a few days (best-effort, single maintainer).

## Scope notes

- jmcp-forge **generates** MCP server projects; generated projects run on the user's machine
  with the user's credentials. Report issues in generated code as regular bugs unless the flaw
  originates in the templates/harness themselves.
- Security-relevant behavior in templates (e.g., `LocalhostGuardFilter` DNS-rebinding protection)
  is enforced by acceptance tests and may never be baselined away in conformance runs.
