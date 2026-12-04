package com.jspit.mapping

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MapperTest {
    @Test
    fun `copies, transforms and writes constants in rule order`() {
        val out = mapOne(
            """[{"target": "b.name", "source": "x.name", "transform": [{"op": "trim"}, {"op": "uppercase"}]},
                {"target": "a", "constant": 1},
                {"target": "b.id", "source": "x.id"}]""",
            """{"x": {"name": "  ada ", "id": 7}}""",
        )
        assertTrue(out.succeeded)
        assertEquals("""{"b":{"name":"ADA","id":7},"a":1}""", out.output.toString())
    }

    @Test
    fun `missing fields follow whenMissing`() {
        val rules = """[
            {"target": "error", "source": "absent"},
            {"target": "omit", "source": "absent", "whenMissing": "omit"},
            {"target": "null", "source": "absent", "whenMissing": "null"},
            {"target": "default", "source": "absent", "whenMissing": "default", "default": "D"}]"""
        val failed = mapOne(rules, "{}")
        assertFalse(failed.succeeded)
        assertNull(failed.output)
        assertEquals(listOf(MappingError(FailureCodes.MISSING_FIELD, "error", "source field 'absent' is missing")), failed.errors)
        val ok = mapOne(rules.replace("""{"target": "error", "source": "absent"},""", ""), "{}")
        assertEquals("""{"null":null,"default":"D"}""", ok.output.toString())
    }

    @Test
    fun `null values follow whenNull and are distinct from missing ones`() {
        val rules = """[
            {"target": "keep", "source": "v"},
            {"target": "omit", "source": "v", "whenNull": "omit"},
            {"target": "default", "source": "v", "whenNull": "default", "default": 0},
            {"target": "missingDefault", "source": "w", "whenMissing": "default", "whenNull": "keep", "default": "M"}]"""
        assertEquals("""{"keep":null,"default":0,"missingDefault":"M"}""", mapOne(rules, """{"v": null}""").output.toString())
        assertEquals("""{"keep":null,"default":0,"missingDefault":null}""", mapOne(rules, """{"v": null, "w": null}""").output.toString())
        val error = mapOne("""[{"target": "t", "source": "v", "whenNull": "error"}]""", """{"v": null}""")
        assertEquals(FailureCodes.NULL_VALUE, error.errors.single().code)
    }

    @Test
    fun `transforms are not applied to defaults or nulls`() {
        val out = mapOne("""[{"target": "t", "source": "v", "whenNull": "keep", "transform": [{"op": "uppercase"}]}]""", """{"v": null}""")
        assertEquals("""{"t":null}""", out.output.toString())
    }

    @Test
    fun `arrays are mapped element by element and every error is collected`() {
        val rules = """[{"target": "items", "each": {"source": "lines", "fields": [
            {"target": "sku", "source": "code"},
            {"target": "qty", "source": "n", "transform": [{"op": "toNumber"}]}]}}]"""
        val ok = mapOne(rules, """{"lines": [{"code": "A", "n": "1"}, {"code": "B", "n": "2.50"}]}""")
        assertEquals("""{"items":[{"sku":"A","qty":1},{"sku":"B","qty":2.50}]}""", ok.output.toString())
        val bad = mapOne(rules, """{"lines": [{"n": "x"}, {"code": "B"}]}""")
        assertEquals(
            listOf("missing-field@items[0].sku", "invalid-number@items[0].qty", "missing-field@items[1].qty"),
            bad.errors.map { "${it.code}@${it.target}" },
        )
    }

    @Test
    fun `array limits and wrong types are failures, not crashes`() {
        val rules = """[{"target": "items", "each": {"source": "lines", "maxItems": 2, "fields": [{"target": "a", "constant": 1}]}}]"""
        assertEquals(FailureCodes.TOO_MANY_ITEMS, mapOne(rules, """{"lines": [1, 2, 3]}""").errors.single().code)
        assertEquals(FailureCodes.TYPE_MISMATCH, mapOne(rules, """{"lines": "nope"}""").errors.single().code)
        assertEquals(FailureCodes.MISSING_FIELD, mapOne(rules, "{}").errors.single().code)
    }

    @Test
    fun `source paths can select array elements`() {
        val out = mapOne("""[{"target": "first", "source": "lines[0].code"}, {"target": "third", "source": "lines[2].code", "whenMissing": "null"}]""",
            """{"lines": [{"code": "A"}, {"code": "B"}]}""")
        assertEquals("""{"first":"A","third":null}""", out.output.toString())
    }

    @Test
    fun `the same mapping and input always give the same output`() {
        val mapping = Mapping.load(repoRoot.resolve("examples/erp-sales-order-to-shipment/mapping.json"))
        val input = Json.readFile(repoRoot.resolve("examples/erp-sales-order-to-shipment/cases/basic.input.json"))
        val first = Json.write(Mapper(mapping).apply(input).output!!)
        repeat(5) { assertEquals(first, Json.write(Mapper(mapping).apply(input.deepCopy()).output!!)) }
    }

    @Test
    fun `mapping does not change its input`() {
        val input = json("""{"x": {"name": " a "}}""")
        val before = input.deepCopy<com.fasterxml.jackson.databind.JsonNode>()
        mapOne("""[{"target": "y", "source": "x.name", "transform": [{"op": "trim"}]}]""", input.toString())
        Mapper(mapping("""[{"target": "y", "source": "x"}]""")).apply(input)
        assertEquals(before, input)
    }
}
