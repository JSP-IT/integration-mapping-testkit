# Integration Mapping Testkit

[![CI](https://github.com/JSP-IT/integration-mapping-testkit/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/JSP-IT/integration-mapping-testkit/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/JSP-IT/integration-mapping-testkit)](https://github.com/JSP-IT/integration-mapping-testkit/releases)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)
![Kotlin](https://img.shields.io/badge/Kotlin-JVM%2017-7F52FF?logo=kotlin&logoColor=white)

A Kotlin/JVM toolkit for **deterministic tests of integration field mappings**. You declare how fields of a source message (for example an ERP export) map to a target message, then test that mapping with JSON input and expected-output fixtures. Results come as a readable diff and as JUnit XML.

- **Declarative mappings:** field-to-field rules, constants, array mapping, explicit defaults, and explicit behaviour for missing fields and for `null`.
- **A small, closed transformation vocabulary:** strings, exact decimals with explicit rounding, strict dates, explicit time-zone conversion and value tables. There is no scripting, there are no expressions, and no code is ever loaded.
- **Structural comparison:** differences are reported as JSON Pointers with expected and actual values. Numbers are compared by value or by exact scale.
- **JUnit-compatible output** for CI, and a JUnit assertion for use inside existing JVM test suites.
- **Bounded and local:** limits on file size, nesting, string and number length, array items and nesting of rules. Suite files can only reference files inside their own directory, and nothing is contacted over the network.

## Install

Requires Java 17 or later. Download the distribution archive from the [releases](https://github.com/JSP-IT/integration-mapping-testkit/releases) and unpack it, then run `bin/mapping-testkit` (or `bin\mapping-testkit.bat`). Nothing is published to Maven Central.

Or build from source:

```sh
./gradlew installDist
build/install/mapping-testkit/bin/mapping-testkit --version
```

To use the library from Gradle, build the jar (`./gradlew jar`) and add it, plus `com.fasterxml.jackson.core:jackson-databind:2.23.1`, to your test dependencies.

## A mapping

```json
{
  "format": "jsp-mapping/1",
  "name": "ERP sales order to shipment",
  "fields": [
    { "target": "shipment.reference", "source": "order.orderNo", "transform": [{ "op": "trim" }, { "op": "uppercase" }] },
    { "target": "shipment.shipDate", "source": "order.deliveryDate", "transform": [{ "op": "date", "from": "dd.MM.yyyy", "to": "yyyy-MM-dd" }] },
    { "target": "shipment.totalAmount", "source": "order.totalCents", "transform": [{ "op": "divide", "by": "100", "scale": 2, "rounding": "UNNECESSARY" }] },
    { "target": "shipment.carrier", "source": "order.delivery.carrier", "whenMissing": "default", "default": "POSTI" },
    { "target": "shipment.items", "each": { "source": "order.lines", "fields": [
      { "target": "sku", "source": "itemCode" },
      { "target": "quantity", "source": "qty", "transform": [{ "op": "toNumber" }, { "op": "decimal", "scale": 0, "rounding": "UNNECESSARY" }] }
    ] } }
  ]
}
```

The format, every rule option and every transform are described in [docs/mapping-format.md](docs/mapping-format.md).

## A test suite

```json
{
  "format": "jsp-mapping-suite/1",
  "name": "ERP sales order to shipment",
  "mapping": "mapping.json",
  "compare": { "numbers": "exact" },
  "cases": [
    { "name": "complete order", "input": "cases/basic.input.json", "expected": "cases/basic.expected.json" },
    { "name": "unknown country code is rejected", "input": "cases/unknown-country.input.json", "expectErrors": ["unmapped-value"] }
  ]
}
```

See [docs/suite-format.md](docs/suite-format.md).

## Command line

```sh
mapping-testkit test examples/*/suite.json --junit build/mapping-junit.xml
mapping-testkit map --mapping examples/erp-invoice-to-ledger/mapping.json --input examples/erp-invoice-to-ledger/cases/sale.input.json
mapping-testkit check examples/*/mapping.json
```

```text
Suite: ERP sales order to shipment (suite.json)
  PASS  complete order
  PASS  defaults, truncation, null notes and summer time
  PASS  unknown country code is rejected
  PASS  impossible date is rejected
  PASS  missing order number is rejected
  PASS  fractional cents need rounding
  6 passed, 0 failed, 0 could not run
```

A failing case lists each difference under it, for example `/out/total: expected 2.00, got 1.00`, or the mapping errors with their codes and target fields.

**Exit codes:**
- `0`: all cases passed, or the command succeeded.
- `1`: a case failed, or `map` could not map the input.
- `2`: usage error, or an invalid mapping, suite or fixture file.

`--max-bytes <n>` changes the per-file limit (default 5 MiB).

## From JVM tests

```kotlin
@Test
fun `order mapping`() {
    MappingAssertions.assertSuitePasses(Path.of("src/test/mappings/order/suite.json"))
}
```

The assertion fails with the same readable report as the command line. Lower-level entry points are `Mapping.load`, `Mapper(mapping).apply(json)`, `StructuralComparison.compare`, `SuiteRunner().run(path)` and `Reports.junitXml(results)`.

## Synthetic ERP examples

[examples/](examples) has two synthetic ERP integrations with passing and failing cases:
- a sales order to a warehouse shipment: date formats, cents to euros, country codes, arrays, defaults and truncation;
- an invoice to a ledger entry: half-even rounding, VAT, the summer-time switch and null handling.

All the data is made up. CI runs both suites through the command-line tool.

## Extension boundaries and limitations

The toolkit is deliberately small:
- No scripting or custom code in mappings.
- No regular expressions.
- No network access, and no access to systems under test.
- No XML or CSV input (yet).

[docs/extension-boundaries.md](docs/extension-boundaries.md) explains what is out of scope, why, and how the vocabulary can grow without breaking `jsp-mapping/1` files.

## Development

```sh
./gradlew build          # compile (warnings are errors), test, jar and distributions
./gradlew installDist    # the command-line tool in build/install/mapping-testkit
```

See [docs/licensing.md](docs/licensing.md) for the dependency license review, [CHANGELOG.md](CHANGELOG.md) for changes and [SECURITY.md](SECURITY.md) for reporting vulnerabilities.

## License

[Apache-2.0](LICENSE). See [NOTICE](NOTICE) and [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
