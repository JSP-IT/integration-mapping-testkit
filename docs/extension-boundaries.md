# Extension boundaries

The toolkit exists to make mapping tests **deterministic and reviewable**. These boundaries keep it that way.

## Out of scope, on purpose

| Not supported | Why |
| --- | --- |
| Scripts, expressions, templates or user code in mappings | A mapping file must be data that a reviewer can read and that cannot run anything. Unknown `op` values are rejected; there is no plug-in loading. |
| Regular expressions | Patterns are hard to review, behave differently between engines and can be made slow on purpose. `replace` is literal, and `map` uses a table. |
| Calls to systems under test, databases or the network | Tests must give the same result offline, in CI and on a laptop. Fixtures are files next to the suite. |
| Reading files outside the suite's directory | Suites can be shared and run without exposing other files. |
| Current time, random values, environment variables | A mapping's output depends only on its input. Time-zone conversions name both zones. |
| Real customer data in bundled examples | All examples are synthetic. Fixtures in your own suites should be synthetic or anonymised. |

## Growing the vocabulary

New transforms are added only when they are:
- **deterministic:** the same input always gives the same output, independent of locale, time zone and platform;
- **bounded:** all sizes and counts are capped at load time;
- **total:** every input gives either a value or a coded failure, never an exception;
- **explicit:** choices such as rounding or a time zone must be stated, and there are no hidden defaults that change results.

An addition is a minor version and is listed in the CHANGELOG. Existing `jsp-mapping/1` documents keep their meaning. A change in meaning requires a new format, `jsp-mapping/2` (see [mapping-format.md](mapping-format.md)).

## Possible later additions

These are not commitments:
- XML or CSV fixtures, through a separate input adapter that produces the same JSON tree;
- concatenation of several source fields;
- conditional defaults based on another field's value, if they can be expressed as data.
