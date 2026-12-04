package com.jspit.mapping

import com.fasterxml.jackson.databind.JsonNode
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/** One test case: an input fixture and either an expected output fixture or expected failure codes. */
public data class TestCase(val name: String, val input: Path, val expected: Path?, val expectErrors: List<String>)

/** A suite (format `jsp-mapping-suite/1`): one mapping and its test cases. */
public class Suite internal constructor(
    public val name: String,
    public val file: Path,
    public val mappingFile: Path,
    public val cases: List<TestCase>,
    public val numbers: NumberComparison,
    public val ignore: Set<String>,
) {
    public companion object {
        /** The only suite format this version reads. */
        public const val FORMAT: String = "jsp-mapping-suite/1"
        private const val MAX_CASES = 1000

        /**
         * Loads a suite file. Every referenced file must be inside the suite file's directory:
         * absolute paths, `..` segments that leave it, and links that resolve outside it are refused.
         */
        @Throws(MappingFormatException::class, JsonReadException::class)
        public fun load(path: Path, limits: JsonLimits = JsonLimits()): Suite {
            val doc = Json.readFile(path, limits)
            val problems = mutableListOf<String>()
            val base = (path.toAbsolutePath().normalize().parent ?: Path.of(".").toAbsolutePath())
            if (!doc.isObject) throw MappingFormatException(listOf("${path.fileName}: the suite must be a JSON object"))
            doc.fieldNames().forEach { if (it !in setOf("format", "name", "mapping", "compare", "cases")) problems += "unknown property \"${it.take(40)}\"" }
            val format = doc.get("format")?.asText()
            if (format != FORMAT) problems += "format must be \"$FORMAT\""
            val mapping = file(base, doc.get("mapping"), "mapping", problems)
            val compare = doc.get("compare")
            var numbers = NumberComparison.VALUE
            val ignore = mutableSetOf<String>()
            if (compare != null) {
                compare.fieldNames().forEach { if (it !in setOf("numbers", "ignore")) problems += "compare: unknown property \"${it.take(40)}\"" }
                compare.get("numbers")?.let { n ->
                    numbers = NumberComparison.entries.firstOrNull { it.name.equals(n.asText(), ignoreCase = true) }
                        ?: NumberComparison.VALUE.also { problems += "compare.numbers must be value or exact" }
                }
                compare.get("ignore")?.forEachIndexed { i, p ->
                    if (!p.isTextual || !p.asText().startsWith("/")) problems += "compare.ignore[$i] must be a JSON Pointer such as /shipment/createdAt"
                    else ignore += p.asText()
                }
            }
            val cases = mutableListOf<TestCase>()
            val rawCases = doc.get("cases")
            if (rawCases == null || !rawCases.isArray || rawCases.isEmpty) problems += "cases must be a non-empty array"
            else if (rawCases.size() > MAX_CASES) problems += "cases has more than $MAX_CASES entries"
            val names = mutableSetOf<String>()
            rawCases?.takeIf { it.isArray }?.forEachIndexed { i, c -> case(c, i, base, problems, names)?.let { cases += it } }
            if (problems.isNotEmpty() || mapping == null) throw MappingFormatException(problems.map { "${path.fileName}: $it" })
            return Suite(doc.get("name")?.asText() ?: path.fileName.toString(), path, mapping, cases, numbers, ignore)
        }

        private fun case(node: JsonNode, i: Int, base: Path, problems: MutableList<String>, names: MutableSet<String>): TestCase? {
            val where = "cases[$i]"
            if (!node.isObject) {
                problems += "$where must be an object"
                return null
            }
            node.fieldNames().forEach { if (it !in setOf("name", "input", "expected", "expectErrors")) problems += "$where: unknown property \"${it.take(40)}\"" }
            val name = node.get("name")?.takeIf { it.isTextual && it.asText().isNotBlank() }?.asText()
            if (name == null) problems += "$where.name is required"
            else if (!names.add(name)) problems += "$where.name \"${name.take(40)}\" is used twice"
            val input = file(base, node.get("input"), "$where.input", problems)
            val hasExpected = node.has("expected")
            val hasErrors = node.has("expectErrors")
            if (hasExpected == hasErrors) problems += "$where needs exactly one of expected or expectErrors"
            val expected = if (hasExpected) file(base, node.get("expected"), "$where.expected", problems) else null
            val errors = node.get("expectErrors")?.let { e ->
                if (!e.isArray || e.isEmpty || !e.all { it.isTextual }) {
                    problems += "$where.expectErrors must be a non-empty array of failure codes"
                    emptyList()
                } else {
                    e.map { it.asText() }.sorted()
                }
            } ?: emptyList()
            if (name == null || input == null || (hasExpected && expected == null)) return null
            return TestCase(name, input, expected, errors)
        }

        /** Resolves a relative reference inside [base], refusing anything that would leave it. */
        internal fun file(base: Path, node: JsonNode?, where: String, problems: MutableList<String>): Path? {
            if (node == null || !node.isTextual || node.asText().isBlank()) {
                problems += "$where must be a relative file path"
                return null
            }
            val text = node.asText()
            if (text.length > 512 || text.contains('\u0000') || text.contains('\\') && text.contains(':')) {
                problems += "$where is not a valid relative path"
                return null
            }
            val relative = try {
                Path.of(text)
            } catch (e: IllegalArgumentException) {
                problems += "$where is not a valid relative path"
                return null
            } catch (e: java.nio.file.InvalidPathException) {
                problems += "$where is not a valid relative path"
                return null
            }
            if (relative.isAbsolute || relative.root != null) {
                problems += "$where must be relative to the suite file"
                return null
            }
            val resolved = base.resolve(relative).normalize()
            if (!resolved.startsWith(base)) {
                problems += "$where points outside the suite's directory"
                return null
            }
            if (!Files.isRegularFile(resolved)) {
                problems += "$where: file ${text.take(80)} does not exist"
                return null
            }
            val real = try {
                resolved.toRealPath()
            } catch (e: IOException) {
                problems += "$where cannot be read"
                return null
            }
            val realBase = try {
                base.toRealPath(LinkOption.NOFOLLOW_LINKS).toRealPath()
            } catch (e: IOException) {
                base
            }
            if (!real.startsWith(realBase)) {
                problems += "$where resolves (through a link) outside the suite's directory"
                return null
            }
            return real
        }
    }
}

/** The outcome of one test case. */
public data class CaseResult(
    val case: TestCase,
    val passed: Boolean,
    val differences: List<Difference>,
    val errors: List<MappingError>,
    /** Set when the case could not run, for example an unreadable fixture. */
    val problem: String?,
)

/** The outcome of one suite. */
public data class SuiteResult(val suite: Suite, val results: List<CaseResult>) {
    public val passed: Int get() = results.count { it.passed }
    public val failed: Int get() = results.count { !it.passed && it.problem == null }
    public val broken: Int get() = results.count { it.problem != null }
}

/** Runs suites. Fixtures are read with [limits]; nothing is written and nothing outside the suite directory is read. */
public class SuiteRunner(private val limits: JsonLimits = JsonLimits()) {
    /** Loads and runs a suite file. */
    @Throws(MappingFormatException::class, JsonReadException::class)
    public fun run(path: Path): SuiteResult {
        val suite = Suite.load(path, limits)
        val mapping = Mapping.load(suite.mappingFile, limits)
        return run(suite, mapping)
    }

    /** Runs a loaded suite with a loaded mapping. */
    public fun run(suite: Suite, mapping: Mapping): SuiteResult {
        val mapper = Mapper(mapping)
        return SuiteResult(suite, suite.cases.map { case -> runCase(case, mapper, suite) })
    }

    private fun runCase(case: TestCase, mapper: Mapper, suite: Suite): CaseResult {
        val input = try {
            Json.readFile(case.input, limits)
        } catch (e: JsonReadException) {
            return CaseResult(case, false, emptyList(), emptyList(), "input fixture: ${e.message}")
        }
        val outcome = mapper.apply(input)
        if (case.expected == null) {
            val codes = outcome.errors.map { it.code }.distinct().sorted()
            val passed = !outcome.succeeded && codes == case.expectErrors
            return CaseResult(case, passed, emptyList(), outcome.errors, null)
        }
        val expected = try {
            Json.readFile(case.expected, limits)
        } catch (e: JsonReadException) {
            return CaseResult(case, false, emptyList(), emptyList(), "expected fixture: ${e.message}")
        }
        if (!outcome.succeeded) return CaseResult(case, false, emptyList(), outcome.errors, null)
        val differences = StructuralComparison.compare(expected, outcome.output!!, suite.numbers, suite.ignore)
        return CaseResult(case, differences.isEmpty(), differences, emptyList(), null)
    }
}
