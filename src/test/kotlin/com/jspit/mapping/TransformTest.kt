package com.jspit.mapping

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class TransformTest {
    private fun apply(transform: String, value: String): MappingOutcome =
        mapOne("""[{"target": "t", "source": "v", "transform": [$transform]}]""", """{"v": $value}""")

    private fun result(transform: String, value: String): String = apply(transform, value).output!!.get("t").toString()

    private fun failure(transform: String, value: String): String = apply(transform, value).errors.single().code

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource(
        "HALF_EVEN, 2.345, 2.34",
        "HALF_EVEN, 2.355, 2.36",
        "HALF_UP, 2.345, 2.35",
        "DOWN, 2.349, 2.34",
        "CEILING, -2.341, -2.34",
        "FLOOR, -2.341, -2.35",
        "HALF_EVEN, 10, 10.00",
    )
    fun `decimal rounding is exact and explicit`(mode: String, input: String, expected: String) {
        assertEquals(expected, result("""{"op": "decimal", "scale": 2, "rounding": "$mode"}""", input))
    }

    @Test
    fun `decimal arithmetic never goes through binary floating point`() {
        assertEquals("0.30", result("""{"op": "multiply", "by": "3"}, {"op": "decimal", "scale": 2, "rounding": "UNNECESSARY"}""", "0.1"))
        assertEquals("0.33", result("""{"op": "divide", "by": "3", "scale": 2, "rounding": "HALF_EVEN"}""", "1"))
        assertEquals("19.90", result("""{"op": "divide", "by": "100", "scale": 2, "rounding": "UNNECESSARY"}""", "1990"))
        assertEquals("12345678901234567890.12", result("""{"op": "decimal", "scale": 2, "rounding": "HALF_EVEN"}""", "\"12345678901234567890.123\""))
    }

    @Test
    fun `rounding that is not allowed is a failure`() {
        assertEquals(FailureCodes.ROUNDING_REQUIRED, failure("""{"op": "decimal", "scale": 0, "rounding": "UNNECESSARY"}""", "2.5"))
        assertEquals(FailureCodes.ROUNDING_REQUIRED, failure("""{"op": "divide", "by": "3", "scale": 2, "rounding": "UNNECESSARY"}""", "1"))
    }

    @Test
    fun `numbers from strings are strict`() {
        assertEquals("12.50", result("""{"op": "toNumber"}""", "\" 12.50 \""))
        for (bad in listOf("\"1,5\"", "\"1e3\"", "\"0x10\"", "\"\"", "\"--1\"", "\"NaN\"")) {
            assertEquals(FailureCodes.INVALID_NUMBER, failure("""{"op": "toNumber"}""", bad), bad)
        }
        assertEquals(FailureCodes.TYPE_MISMATCH, failure("""{"op": "toNumber"}""", "true"))
        assertEquals("\"1000000\"", result("""{"op": "toString"}""", "1000000"))
        assertEquals("\"2.50\"", result("""{"op": "toString"}""", "2.50"))
    }

    @Test
    fun `dates are parsed strictly`() {
        assertEquals("\"2026-12-31\"", result("""{"op": "date", "from": "dd.MM.yyyy", "to": "yyyy-MM-dd"}""", "\"31.12.2026\""))
        assertEquals("\"2024-02-29\"", result("""{"op": "date", "from": "dd.MM.yyyy", "to": "yyyy-MM-dd"}""", "\"29.02.2024\""))
        for (bad in listOf("\"29.02.2026\"", "\"31.04.2026\"", "\"1.1.2026\"", "\"2026-01-01\"")) {
            assertEquals(FailureCodes.INVALID_DATE, failure("""{"op": "date", "from": "dd.MM.yyyy", "to": "yyyy-MM-dd"}""", bad), bad)
        }
    }

    @ParameterizedTest(name = "{0} in {1} -> {3}")
    @CsvSource(
        "'2026-03-29 02:30', Europe/Helsinki, UTC, '2026-03-29T00:30:00Z'",
        "'2026-03-29 04:30', Europe/Helsinki, UTC, '2026-03-29T01:30:00Z'",
        "'2026-10-25 12:00', Europe/Helsinki, UTC, '2026-10-25T10:00:00Z'",
        "'2026-07-01 00:30', Europe/Helsinki, UTC, '2026-06-30T21:30:00Z'",
        "'2026-07-01 00:30', UTC, America/New_York, '2026-06-30T20:30:00-04:00'",
    )
    fun `time zone conversions are explicit`(local: String, zone: String, target: String, expected: String) {
        val t = """{"op": "datetime", "from": "yyyy-MM-dd HH:mm", "zone": "$zone", "targetZone": "$target"}"""
        assertEquals("\"$expected\"", result(t, "\"$local\""))
    }

    @Test
    fun `offset date-times keep their instant`() {
        val t = """{"op": "datetime", "zone": "UTC", "targetZone": "Europe/Helsinki", "to": "yyyy-MM-dd HH:mm"}"""
        assertEquals("\"2026-01-01 02:00\"", result(t, "\"2026-01-01T00:00:00Z\""))
        assertEquals("\"2026-01-01 02:00\"", result(t, "\"2025-12-31T19:00:00-05:00\""))
        assertEquals(FailureCodes.INVALID_DATE, failure(t, "\"yesterday\""))
    }

    @Test
    fun `strings are handled by code point and replacements are literal`() {
        assertEquals("\"\uD83D\uDE00b\"", result("""{"op": "substring", "start": 1, "length": 2}""", "\"a\uD83D\uDE00bc\""))
        assertEquals("\"\"", result("""{"op": "substring", "start": 10, "length": 2}""", "\"abc\""))
        assertEquals("\"a-b\"", result("""{"op": "replace", "from": ".*", "to": "-"}""", "\"a.*b\""))
        assertEquals("\"ab\"", result("""{"op": "maxLength", "length": 2, "onOverflow": "truncate"}""", "\"abc\""))
        assertEquals(FailureCodes.TOO_LONG, failure("""{"op": "maxLength", "length": 2}""", "\"abc\""))
        assertEquals(FailureCodes.TYPE_MISMATCH, failure("""{"op": "trim"}""", "5"))
    }

    @Test
    fun `value tables`() {
        val table = """{"op": "map", "values": {"FIN": "FI", "1": true}}"""
        assertEquals("\"FI\"", result(table, "\"FIN\""))
        assertEquals("true", result(table, "1.0"))
        assertEquals(FailureCodes.UNMAPPED_VALUE, failure(table, "\"GBR\""))
        assertEquals("\"GBR\"", result("""{"op": "map", "values": {"FIN": "FI"}, "otherwise": "keep"}""", "\"GBR\""))
        assertEquals("\"??\"", result("""{"op": "map", "values": {"FIN": "FI"}, "otherwise": "default", "default": "??"}""", "\"GBR\""))
    }
}
