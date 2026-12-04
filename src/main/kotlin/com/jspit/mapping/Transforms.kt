package com.jspit.mapping

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

/** A value could not be mapped. [code] is stable; the message never quotes more than a short excerpt. */
public class MappingFailure(public val code: String, message: String) : Exception(message)

/** Stable codes for mapping failures. */
public object FailureCodes {
    public const val MISSING_FIELD: String = "missing-field"
    public const val NULL_VALUE: String = "null-value"
    public const val TYPE_MISMATCH: String = "type-mismatch"
    public const val INVALID_NUMBER: String = "invalid-number"
    public const val INVALID_DATE: String = "invalid-date"
    public const val UNMAPPED_VALUE: String = "unmapped-value"
    public const val ROUNDING_REQUIRED: String = "rounding-required"
    public const val TOO_LONG: String = "too-long"
    public const val TOO_MANY_ITEMS: String = "too-many-items"
}

/**
 * One step of the transformation vocabulary. The vocabulary is closed: there is no scripting,
 * no expressions and no way to load code. Each transform is validated when the mapping is loaded.
 */
public sealed class Transform(public val op: String) {
    internal abstract fun apply(value: JsonNode): JsonNode

    internal object Trim : Transform("trim") {
        override fun apply(value: JsonNode): JsonNode = text(string(value, op).trim())
    }

    internal object Uppercase : Transform("uppercase") {
        override fun apply(value: JsonNode): JsonNode = text(string(value, op).uppercase(Locale.ROOT))
    }

    internal object Lowercase : Transform("lowercase") {
        override fun apply(value: JsonNode): JsonNode = text(string(value, op).lowercase(Locale.ROOT))
    }

    /** Code points [start, start + length), clipped to the string. */
    internal class Substring(private val start: Int, private val length: Int) : Transform("substring") {
        override fun apply(value: JsonNode): JsonNode {
            val s = string(value, op)
            val cps = s.codePoints().toArray()
            val from = minOf(start, cps.size)
            val to = minOf(cps.size, from + length)
            return text(String(cps, from, to - from))
        }
    }

    /** Literal (not regular-expression) replacement of every occurrence. */
    internal class Replace(private val from: String, private val to: String) : Transform("replace") {
        override fun apply(value: JsonNode): JsonNode = text(string(value, op).replace(from, to))
    }

    internal class MaxLength(private val length: Int, private val truncate: Boolean) : Transform("maxLength") {
        override fun apply(value: JsonNode): JsonNode {
            val s = string(value, op)
            val count = s.codePointCount(0, s.length)
            if (count <= length) return value
            if (!truncate) throw MappingFailure(FailureCodes.TOO_LONG, "the value has $count characters; at most $length are allowed")
            return text(s.substring(0, s.offsetByCodePoints(0, length)))
        }
    }

    internal object ToNumber : Transform("toNumber") {
        override fun apply(value: JsonNode): JsonNode = JsonNodeFactory.instance.numberNode(number(value, op))
    }

    /** Numbers become plain decimal strings (never exponent notation); booleans become "true"/"false". */
    internal object ToText : Transform("toString") {
        override fun apply(value: JsonNode): JsonNode = when {
            value.isNumber -> text(value.decimalValue().toPlainString())
            value.isBoolean -> text(value.asBoolean().toString())
            value.isTextual -> value
            else -> throw MappingFailure(FailureCodes.TYPE_MISMATCH, "$op expects a string, number or boolean, got ${kind(value)}")
        }
    }

    internal class Decimal(private val scale: Int, private val rounding: RoundingMode) : Transform("decimal") {
        override fun apply(value: JsonNode): JsonNode = decimal(scaled(number(value, op), scale, rounding))
    }

    internal class Multiply(private val by: BigDecimal) : Transform("multiply") {
        override fun apply(value: JsonNode): JsonNode = decimal(number(value, op).multiply(by))
    }

    internal class Divide(private val by: BigDecimal, private val scale: Int, private val rounding: RoundingMode) : Transform("divide") {
        override fun apply(value: JsonNode): JsonNode = try {
            decimal(number(value, op).divide(by, scale, rounding))
        } catch (e: ArithmeticException) {
            throw MappingFailure(FailureCodes.ROUNDING_REQUIRED, "dividing needs rounding, but the rounding mode is UNNECESSARY")
        }
    }

    /** Reformats a calendar date. Patterns use java.time letters; parsing is strict. */
    internal class DateFormat(private val from: DateTimeFormatter, private val to: DateTimeFormatter) : Transform("date") {
        override fun apply(value: JsonNode): JsonNode {
            val s = string(value, op)
            val date = try {
                LocalDate.parse(s, from)
            } catch (e: DateTimeException) {
                throw MappingFailure(FailureCodes.INVALID_DATE, "'${excerpt(s)}' is not a valid date for the source pattern")
            }
            return text(date.format(to))
        }
    }

    /**
     * Converts a date-time. A source without an offset is read in [zone]; the result is written in
     * [targetZone], so every time-zone conversion is explicit in the mapping.
     */
    internal class DateTimeFormat(
        private val from: DateTimeFormatter?,
        private val zone: ZoneId,
        private val to: DateTimeFormatter?,
        private val targetZone: ZoneId,
    ) : Transform("datetime") {
        override fun apply(value: JsonNode): JsonNode {
            val s = string(value, op)
            val instant: Instant = try {
                if (from == null) {
                    runCatching { OffsetDateTime.parse(s).toInstant() }.getOrElse { LocalDateTime.parse(s).atZone(zone).toInstant() }
                } else {
                    LocalDateTime.parse(s, from).atZone(zone).toInstant()
                }
            } catch (e: DateTimeException) {
                throw MappingFailure(FailureCodes.INVALID_DATE, "'${excerpt(s)}' is not a valid date-time for the source pattern")
            }
            val target = instant.atZone(targetZone)
            return text(if (to == null) target.toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME) else target.format(to))
        }
    }

    /** Replaces values from a table. Keys are compared as text; numbers use their plain form. */
    internal class MapValues(
        private val values: Map<String, JsonNode>,
        private val otherwise: String,
        private val default: JsonNode?,
    ) : Transform("map") {
        override fun apply(value: JsonNode): JsonNode {
            val key = when {
                value.isTextual -> value.asText()
                value.isNumber -> value.decimalValue().stripTrailingZeros().toPlainString()
                value.isBoolean -> value.asBoolean().toString()
                else -> throw MappingFailure(FailureCodes.TYPE_MISMATCH, "$op expects a string, number or boolean, got ${kind(value)}")
            }
            values[key]?.let { return it.deepCopy() }
            return when (otherwise) {
                "keep" -> value
                "default" -> default!!.deepCopy()
                else -> throw MappingFailure(FailureCodes.UNMAPPED_VALUE, "'${excerpt(key)}' has no entry in the value table")
            }
        }
    }

    internal companion object {
        private val nodes = JsonNodeFactory.instance
        private val numberText = Regex("""^-?(0|[1-9]\d*)(\.\d+)?$""")

        fun text(s: String): JsonNode = nodes.textNode(s)

        fun decimal(d: BigDecimal): JsonNode = nodes.numberNode(d)

        fun string(value: JsonNode, op: String): String {
            if (!value.isTextual) throw MappingFailure(FailureCodes.TYPE_MISMATCH, "$op expects a string, got ${kind(value)}")
            return value.asText()
        }

        fun number(value: JsonNode, op: String): BigDecimal = when {
            value.isNumber -> value.decimalValue()
            value.isTextual -> {
                val s = value.asText().trim()
                if (s.length > 100 || !numberText.matches(s)) {
                    throw MappingFailure(FailureCodes.INVALID_NUMBER, "'${excerpt(s)}' is not a decimal number")
                }
                BigDecimal(s)
            }
            else -> throw MappingFailure(FailureCodes.TYPE_MISMATCH, "$op expects a number or numeric string, got ${kind(value)}")
        }

        fun scaled(n: BigDecimal, scale: Int, rounding: RoundingMode): BigDecimal = try {
            n.setScale(scale, rounding)
        } catch (e: ArithmeticException) {
            throw MappingFailure(FailureCodes.ROUNDING_REQUIRED, "the number needs rounding to $scale decimals, but the rounding mode is UNNECESSARY")
        }

        fun kind(value: JsonNode): String = when {
            value.isTextual -> "a string"
            value.isNumber -> "a number"
            value.isBoolean -> "a boolean"
            value.isObject -> "an object"
            value.isArray -> "an array"
            value.isNull -> "null"
            else -> "an unsupported value"
        }

        fun excerpt(s: String): String = if (s.length <= 40) s else s.take(40) + "..."
    }
}

/** Builds date-time formatters from mapping patterns, strictly and in the root locale. */
internal object Patterns {
    private val allowed = Regex("""^[yuMdHhmsSaEXxZz'\-/.:, T]{1,64}$""")

    fun formatter(pattern: String, field: String): DateTimeFormatter {
        require(allowed.matches(pattern)) {
            "$field: '$pattern' is not a supported pattern (use letters such as yyyy, MM, dd, HH, mm, ss and literal separators)"
        }
        return try {
            // 'yyyy' means year-of-era, which strict resolution cannot use without an era; 'uuuu' is the plain year.
            DateTimeFormatter.ofPattern(pattern.replace('y', 'u'), Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("$field: '$pattern' is not a valid date pattern")
        }
    }
}
