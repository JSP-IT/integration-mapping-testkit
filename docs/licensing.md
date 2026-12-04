# Licensing review

Reviewed for v0.1.0 on 2026-12-04.

## Project license

`integration-mapping-testkit` is licensed under the [Apache License, Version 2.0](../LICENSE). The `LICENSE` file is the unmodified text published at <https://www.apache.org/licenses/LICENSE-2.0.txt> (SHA-256 `cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30`). The `NOTICE` file names the copyright holder. Under section 4(d), redistributors must keep it.

## Runtime dependencies (in the jar's dependency list and the CLI distribution)

| Component | Version | License | Notes |
| --- | --- | --- | --- |
| com.fasterxml.jackson.core:jackson-databind | 2.23.0 | Apache-2.0 | JSON tree model. Ships a NOTICE file, reproduced in THIRD-PARTY-NOTICES.md. |
| com.fasterxml.jackson.core:jackson-core | 2.23.0 | Apache-2.0 | Transitive. Ships the same NOTICE. |
| com.fasterxml.jackson.core:jackson-annotations | 2.23 | Apache-2.0 | Transitive |
| org.jetbrains.kotlin:kotlin-stdlib | 2.5.0 | Apache-2.0 | Kotlin runtime |
| org.jetbrains:annotations | 13.0 | Apache-2.0 | Transitive (kotlin-stdlib) |

The license of each component was taken from its Maven POM. For jackson-databind, it was checked in the `META-INF/LICENSE` and `META-INF/NOTICE` of the jar.

## Build and test only (not shipped)

| Component | License |
| --- | --- |
| JUnit 6 (junit-bom 6.1.3, junit-jupiter, junit-platform-launcher) | EPL-2.0 |
| Kotlin Gradle plugin 2.5.0 | Apache-2.0 |
| Gradle 9.9.3 (wrapper, verified with `distributionSha256Sum`) | Apache-2.0 |

JUnit is EPL-2.0, which is weak copyleft. It is used only to run this project's tests, and is neither shipped nor linked into the artifacts, so it places no obligation on users of the toolkit.

## Compatibility

- Every shipped dependency is Apache-2.0, which is compatible with the project license.
- The Jackson NOTICE text is reproduced in `THIRD-PARTY-NOTICES.md`, and the CLI distribution includes `LICENSE`, `NOTICE` and `THIRD-PARTY-NOTICES.md`. The Jackson jars also carry their own notices.
- No copyleft dependency is shipped.

When a dependency is added or updated, re-check its license and update this file and THIRD-PARTY-NOTICES.md in the same change.
