# Security policy

## Supported versions

The latest 0.x release receives security fixes.

## Reporting a vulnerability

Please report vulnerabilities privately through [GitHub private vulnerability reporting](https://github.com/JSP-IT/integration-mapping-testkit/security/advisories/new). Do not open a public issue.

Include the version, the mapping or suite that shows the problem (with synthetic data only) and what you expected. You should get a first response within a few working days.

## Security model

Mapping, suite and fixture files are treated as untrusted input:
- **No code execution.** Mappings are data. There is no scripting, no expression language, no regular expressions and no class or plug-in loading.
- **Local only.** The toolkit never opens network connections and does not resolve remote references.
- **Contained file access.** Suite files can only reference files inside their own directory: absolute paths, `..` escapes and links that resolve outside it are refused.
- **Bounded resources.** File size, JSON nesting, string and number length, array items, rule nesting, transform steps, table sizes and pattern lengths are all limited. An input over a limit is reported as an error rather than processed.
- **Strict JSON.** Duplicate keys, comments, trailing content and non-numeric numbers are rejected.

Reports include expected and actual values, shortened, so that a failing test can be fixed. Fixtures should contain synthetic or anonymised data only; do not put real customer data or secrets in them.

Examples of issues we want to hear about: a file outside the suite directory being read, a mapping that runs code, a crafted file that exhausts memory or CPU despite the limits, or output that differs between platforms for the same input.
