package com.jspit.mapping

import java.io.StringWriter
import javax.xml.stream.XMLOutputFactory
import javax.xml.stream.XMLStreamWriter

/** Readable text and JUnit-compatible XML reports for suite results. Both are deterministic. */
public object Reports {
    /** A plain-text report with one line per case and the differences or errors under each failure. */
    public fun text(results: List<SuiteResult>): String {
        val b = StringBuilder()
        for (result in results) {
            b.append("Suite: ").append(clean(result.suite.name)).append(" (").append(result.suite.file.fileName).append(")\n")
            for (r in result.results) {
                val label = when {
                    r.problem != null -> "ERROR"
                    r.passed -> "PASS "
                    else -> "FAIL "
                }
                b.append("  ").append(label).append(' ').append(clean(r.case.name)).append('\n')
                details(r).forEach { b.append("      ").append(clean(it)).append('\n') }
            }
            b.append("  ").append(result.passed).append(" passed, ").append(result.failed).append(" failed, ")
                .append(result.broken).append(" could not run\n\n")
        }
        val total = results.sumOf { it.results.size }
        val passed = results.sumOf { it.passed }
        b.append("Total: ").append(passed).append('/').append(total).append(" cases passed\n")
        return b.toString()
    }

    /** JUnit XML (`testsuites` with one `testsuite` per suite), readable by CI systems and IDEs. */
    public fun junitXml(results: List<SuiteResult>): String {
        val out = StringWriter()
        val xml: XMLStreamWriter = XMLOutputFactory.newInstance().createXMLStreamWriter(out)
        xml.writeStartDocument("UTF-8", "1.0")
        xml.writeCharacters("\n")
        xml.writeStartElement("testsuites")
        xml.writeAttribute("name", "integration-mapping-testkit")
        xml.writeAttribute("tests", results.sumOf { it.results.size }.toString())
        xml.writeAttribute("failures", results.sumOf { it.failed }.toString())
        xml.writeAttribute("errors", results.sumOf { it.broken }.toString())
        for (result in results) {
            xml.writeCharacters("\n  ")
            xml.writeStartElement("testsuite")
            xml.writeAttribute("name", clean(result.suite.name))
            xml.writeAttribute("tests", result.results.size.toString())
            xml.writeAttribute("failures", result.failed.toString())
            xml.writeAttribute("errors", result.broken.toString())
            xml.writeAttribute("skipped", "0")
            for (r in result.results) {
                xml.writeCharacters("\n    ")
                xml.writeStartElement("testcase")
                xml.writeAttribute("classname", clean(result.suite.name))
                xml.writeAttribute("name", clean(r.case.name))
                if (!r.passed) {
                    val detail = details(r)
                    xml.writeCharacters("\n      ")
                    xml.writeStartElement(if (r.problem != null) "error" else "failure")
                    xml.writeAttribute("type", type(r))
                    xml.writeAttribute("message", clean(detail.firstOrNull() ?: "failed"))
                    xml.writeCharacters(clean(detail.joinToString("\n")))
                    xml.writeEndElement()
                    xml.writeCharacters("\n    ")
                }
                xml.writeEndElement()
            }
            xml.writeCharacters("\n  ")
            xml.writeEndElement()
        }
        xml.writeCharacters("\n")
        xml.writeEndElement()
        xml.writeEndDocument()
        xml.close()
        return out.toString() + "\n"
    }

    private fun type(r: CaseResult): String = when {
        r.problem != null -> "fixture-error"
        r.case.expected == null -> "unexpected-outcome"
        r.errors.isNotEmpty() -> "mapping-error"
        else -> "output-mismatch"
    }

    private fun details(r: CaseResult): List<String> = when {
        r.problem != null -> listOf(r.problem)
        r.passed -> emptyList()
        r.case.expected == null && r.errors.isEmpty() ->
            listOf("expected the mapping to fail with ${r.case.expectErrors.joinToString()}, but it succeeded")
        r.case.expected == null ->
            listOf("expected failure codes ${r.case.expectErrors.joinToString()}, got ${r.errors.map { it.code }.distinct().sorted().joinToString()}") +
                r.errors.map { "${it.code} at ${it.target}: ${it.message}" }
        r.errors.isNotEmpty() -> r.errors.map { "${it.code} at ${it.target}: ${it.message}" }
        else -> r.differences.map { it.describe() } +
            if (r.differences.size >= StructuralComparison.MAX_DIFFERENCES) listOf("(more differences not shown)") else emptyList()
    }

    /** Removes characters that are not allowed in XML or that control terminals. */
    internal fun clean(s: String): String = buildString {
        s.forEach { c ->
            when {
                c == '\n' || c == '\t' -> append(c)
                c.isISOControl() || Character.getType(c) == Character.FORMAT.toInt() || c in '\uFFFE'..'\uFFFF' -> append('?')
                else -> append(c)
            }
        }
    }
}

/** JUnit-friendly assertion: fails with the text report when any case of the suite fails. */
public object MappingAssertions {
    /** Runs the suite at [path] and throws [AssertionError] unless every case passes. */
    @JvmStatic
    public fun assertSuitePasses(path: java.nio.file.Path, limits: JsonLimits = JsonLimits()) {
        val result = SuiteRunner(limits).run(path)
        if (result.passed != result.results.size) throw AssertionError(Reports.text(listOf(result)))
    }
}
