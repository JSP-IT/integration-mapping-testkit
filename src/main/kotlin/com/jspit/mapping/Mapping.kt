package com.jspit.mapping

import com.fasterxml.jackson.databind.JsonNode
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.file.Path
import java.time.DateTimeException
import java.time.ZoneId

/** What to do when a source field is absent. */
public enum class WhenMissing { ERROR, OMIT, NULL, DEFAULT }

/** What to do when a source field is JSON null. */
public enum class WhenNull { KEEP, OMIT, DEFAULT, ERROR }

/** One rule of a mapping. */
public sealed class FieldRule {
    /** Where the rule writes. */
    public abstract val target: FieldPath

    /** Copies (and optionally transforms) one source value, or writes a constant. */
    public class Value internal constructor(
        override val target: FieldPath,
        public val source: FieldPath?,
        public val constant: JsonNode?,
        public val transforms: List<Transform>,
        public val whenMissing: WhenMissing,
        public val whenNull: WhenNull,
        public val default: JsonNode?,
    ) : FieldRule()

    /** Maps every element of a source array with nested rules whose paths are relative to the element. */
    public class Each internal constructor(
        override val target: FieldPath,
        public val source: FieldPath,
        public val fields: List<FieldRule>,
        public val whenMissing: WhenMissing,
        public val maxItems: Int,
    ) : FieldRule()
}

/** A validated mapping (format `jsp-mapping/1`). */
public class Mapping internal constructor(public val name: String, public val fields: List<FieldRule>) {
    public companion object {
        /** The only mapping format this version reads. */
        public const val FORMAT: String = "jsp-mapping/1"

        /** Loads and validates a mapping file. */
        @Throws(MappingFormatException::class, JsonReadException::class)
        public fun load(path: Path, limits: JsonLimits = JsonLimits()): Mapping = parse(Json.readFile(path, limits), path.fileName.toString())

        /** Validates a parsed mapping document. */
        @Throws(MappingFormatException::class)
        public fun parse(document: JsonNode, name: String = "mapping"): Mapping = MappingParser(name).parse(document)
    }
}

/** A mapping or suite document is not valid. [problems] lists every problem found, with its location. */
public class MappingFormatException(public val problems: List<String>) :
    Exception("invalid mapping:\n  - " + problems.joinToString("\n  - "))

private const val MAX_FIELDS = 1000
private const val MAX_TRANSFORMS = 20
private const val MAX_TABLE = 1000
private const val MAX_TEXT = 256
private const val MAX_NESTING = 4
private const val DEFAULT_MAX_ITEMS = 10_000

private class MappingParser(private val name: String) {
    private val problems = mutableListOf<String>()

    fun parse(doc: JsonNode): Mapping {
        if (!doc.isObject) throw MappingFormatException(listOf("$name: the mapping must be a JSON object"))
        allowed(doc, "", setOf("format", "name", "fields"))
        val format = doc.get("format")?.asText()
        if (format != Mapping.FORMAT) {
            val hint = if (format?.startsWith("jsp-mapping/") == true) " (this version reads ${Mapping.FORMAT} only)" else ""
            problems += "format must be \"${Mapping.FORMAT}\"$hint"
        }
        val title = doc.get("name")?.takeIf { it.isTextual }?.asText() ?: name
        val fields = rules(doc.get("fields"), "fields", depth = 0)
        if (problems.isNotEmpty()) throw MappingFormatException(problems)
        return Mapping(title, fields)
    }

    private fun rules(node: JsonNode?, where: String, depth: Int): List<FieldRule> {
        if (node == null || !node.isArray || node.isEmpty) {
            problems += "$where must be a non-empty array of field rules"
            return emptyList()
        }
        if (node.size() > MAX_FIELDS) problems += "$where has more than $MAX_FIELDS rules"
        val result = node.mapIndexedNotNull { i, rule -> rule(rule, "$where[$i]", depth) }
        checkTargets(result, where)
        return result
    }

    private fun rule(node: JsonNode, where: String, depth: Int): FieldRule? {
        if (!node.isObject) {
            problems += "$where must be an object"
            return null
        }
        val target = path(node.get("target"), "$where.target") ?: return null
        if (target.hasIndex) problems += "$where.target must not contain array indices; use an \"each\" rule for arrays"
        return if (node.has("each")) each(node, target, where, depth) else value(node, target, where)
    }

    private fun value(node: JsonNode, target: FieldPath, where: String): FieldRule.Value? {
        allowed(node, where, setOf("target", "source", "constant", "transform", "whenMissing", "whenNull", "default"))
        val hasSource = node.has("source")
        val hasConstant = node.has("constant")
        if (hasSource == hasConstant) {
            problems += "$where needs exactly one of source or constant"
            return null
        }
        val source = if (hasSource) path(node.get("source"), "$where.source") else null
        val whenMissing = enumValue(node.get("whenMissing"), "$where.whenMissing", WhenMissing.ERROR)
        val whenNull = enumValue(node.get("whenNull"), "$where.whenNull", WhenNull.KEEP)
        val default = node.get("default")
        if ((whenMissing == WhenMissing.DEFAULT || whenNull == WhenNull.DEFAULT) && default == null) {
            problems += "$where needs a default value for whenMissing/whenNull \"default\""
        }
        if (default != null && whenMissing != WhenMissing.DEFAULT && whenNull != WhenNull.DEFAULT) {
            problems += "$where has a default that is never used; set whenMissing or whenNull to \"default\""
        }
        if (hasConstant && (node.has("whenMissing") || node.has("whenNull") || node.has("transform"))) {
            problems += "$where: a constant cannot have whenMissing, whenNull or transform"
        }
        val transforms = transforms(node.get("transform"), "$where.transform")
        if (hasSource && source == null) return null
        return FieldRule.Value(target, source, node.get("constant")?.deepCopy(), transforms, whenMissing, whenNull, default?.deepCopy())
    }

    private fun each(node: JsonNode, target: FieldPath, where: String, depth: Int): FieldRule.Each? {
        allowed(node, where, setOf("target", "each"))
        val each = node.get("each")
        if (!each.isObject) {
            problems += "$where.each must be an object"
            return null
        }
        allowed(each, "$where.each", setOf("source", "fields", "whenMissing", "maxItems"))
        if (depth >= MAX_NESTING) problems += "$where: \"each\" rules are nested more than $MAX_NESTING levels deep"
        val source = path(each.get("source"), "$where.each.source")
        val whenMissing = enumValue(each.get("whenMissing"), "$where.each.whenMissing", WhenMissing.ERROR)
        if (whenMissing == WhenMissing.DEFAULT) problems += "$where.each.whenMissing must be error, omit or null"
        val maxItems = each.get("maxItems")?.let {
            if (!it.canConvertToInt() || it.asInt() !in 1..1_000_000) {
                problems += "$where.each.maxItems must be between 1 and 1000000"
                DEFAULT_MAX_ITEMS
            } else {
                it.asInt()
            }
        } ?: DEFAULT_MAX_ITEMS
        val fields = rules(each.get("fields"), "$where.each.fields", depth + 1)
        return source?.let { FieldRule.Each(target, it, fields, whenMissing, maxItems) }
    }

    private fun transforms(node: JsonNode?, where: String): List<Transform> {
        if (node == null) return emptyList()
        if (!node.isArray) {
            problems += "$where must be an array"
            return emptyList()
        }
        if (node.size() > MAX_TRANSFORMS) problems += "$where has more than $MAX_TRANSFORMS steps"
        return node.mapIndexedNotNull { i, step -> transform(step, "$where[$i]") }
    }

    private fun transform(node: JsonNode, where: String): Transform? {
        val op = node.get("op")?.takeIf { it.isTextual }?.asText()
        if (!node.isObject || op == null) {
            problems += "$where must be an object with an \"op\""
            return null
        }
        fun keys(vararg extra: String) = allowed(node, where, setOf("op", *extra))
        return try {
            when (op) {
                "trim" -> Transform.Trim.also { keys() }
                "uppercase" -> Transform.Uppercase.also { keys() }
                "lowercase" -> Transform.Lowercase.also { keys() }
                "toNumber" -> Transform.ToNumber.also { keys() }
                "toString" -> Transform.ToText.also { keys() }
                "substring" -> {
                    keys("start", "length")
                    Transform.Substring(int(node, "start", where, 0, 100_000), int(node, "length", where, 0, 100_000))
                }
                "replace" -> {
                    keys("from", "to")
                    val from = text(node, "from", where)
                    require(from.isNotEmpty()) { "$where.from must not be empty" }
                    Transform.Replace(from, text(node, "to", where))
                }
                "maxLength" -> {
                    keys("length", "onOverflow")
                    val overflow = node.get("onOverflow")?.asText() ?: "error"
                    require(overflow == "error" || overflow == "truncate") { "$where.onOverflow must be error or truncate" }
                    Transform.MaxLength(int(node, "length", where, 1, 100_000), overflow == "truncate")
                }
                "decimal" -> {
                    keys("scale", "rounding")
                    Transform.Decimal(int(node, "scale", where, 0, 18), rounding(node, where))
                }
                "multiply" -> {
                    keys("by")
                    Transform.Multiply(decimal(node, "by", where))
                }
                "divide" -> {
                    keys("by", "scale", "rounding")
                    val by = decimal(node, "by", where)
                    require(by.signum() != 0) { "$where.by must not be zero" }
                    Transform.Divide(by, int(node, "scale", where, 0, 18), rounding(node, where))
                }
                "date" -> {
                    keys("from", "to")
                    Transform.DateFormat(
                        Patterns.formatter(text(node, "from", where), "$where.from"),
                        Patterns.formatter(text(node, "to", where), "$where.to"),
                    )
                }
                "datetime" -> {
                    keys("from", "zone", "to", "targetZone")
                    Transform.DateTimeFormat(
                        node.get("from")?.let { Patterns.formatter(text(node, "from", where), "$where.from") },
                        zone(node, "zone", where),
                        node.get("to")?.let { Patterns.formatter(text(node, "to", where), "$where.to") },
                        zone(node, "targetZone", where),
                    )
                }
                "map" -> {
                    keys("values", "otherwise", "default")
                    val values = node.get("values")
                    require(values != null && values.isObject && !values.isEmpty) { "$where.values must be a non-empty object" }
                    require(values.size() <= MAX_TABLE) { "$where.values has more than $MAX_TABLE entries" }
                    val otherwise = node.get("otherwise")?.asText() ?: "error"
                    require(otherwise in setOf("error", "keep", "default")) { "$where.otherwise must be error, keep or default" }
                    require((otherwise == "default") == node.has("default")) {
                        "$where: give a default exactly when otherwise is \"default\""
                    }
                    Transform.MapValues(values.properties().associate { it.key to it.value.deepCopy() }, otherwise, node.get("default")?.deepCopy())
                }
                else -> {
                    problems += "$where: unknown op \"${op.take(40)}\" (see docs/mapping-format.md for the vocabulary)"
                    null
                }
            }
        } catch (e: IllegalArgumentException) {
            problems += e.message ?: "$where is invalid"
            null
        }
    }

    private fun checkTargets(rules: List<FieldRule>, where: String) {
        for (i in rules.indices) {
            for (j in i + 1 until rules.size) {
                if (rules[i].target.overlaps(rules[j].target)) {
                    problems += "$where: targets \"${rules[i].target}\" and \"${rules[j].target}\" overlap; each target may be written once"
                }
            }
        }
    }

    private fun allowed(node: JsonNode, where: String, keys: Set<String>) {
        node.fieldNames().forEach { if (it !in keys) problems += "${where.ifEmpty { name }}: unknown property \"${it.take(40)}\"" }
    }

    private fun path(node: JsonNode?, where: String): FieldPath? {
        if (node == null || !node.isTextual) {
            problems += "$where must be a field path string"
            return null
        }
        return try {
            FieldPath.parse(node.asText())
        } catch (e: IllegalArgumentException) {
            problems += "$where: ${e.message}"
            null
        }
    }

    private inline fun <reified E : Enum<E>> enumValue(node: JsonNode?, where: String, fallback: E): E {
        if (node == null) return fallback
        val value = enumValues<E>().firstOrNull { it.name.equals(node.asText(), ignoreCase = true) && node.isTextual }
        if (value == null) problems += "$where must be one of ${enumValues<E>().joinToString { it.name.lowercase() }}"
        return value ?: fallback
    }

    private fun int(node: JsonNode, key: String, where: String, min: Int, max: Int): Int {
        val v = node.get(key)
        require(v != null && v.isIntegralNumber && v.canConvertToInt() && v.asInt() in min..max) { "$where.$key must be an integer from $min to $max" }
        return v.asInt()
    }

    private fun text(node: JsonNode, key: String, where: String): String {
        val v = node.get(key)
        require(v != null && v.isTextual && v.asText().length <= MAX_TEXT) { "$where.$key must be a string of at most $MAX_TEXT characters" }
        return v.asText()
    }

    private fun decimal(node: JsonNode, key: String, where: String): BigDecimal {
        val v = node.get(key)
        require(v != null && (v.isNumber || v.isTextual)) { "$where.$key must be a decimal number" }
        return try {
            Transform.number(v, "")
        } catch (e: MappingFailure) {
            throw IllegalArgumentException("$where.$key must be a decimal number")
        }
    }

    private fun rounding(node: JsonNode, where: String): RoundingMode {
        val v = node.get("rounding")?.asText()
        require(v != null) { "$where.rounding is required (for example HALF_EVEN, HALF_UP or UNNECESSARY)" }
        return RoundingMode.entries.firstOrNull { it.name == v }
            ?: throw IllegalArgumentException("$where.rounding must be one of ${RoundingMode.entries.joinToString()}")
    }

    private fun zone(node: JsonNode, key: String, where: String): ZoneId {
        val v = node.get(key)?.asText() ?: throw IllegalArgumentException("$where.$key is required (an IANA time zone such as Europe/Helsinki or UTC)")
        return try {
            ZoneId.of(v)
        } catch (e: DateTimeException) {
            throw IllegalArgumentException("$where.$key: '${v.take(40)}' is not a time zone")
        }
    }
}
