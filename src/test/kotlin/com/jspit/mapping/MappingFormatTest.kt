package com.jspit.mapping

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class MappingFormatTest {
    private fun problems(document: String): List<String> =
        assertThrows<MappingFormatException> { Mapping.parse(json(document)) }.problems

    private fun fieldProblems(fields: String): String =
        problems("""{"format": "jsp-mapping/1", "fields": $fields}""").joinToString("\n")

    @Test
    fun `only format version 1 is read`() {
        assertTrue(problems("""{"format": "jsp-mapping/2", "fields": [{"target": "a", "constant": 1}]}""")
            .single().contains("reads jsp-mapping/1 only"))
        assertTrue(problems("""{"fields": [{"target": "a", "constant": 1}]}""").single().contains("format must be"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["script", "eval", "javascript", "groovy", "regex", "exec", "class"])
    fun `there is no scripting or code loading`(op: String) {
        assertTrue(fieldProblems("""[{"target": "a", "source": "b", "transform": [{"op": "$op", "code": "x"}]}]""").contains("unknown op"))
    }

    @Test
    fun `invalid mappings report every problem with its location`() {
        val text = fieldProblems(
            """[
            {"target": "a", "source": "b", "colour": "red"},
            {"target": "c"},
            {"target": "d", "source": "e", "constant": 1},
            {"target": "f.g", "source": "h", "transform": [{"op": "decimal", "scale": 2}]},
            {"target": "i", "source": "j", "transform": [{"op": "date", "from": "dd.MM.yyyy;DROP", "to": "yyyy"}]},
            {"target": "k", "source": "l", "transform": [{"op": "datetime", "zone": "Mars/Base", "targetZone": "UTC"}]},
            {"target": "m", "source": "n", "whenMissing": "default"},
            {"target": "o", "source": "p", "whenMissing": "sometimes"},
            {"target": "q[0]", "source": "r"},
            {"target": "s", "source": "bad path!"},
            {"target": "t", "source": "u", "transform": [{"op": "divide", "by": 0, "scale": 2, "rounding": "HALF_UP"}]}
            ]""",
        )
        for (expected in listOf(
            "fields[0]: unknown property \"colour\"",
            "fields[1] needs exactly one of source or constant",
            "fields[2] needs exactly one of source or constant",
            "fields[3].transform[0].rounding is required",
            "fields[4].transform[0].from",
            "fields[5].transform[0].zone",
            "fields[6] needs a default value",
            "fields[7].whenMissing must be one of",
            "fields[8].target must not contain array indices",
            "fields[9].source",
            "fields[10].transform[0].by must not be zero",
        )) {
            assertTrue(text.contains(expected), "missing problem: $expected\n$text")
        }
    }

    @Test
    fun `targets may be written only once`() {
        assertTrue(fieldProblems("""[{"target": "a.b", "constant": 1}, {"target": "a", "constant": 2}]""").contains("overlap"))
        assertTrue(fieldProblems("""[{"target": "a", "constant": 1}, {"target": "a", "constant": 2}]""").contains("overlap"))
        Mapping.parse(json("""{"format": "jsp-mapping/1", "fields": [{"target": "a.b", "constant": 1}, {"target": "a.c", "constant": 2}]}"""))
    }

    @Test
    fun `limits keep mappings bounded`() {
        val many = (1..21).joinToString(",") { """{"op": "trim"}""" }
        assertTrue(fieldProblems("""[{"target": "a", "source": "b", "transform": [$many]}]""").contains("more than 20 steps"))
        val nested = (1..6).fold("""{"target": "x", "constant": 1}""") { inner, i ->
            """{"target": "l$i", "each": {"source": "s", "fields": [$inner]}}"""
        }
        assertTrue(fieldProblems("[$nested]").contains("nested more than 4 levels"))
        assertTrue(fieldProblems("""[{"target": "a", "source": "b", "transform": [{"op": "substring", "start": 0, "length": 999999999}]}]""")
            .contains("integer from 0 to 100000"))
    }

    @Test
    fun `field paths`() {
        val p = FieldPath.parse("order.lines[1].sku")
        assertEquals("\"B\"", p.get(json("""{"order": {"lines": [{"sku": "A"}, {"sku": "B"}]}}"""))!!.toString())
        assertEquals(null, p.get(json("""{"order": {"lines": []}}""")))
        for (bad in listOf("", "a..b", "a.", "a[x]", "a[-1]", "1a", "a b", "a.b.\$c")) {
            assertThrows<IllegalArgumentException>(bad) { FieldPath.parse(bad) }
        }
    }
}
