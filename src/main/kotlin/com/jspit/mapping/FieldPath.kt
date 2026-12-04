package com.jspit.mapping

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode

/**
 * A dotted field path such as `order.lines[0].sku`. Property names are letters, digits, `_` and `-`;
 * `[n]` selects an array element. There are no wildcards or expressions.
 */
public class FieldPath private constructor(public val text: String, internal val steps: List<Step>) {
    internal sealed interface Step {
        data class Property(val name: String) : Step

        data class Index(val index: Int) : Step
    }

    /** Looks the path up in [root]. Returns null when any step is absent; a JSON null value is returned as a NullNode. */
    public fun get(root: JsonNode): JsonNode? {
        var node: JsonNode = root
        for (step in steps) {
            node = when (step) {
                is Step.Property -> if (node.isObject) node.get(step.name) ?: return null else return null
                is Step.Index -> if (node.isArray && step.index < node.size()) node.get(step.index) else return null
            }
        }
        return node
    }

    /** Writes [value] at this path in [root], creating intermediate objects. Paths with indices cannot be targets. */
    internal fun set(root: ObjectNode, value: JsonNode) {
        var node: ObjectNode = root
        steps.forEachIndexed { i, step ->
            val name = (step as Step.Property).name
            if (i == steps.lastIndex) {
                node.set<JsonNode>(name, value)
            } else {
                node = (node.get(name) as? ObjectNode) ?: JsonNodeFactory.instance.objectNode().also { node.set<JsonNode>(name, it) }
            }
        }
    }

    internal val hasIndex: Boolean get() = steps.any { it is Step.Index }

    /** True when this path equals [other] or one is a prefix of the other. */
    internal fun overlaps(other: FieldPath): Boolean {
        val n = minOf(steps.size, other.steps.size)
        return steps.subList(0, n) == other.steps.subList(0, n)
    }

    override fun toString(): String = text

    override fun equals(other: Any?): Boolean = other is FieldPath && other.text == text

    override fun hashCode(): Int = text.hashCode()

    public companion object {
        private val segment = Regex("""^([A-Za-z_][A-Za-z0-9_-]{0,63})((?:\[\d{1,6}])*)$""")
        private const val MAX_STEPS = 32

        /** Parses a path, or throws [IllegalArgumentException] with an explanation. */
        public fun parse(text: String): FieldPath {
            require(text.isNotBlank()) { "a field path must not be empty" }
            require(text.length <= 512) { "field path is longer than 512 characters" }
            val steps = mutableListOf<Step>()
            for (part in text.split('.')) {
                val m = segment.matchEntire(part)
                    ?: throw IllegalArgumentException("'$text' is not a valid field path (use names such as order.lines[0].sku)")
                steps += Step.Property(m.groupValues[1])
                Regex("""\[(\d+)]""").findAll(m.groupValues[2]).forEach { steps += Step.Index(it.groupValues[1].toInt()) }
            }
            require(steps.size <= MAX_STEPS) { "field path has more than $MAX_STEPS steps" }
            return FieldPath(text, steps)
        }
    }
}

internal fun emptyArray(): ArrayNode = JsonNodeFactory.instance.arrayNode()
