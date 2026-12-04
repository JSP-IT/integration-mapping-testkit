# Suite format `jsp-mapping-suite/1`

A suite ties one mapping to its test cases.

```json
{
  "format": "jsp-mapping-suite/1",
  "name": "ERP sales order to shipment",
  "mapping": "mapping.json",
  "compare": { "numbers": "exact", "ignore": ["/shipment/createdAt"] },
  "cases": [
    { "name": "complete order", "input": "cases/basic.input.json", "expected": "cases/basic.expected.json" },
    { "name": "unknown country code is rejected", "input": "cases/unknown-country.input.json", "expectErrors": ["unmapped-value"] }
  ]
}
```

| Property | Meaning |
| --- | --- |
| `name` | Shown in reports and used as the JUnit `testsuite` and `classname`. Defaults to the file name. |
| `mapping` | The mapping file. |
| `compare.numbers` | `value` (default): `10.5` equals `10.50`. `exact`: the scale must match too. Use `exact` when the receiving system cares about the number of decimals. |
| `compare.ignore` | JSON Pointers whose values (and everything below them) are not compared, for example generated ids. |
| `cases` | 1–1000 cases with unique names. |

A case has a `name`, an `input` fixture and exactly one of:
- **`expected`**: the expected output document. The case passes when the mapping succeeds and the output matches structurally.
- **`expectErrors`**: the failure codes the mapping must produce. The case passes when the mapping fails with exactly this set of codes (order and repeats do not matter).

## Paths and safety

- `mapping`, `input` and `expected` are paths **relative to the suite file**. Absolute paths, `..` segments that leave the suite's directory, and files that resolve through a link to somewhere outside it are refused.
- Every file is read with the same limits: 5 MiB per file (`--max-bytes`), 64 levels of nesting, 1,000,000 characters per string and 100 characters per number.
- JSON is strict: duplicate property names, comments, single quotes, `NaN` and content after the document are rejected.
- A fixture that cannot be read makes its case an *error* (`could not run`), with the reason. It never crashes the run, and the other cases still run.

## Comparison

- Object properties are compared regardless of order. Arrays are compared element by element, and a different length is reported once.
- Every difference has a JSON Pointer and a kind: `missing`, `unexpected`, `type`, `value` or `length`. At most 50 differences are listed per case.
- Expected and actual values are shown, shortened to 80 characters, so a tester can fix the mapping. Fixtures are test data; never use real customer data in them.

## Reports

- **Text:** one line per case (`PASS`, `FAIL`, `ERROR`) with the differences or the mapping errors under each failure, a count per suite and a total.
- **JUnit XML** (`--junit FILE`): `testsuites` containing one `testsuite` per suite and one `testcase` per case.
  - A failed case gets a `failure` element with `type` `output-mismatch`, `mapping-error` or `unexpected-outcome`.
  - A case that could not run gets an `error` element with `type` `fixture-error`.
  - The output has no timestamps or durations, so it is the same on every run.
