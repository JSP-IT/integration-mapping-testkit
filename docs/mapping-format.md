# Mapping format `jsp-mapping/1`

A mapping is a JSON document with a `format`, an optional `name`, and a list of field rules.

```json
{ "format": "jsp-mapping/1", "name": "Order to shipment", "fields": [ ... ] }
```

Unknown properties are rejected, and every problem is reported at once with its location (for example `fields[3].transform[0].rounding is required`). Check a mapping with `mapping-testkit check mapping.json`.

## Field paths

`order.customer.name` and `order.lines[0].sku`:
- Names are letters, digits, `_` and `-`, and start with a letter or `_`.
- `[n]` selects an array element.
- At most 32 steps and 512 characters.

Source paths can use indices. Target paths cannot: use an `each` rule to produce arrays.

There are no wildcards, filters or expressions.

## Value rules

| Property | Meaning |
| --- | --- |
| `target` | Where to write. Each target is written once: two targets may not be equal, or one a prefix of the other. |
| `source` | Where to read. Exactly one of `source` or `constant`. |
| `constant` | Any JSON value to write as is. |
| `transform` | Steps applied in order to a present, non-null source value (at most 20). |
| `whenMissing` | When the source field is absent: `error` (default, `missing-field`), `omit` (do not write the target), `null` (write `null`) or `default`. |
| `whenNull` | When the source value is JSON `null`: `keep` (default, write `null`), `omit`, `default` or `error` (`null-value`). |
| `default` | The value for `default`, required exactly when `whenMissing` or `whenNull` is `default`. Defaults are written as is, without transforms. |

*Missing* (the property is not there) and *null* (the property is `null`) are always handled separately.

## Array rules

```json
{ "target": "shipment.items", "each": { "source": "order.lines", "maxItems": 500, "fields": [
  { "target": "sku", "source": "itemCode" }
] } }
```

- Nested rules read and write relative to each element.
- `whenMissing` is `error` (default), `omit` or `null`, and also applies to a `null` array.
- `maxItems` defaults to 10,000 (at most 1,000,000). A longer array is a `too-many-items` failure.
- A source that is not an array is a `type-mismatch` failure.
- Array rules can be nested at most four levels deep.

## Transform vocabulary

| Op | Options | Input | Behaviour |
| --- | --- | --- | --- |
| `trim` | | string | Removes leading and trailing whitespace. |
| `uppercase`, `lowercase` | | string | Locale-independent case change. |
| `substring` | `start`, `length` (0–100000) | string | Code points `[start, start+length)`, clipped to the string. |
| `replace` | `from` (non-empty), `to` | string | Replaces every literal occurrence. It is not a regular expression. |
| `maxLength` | `length`, `onOverflow`: `error` (default) or `truncate` | string | A longer string fails with `too-long`, or is cut to `length` code points. |
| `toNumber` | | number, numeric string | Plain decimal strings only (`-12.50`). No exponents, separators or `NaN` (`invalid-number`). |
| `toString` | | string, number, boolean | Numbers as plain decimals (`2.50`, never `2.5E0`). Booleans as `true`/`false`. |
| `decimal` | `scale` (0–18), `rounding` | number, numeric string | Sets the number of decimals. |
| `multiply` | `by` | number, numeric string | Exact decimal multiplication. |
| `divide` | `by` (not 0), `scale` (0–18), `rounding` | number, numeric string | Exact decimal division to `scale` decimals. |
| `date` | `from`, `to` | string | Reformats a calendar date. Parsing is strict: `31.02.2026` is `invalid-date`. |
| `datetime` | `zone`, `targetZone`, optional `from`, `to` | string | Reads a date-time (ISO with or without offset, or the `from` pattern) and converts it to `targetZone`. A value without an offset is read in `zone`. Without `to`, the output is ISO 8601 with offset. |
| `map` | `values`, `otherwise`: `error` (default), `keep` or `default`; `default` | string, number, boolean | Looks the value up in `values` (at most 1000 entries). Numbers are looked up by their plain form without trailing zeros (`1.0` finds `"1"`). |

**Rounding** must be named explicitly: `UP`, `DOWN`, `CEILING`, `FLOOR`, `HALF_UP`, `HALF_DOWN`, `HALF_EVEN` or `UNNECESSARY`. `UNNECESSARY` turns any needed rounding into a `rounding-required` failure, which is the safe choice for money that must already be exact.

**Numbers** are `BigDecimal` from parsing to output. Nothing goes through binary floating point, and the written scale is kept (`19.90` stays `19.90`).

**Date patterns** use the java.time pattern letters `y M d H h m s S a E X x Z z`, plus the literal separators `- / . : , T`, space and quotes, at most 64 characters. `yyyy` is the calendar year.

**Time zones** are IANA names (`Europe/Helsinki`, `UTC`). Every conversion is explicit in the mapping; the machine's time zone is never used.

## Failure codes

| Code | Meaning |
| --- | --- |
| `missing-field` | A source field or array is absent and `whenMissing` is `error`. |
| `null-value` | A source value is `null` and `whenNull` is `error`. |
| `type-mismatch` | A transform got the wrong kind of value, or `each` got a non-array. |
| `invalid-number` | Text is not a plain decimal number. |
| `invalid-date` | Text does not match the date or date-time pattern, or is not a real date. |
| `unmapped-value` | A `map` table has no entry and `otherwise` is `error`. |
| `rounding-required` | Rounding was needed but the rounding mode is `UNNECESSARY`. |
| `too-long` | `maxLength` exceeded with `onOverflow: error`. |
| `too-many-items` | An array has more items than `maxItems`. |

Mapping collects every failure in a document; it does not stop at the first. Messages quote at most 40 characters of a value.

## Compatibility

- `jsp-mapping/1` files are read by every 0.x and 1.x release. New optional properties or transforms may be added in minor versions, and existing ones keep their meaning.
- A change that would alter the result of an existing mapping gets a new format, `jsp-mapping/2`. Readers for `/1` reject `/2` files with a clear message rather than guessing.
