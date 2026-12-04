package com.jspit.mapping

import com.jspit.mapping.cli.EXIT_FAILED
import com.jspit.mapping.cli.EXIT_OK
import com.jspit.mapping.cli.EXIT_USAGE
import com.jspit.mapping.cli.run
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class SuiteAndReportTest {
    @TempDir
    lateinit var dir: Path

    private val simpleMapping = """{"format": "jsp-mapping/1", "fields": [
        {"target": "out.total", "source": "in.total", "transform": [{"op": "decimal", "scale": 2, "rounding": "HALF_EVEN"}]},
        {"target": "out.when", "source": "in.when", "transform": [{"op": "date", "from": "dd.MM.yyyy", "to": "yyyy-MM-dd"}]}]}"""

    private fun suite(cases: String, compare: String = ""): Path {
        write(dir, "mapping.json", simpleMapping)
        return write(dir, "suite.json", """{"format": "jsp-mapping-suite/1", "name": "S", "mapping": "mapping.json" $compare, "cases": $cases}""")
    }

    private fun cli(vararg args: String): Triple<Int, String, String> {
        val out = ByteArrayOutputStream()
        val err = ByteArrayOutputStream()
        val code = run(args.toList(), PrintStream(out, true, "UTF-8"), PrintStream(err, true, "UTF-8"))
        return Triple(code, out.toString("UTF-8"), err.toString("UTF-8"))
    }

    @Test
    fun `structural comparison reports pointers and kinds`() {
        val diffs = StructuralComparison.compare(
            json("""{"a": 1, "b": {"c": "x", "d": [1, 2]}, "e": true, "gone": 1}"""),
            json("""{"a": 2, "b": {"c": 5, "d": [1, 2, 3]}, "e": true, "extra": null}"""),
        )
        assertEquals(
            listOf("/a VALUE", "/b/c TYPE", "/b/d LENGTH", "/extra UNEXPECTED", "/gone MISSING"),
            diffs.map { "${it.pointer} ${it.kind}" },
        )
    }

    @Test
    fun `number comparison by value or exact scale`() {
        val e = json("""{"n": 10.50, "m": 2}""")
        val a = json("""{"n": 10.5, "m": 2.0}""")
        assertTrue(StructuralComparison.compare(e, a, NumberComparison.VALUE).isEmpty())
        assertEquals(listOf("/m", "/n"), StructuralComparison.compare(e, a, NumberComparison.EXACT).map { it.pointer })
    }

    @Test
    fun `ignored pointers and everything below them are skipped`() {
        val diffs = StructuralComparison.compare(json("""{"meta": {"at": 1}, "v": 1}"""), json("""{"meta": {"at": 2, "x": 3}, "v": 1}"""), ignore = setOf("/meta"))
        assertTrue(diffs.isEmpty())
    }

    @Test
    fun `cases pass, fail on differences and check expected failure codes`() {
        write(dir, "ok.in.json", """{"in": {"total": 10.555, "when": "01.02.2026"}}""")
        write(dir, "ok.out.json", """{"out": {"total": 10.56, "when": "2026-02-01"}}""")
        write(dir, "wrong.out.json", """{"out": {"total": 10.55, "when": "2026-02-01"}}""")
        write(dir, "bad-date.in.json", """{"in": {"total": 1, "when": "31.02.2026"}}""")
        val path = suite("""[
            {"name": "ok", "input": "ok.in.json", "expected": "ok.out.json"},
            {"name": "wrong", "input": "ok.in.json", "expected": "wrong.out.json"},
            {"name": "fails as expected", "input": "bad-date.in.json", "expectErrors": ["invalid-date"]},
            {"name": "fails differently", "input": "bad-date.in.json", "expectErrors": ["missing-field"]},
            {"name": "unexpected success", "input": "ok.in.json", "expectErrors": ["invalid-date"]}]""")
        val result = SuiteRunner().run(path)
        assertEquals(listOf(true, false, true, false, false), result.results.map { it.passed })
        assertEquals("/out/total", result.results[1].differences.single().pointer)
        val text = Reports.text(listOf(result))
        assertTrue(text.contains("FAIL  wrong") && text.contains("/out/total: expected 10.55, got 10.56"), text)
        assertTrue(text.contains("expected the mapping to fail with invalid-date, but it succeeded"), text)
    }

    @Test
    fun `suite files cannot reach outside their directory`() {
        write(dir.parent, "outside-${dir.fileName}.json", "{}")
        for (reference in listOf("../outside-${dir.fileName}.json", dir.parent.resolve("outside-${dir.fileName}.json").toString(), "sub/../../x.json")) {
            val escaped = reference.replace("\\", "\\\\")
            val ex = assertThrows<MappingFormatException> {
                Suite.load(suite("""[{"name": "a", "input": "$escaped", "expectErrors": ["x"]}]"""))
            }
            assertTrue(ex.problems.any { it.contains("outside") || it.contains("relative") }, ex.problems.toString())
        }
    }

    @Test
    fun `links that point outside the suite directory are refused`() {
        val outside = Files.createTempFile("outside", ".json")
        Files.writeString(outside, "{}")
        val link = dir.resolve("link.json")
        val created = runCatching { Files.createSymbolicLink(link, outside) }.isSuccess
        assumeTrue(created, "symbolic links are not available")
        val ex = assertThrows<MappingFormatException> { Suite.load(suite("""[{"name": "a", "input": "link.json", "expectErrors": ["x"]}]""")) }
        assertTrue(ex.problems.any { it.contains("through a link") }, ex.problems.toString())
        Files.deleteIfExists(outside)
    }

    @Test
    fun `invalid suites are reported`() {
        write(dir, "in.json", "{}")
        val problems = assertThrows<MappingFormatException> {
            Suite.load(write(dir, "suite.json", """{"format": "jsp-mapping-suite/9", "mapping": "missing.json", "extra": 1,
                "compare": {"numbers": "fuzzy", "ignore": ["no-slash"]},
                "cases": [{"name": "a", "input": "in.json"}, {"name": "a", "input": "in.json", "expected": "in.json", "expectErrors": ["x"]}]}"""))
        }.problems.joinToString("\n")
        for (expected in listOf("format must be", "missing.json does not exist", "unknown property \"extra\"", "compare.numbers",
            "compare.ignore[0]", "cases[0] needs exactly one", "\"a\" is used twice", "cases[1] needs exactly one")) {
            assertTrue(problems.contains(expected), "missing: $expected\n$problems")
        }
    }

    @Test
    fun `oversized, malformed and deeply nested fixtures do not crash the run`() {
        write(dir, "big.json", "{\"in\": \"" + "x".repeat(2000) + "\"}")
        write(dir, "broken.json", "{\"in\": ")
        write(dir, "deep.json", "[".repeat(100) + "]".repeat(100))
        write(dir, "dup.json", """{"in": 1, "in": 2}""")
        val path = suite("""[
            {"name": "big", "input": "big.json", "expectErrors": ["x"]},
            {"name": "broken", "input": "broken.json", "expectErrors": ["x"]},
            {"name": "deep", "input": "deep.json", "expectErrors": ["x"]},
            {"name": "dup", "input": "dup.json", "expectErrors": ["x"]}]""")
        val result = SuiteRunner(JsonLimits(maxBytes = 1000)).run(path)
        assertEquals(4, result.broken)
        val problems = result.results.map { it.problem!! }
        assertTrue(problems[0].contains("larger than 1000 bytes"), problems[0])
        assertTrue(problems[1].contains("not valid JSON"), problems[1])
        assertTrue(problems[2].contains("nested too deeply"), problems[2])
        assertTrue(problems[3].contains("duplicate property"), problems[3])
    }

    @Test
    fun `JUnit XML is well-formed and escapes test data`() {
        write(dir, "in.json", """{"in": {"total": 1, "when": "01.01.2026"}}""")
        write(dir, "out.json", """{"out": {"total": "<&>\u0007"}}""")
        val path = suite("""[{"name": "a <b> & \"c\"", "input": "in.json", "expected": "out.json"}]""")
        val xml = Reports.junitXml(listOf(SuiteRunner().run(path)))
        val doc = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }.newDocumentBuilder().parse(xml.byteInputStream())
        val case = doc.getElementsByTagName("testcase").item(0)
        assertEquals("a <b> & \"c\"", case.attributes.getNamedItem("name").nodeValue)
        assertEquals("output-mismatch", doc.getElementsByTagName("failure").item(0).attributes.getNamedItem("type").nodeValue)
        assertEquals("1", doc.documentElement.getAttribute("failures"))
        assertFalse(xml.contains("\u0007"))
        assertEquals(xml, Reports.junitXml(listOf(SuiteRunner().run(path))), "JUnit XML must be deterministic")
    }

    @Test
    fun `assertSuitePasses fails with the readable report`() {
        write(dir, "in.json", """{"in": {"total": 1, "when": "01.01.2026"}}""")
        write(dir, "out.json", """{"out": {"total": 2.00, "when": "2026-01-01"}}""")
        val error = assertThrows<AssertionError> { MappingAssertions.assertSuitePasses(suite("""[{"name": "a", "input": "in.json", "expected": "out.json"}]""")) }
        assertTrue(error.message!!.contains("/out/total: expected 2.00, got 1.00"), error.message)
    }

    @Test
    fun `command line exit codes, JUnit output and input protection`() {
        val examples = listOf("erp-sales-order-to-shipment", "erp-invoice-to-ledger").map { repoRoot.resolve("examples/$it/suite.json").toString() }
        val junit = dir.resolve("junit.xml").toString()
        val (code, out, _) = cli("test", *examples.toTypedArray(), "--junit", junit)
        assertEquals(EXIT_OK, code, out)
        assertTrue(out.contains("Total: 9/9 cases passed"), out)
        assertTrue(Files.readString(Path.of(junit)).contains("tests=\"9\""))

        write(dir, "in.json", """{"in": {"total": 1, "when": "01.01.2026"}}""")
        write(dir, "out.json", """{"out": {"total": 2.00, "when": "2026-01-01"}}""")
        val failing = suite("""[{"name": "a", "input": "in.json", "expected": "out.json"}]""").toString()
        assertEquals(EXIT_FAILED, cli("test", failing).first)
        assertEquals(EXIT_USAGE, cli("test", failing, "--junit", failing).first)
        assertEquals("""{"format": "jsp-mapping-suite/1", "name": "S", "mapping": "mapping.json" , "cases": [{"name": "a", "input": "in.json", "expected": "out.json"}]}""",
            Files.readString(Path.of(failing)))

        val mapped = cli("map", "--mapping", dir.resolve("mapping.json").toString(), "--input", dir.resolve("in.json").toString())
        assertEquals(EXIT_OK, mapped.first)
        assertEquals("{\n  \"out\" : {\n    \"total\" : 1.00,\n    \"when\" : \"2026-01-01\"\n  }\n}\n", mapped.second)
        write(dir, "bad.json", """{"in": {"total": 1, "when": "1.1.2026"}}""")
        val badMap = cli("map", "--mapping", dir.resolve("mapping.json").toString(), "--input", dir.resolve("bad.json").toString())
        assertEquals(EXIT_FAILED, badMap.first)
        assertTrue(badMap.third.contains("invalid-date at out.when"))

        assertEquals(EXIT_OK, cli("check", dir.resolve("mapping.json").toString()).first)
        write(dir, "invalid-mapping.json", """{"format": "jsp-mapping/1", "fields": [{"target": "a", "source": "b", "transform": [{"op": "eval"}]}]}""")
        val invalid = cli("check", dir.resolve("invalid-mapping.json").toString())
        assertEquals(EXIT_USAGE, invalid.first)
        assertTrue(invalid.third.contains("unknown op"))
        assertEquals(EXIT_USAGE, cli("test").first)
        assertEquals(EXIT_USAGE, cli("deploy").first)
        assertEquals(EXIT_USAGE, cli("test", failing, "--bogus").first)
        assertTrue(cli("--version").second.startsWith("mapping-testkit "))
    }
}
