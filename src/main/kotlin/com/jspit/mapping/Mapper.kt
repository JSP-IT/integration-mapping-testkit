package com.jspit.mapping

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.NullNode
import com.fasterxml.jackson.databind.node.ObjectNode

/** A failure while applying a mapping, located by the target field it was producing. */
public data class MappingError(val code: String, val target: String, val message: String)

/** The result of applying a mapping: an output document, or the errors that prevented it. */
public data class MappingOutcome(val output: ObjectNode?, val errors: List<MappingError>) {
    /** True when the mapping produced an output without errors. */
    public val succeeded: Boolean get() = output != null && errors.isEmpty()
}

/**
 * Applies a [Mapping] to an input document. The mapper is deterministic: the same mapping and input
 * always give the same output, with properties in the order the rules are written. It reads only the
 * document it is given.
 */
public class Mapper(private val mapping: Mapping) {
    /** Applies the mapping. All errors are collected; no partial output is returned when there are errors. */
    public fun apply(input: JsonNode): MappingOutcome {
        val errors = mutableListOf<MappingError>()
        val output = JsonNodeFactory.instance.objectNode()
        applyRules(mapping.fields, input, output, "", errors)
        return if (errors.isEmpty()) MappingOutcome(output, emptyList()) else MappingOutcome(null, errors)
    }

    private fun applyRules(rules: List<FieldRule>, input: JsonNode, output: ObjectNode, prefix: String, errors: MutableList<MappingError>) {
        for (rule in rules) {
            val target = prefix + rule.target.text
            try {
                when (rule) {
                    is FieldRule.Value -> value(rule, input)?.let { rule.target.set(output, it) }
                    is FieldRule.Each -> each(rule, input, target, errors)?.let { rule.target.set(output, it) }
                }
            } catch (e: MappingFailure) {
                errors += MappingError(e.code, target, e.message ?: e.code)
            }
        }
    }

    /** Returns the value to write, or null to omit the target. */
    private fun value(rule: FieldRule.Value, input: JsonNode): JsonNode? {
        rule.constant?.let { return it.deepCopy() }
        val source = rule.source!!
        val found = source.get(input)
        var value: JsonNode = when {
            found == null -> when (rule.whenMissing) {
                WhenMissing.ERROR -> throw MappingFailure(FailureCodes.MISSING_FIELD, "source field '${source.text}' is missing")
                WhenMissing.OMIT -> return null
                WhenMissing.NULL -> return NullNode.instance
                WhenMissing.DEFAULT -> return rule.default!!.deepCopy()
            }
            found.isNull -> when (rule.whenNull) {
                WhenNull.KEEP -> return NullNode.instance
                WhenNull.OMIT -> return null
                WhenNull.DEFAULT -> return rule.default!!.deepCopy()
                WhenNull.ERROR -> throw MappingFailure(FailureCodes.NULL_VALUE, "source field '${source.text}' is null")
            }
            else -> found
        }
        for (transform in rule.transforms) {
            try {
                value = transform.apply(value)
            } catch (e: MappingFailure) {
                throw MappingFailure(e.code, "${transform.op} on '${source.text}': ${e.message}")
            }
        }
        return value
    }

    private fun each(rule: FieldRule.Each, input: JsonNode, target: String, errors: MutableList<MappingError>): JsonNode? {
        val found = rule.source.get(input)
        if (found == null || found.isNull) {
            return when (rule.whenMissing) {
                WhenMissing.ERROR -> throw MappingFailure(FailureCodes.MISSING_FIELD, "source array '${rule.source.text}' is missing")
                WhenMissing.OMIT -> null
                else -> NullNode.instance
            }
        }
        if (!found.isArray) {
            throw MappingFailure(FailureCodes.TYPE_MISMATCH, "source '${rule.source.text}' must be an array, got ${Transform.kind(found)}")
        }
        if (found.size() > rule.maxItems) {
            throw MappingFailure(FailureCodes.TOO_MANY_ITEMS, "source array '${rule.source.text}' has ${found.size()} items; at most ${rule.maxItems} are allowed")
        }
        val result: ArrayNode = JsonNodeFactory.instance.arrayNode()
        found.forEachIndexed { i, element ->
            val item = JsonNodeFactory.instance.objectNode()
            applyRules(rule.fields, element, item, "$target[$i].", errors)
            result.add(item)
        }
        return result
    }
}
