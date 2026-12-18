# integration-mapping-testkit v0.1.1

integration-mapping-testkit 0.1.1 updates libraries; mappings, suites, results and reports are unchanged. Updating is optional and can wait for the next release.

## Changed

- jackson-databind 2.23.1 (with jackson-core 2.23.1).
- Build: Gradle wrapper 9.9.4.
- CI checks the runtime dependencies for known vulnerabilities with OSV-Scanner.

## Installation

Download `mapping-testkit-0.1.1.zip` or `.tar` from this release, unpack it and run `bin/mapping-testkit --version`. The library jar is attached as well. If you use the library jar, use jackson-databind 2.23.1 with it. Nothing is published to Maven Central or another package registry.

## Compatibility

`jsp-mapping/1` and `jsp-mapping-suite/1` files work as in 0.1.0. Requires Java 17 or later.

## License

Apache-2.0. All runtime dependencies are Apache-2.0. See `docs/licensing.md` and `THIRD-PARTY-NOTICES.md`.
