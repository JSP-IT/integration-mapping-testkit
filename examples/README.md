# Synthetic ERP examples

Both examples are made up. The companies, orders, invoices, people and amounts do not come from any real system. Use them as templates for your own suites.

| Example | What it shows |
| --- | --- |
| [erp-sales-order-to-shipment](erp-sales-order-to-shipment) | An ERP sales order mapped to a warehouse shipment: `dd.MM.yyyy` dates to ISO dates, cents to euros with `UNNECESSARY` rounding, a country-code table, order lines to shipment items, defaults for a missing carrier, truncated notes, and a time-zone conversion over the summer-time switch. |
| [erp-invoice-to-ledger](erp-invoice-to-ledger) | An ERP invoice mapped to a ledger entry: VAT amounts with `HALF_EVEN` rounding, a document-type to account table with a fallback, a numeric invoice number turned into text, local posting times across the summer-time switch, a missing cost centre, and `null` handling. |

Each suite has cases that must pass and cases that must fail with a given failure code (`expectErrors`). Failing on purpose is part of the test.

Run them:

```sh
./gradlew installDist
build/install/mapping-testkit/bin/mapping-testkit test examples/*/suite.json
```
