# integration-mapping-testkit v0.1.0

First release of a Kotlin/JVM toolkit for deterministic tests of integration field mappings. You declare how the fields of a source message map to a target message, then test the mapping against JSON input and expected-output fixtures. Results are a readable diff and JUnit XML.

## Highlights

- **Declarative mappings (`jsp-mapping/1`):** field rules, constants, array rules and explicit defaults, with missing fields and `null` values handled separately and explicitly.
- **Small, closed transform vocabulary:** string operations, exact decimal arithmetic with named rounding modes, strict date parsing, explicit time-zone conversion and value tables. There is no scripting, no expression language and no regular expressions, and no code is loaded.
- **Structural comparison:** differences are reported as JSON Pointers with expected and actual values. Numbers are compared by value or by exact scale, and paths can be ignored.
- **Test suites (`jsp-mapping-suite/1`):** cases with expected output, and cases that must fail with given failure codes.
- **Reports:** text, plus deterministic JUnit XML for CI. `MappingAssertions` runs suites inside existing JVM tests.
- **Command line:** `mapping-testkit test`, `map` and `check`, with exit codes 0, 1 and 2.
- **Safe with untrusted files:** limits on file size, nesting, string and number length, array items and rule depth. Suite files can only reference files inside their own directory, and nothing is contacted over the network.
- **Synthetic ERP examples:** a sales order to shipment mapping and an invoice to ledger mapping, each with passing and expected-failure cases.

## Requirements

Java 17 or later. Tested on Linux, Windows and macOS with JDK 17 and 21.

## Installation

Download `mapping-testkit-0.1.0.zip` or `.tar` from this release, unpack it and run `bin/mapping-testkit --version`. The library jar is attached as well. Nothing is published to Maven Central or another package registry.

## Compatibility

`jsp-mapping/1` and `jsp-mapping-suite/1` files will be read by every 0.x and 1.x release. Any change in the meaning of an existing mapping will come with a new format version. Before 1.0, the Kotlin API may still change between minor versions.

## License

Apache-2.0. All runtime dependencies (Jackson and the Kotlin standard library) are Apache-2.0. See `docs/licensing.md` and `THIRD-PARTY-NOTICES.md`.
