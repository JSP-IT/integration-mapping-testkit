# Changelog

All notable changes to this project are documented here. The project follows [Semantic Versioning](https://semver.org/). The mapping format (`jsp-mapping/1`) and the suite format (`jsp-mapping-suite/1`) have their own compatibility rules, described in [docs/mapping-format.md](docs/mapping-format.md).

## [Unreleased]

## [0.1.1]

### Changed

- Updated jackson-databind to 2.23.1 (with jackson-core 2.23.1). No changes in behaviour, mapping results or reports.
- Build: Gradle wrapper 9.9.4 and the CI's wrapper validation action 6.5.0.

### Added

- CI writes the resolved runtime dependencies to a `gradle.lockfile` and checks them for known vulnerabilities with OSV-Scanner.

## [0.1.0]

First release.

### Added

- Declarative mapping format `jsp-mapping/1`: field rules, constants, array rules, explicit defaults and separate handling of missing fields (`whenMissing`) and `null` values (`whenNull`).
- Closed transform vocabulary: `trim`, `uppercase`, `lowercase`, `substring`, `replace`, `maxLength`, `toNumber`, `toString`, `decimal`, `multiply`, `divide`, `date`, `datetime` and `map`. Rounding modes and time zones must be named explicitly.
- Exact decimal handling with `BigDecimal` from parsing to output.
- Suite format `jsp-mapping-suite/1` with expected-output cases and expected-failure cases.
- Structural comparison with JSON Pointer differences, `value` or `exact` number comparison and ignored paths.
- Text and JUnit XML reports, and `MappingAssertions` for JVM tests.
- Command-line tool `mapping-testkit` with `test`, `map` and `check`.
- Limits on file size, nesting, string and number length, array items, rule depth and transform count. Suite files can only reference files inside their own directory.
- Two synthetic ERP example suites.
- CI on Linux, Windows and macOS with JDK 17 and 21.

[Unreleased]: https://github.com/JSP-IT/integration-mapping-testkit/compare/v0.1.1...HEAD
[0.1.1]: https://github.com/JSP-IT/integration-mapping-testkit/compare/v0.1.0...v0.1.1
[0.1.0]: https://github.com/JSP-IT/integration-mapping-testkit/releases/tag/v0.1.0
