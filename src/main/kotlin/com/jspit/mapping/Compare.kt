package com.jspit.mapping

import com.fasterxml.jackson.databind.JsonNode

/** How numbers are compared. */
public enum class NumberComparison {
    /** 10.5 equals 10.50: values are compared, not their written scale. */
    VALUE,

    /** 10.5 differs from 10.50: the scale must match too, as when a receiving system expects two decimals. */
    EXACT,
}

/** One difference between the expected and the actual document. */
public data class Difference(val pointer: String, val kind: Kind, val expected: String?, val actual: String?) {
    /** Kinds of difference. */
    public enum class Kind { MISSING, UNEXPECTED, TYPE, VALUE, LENGTH }

    /** A one-line, human-readable description. */
    public fun describe(): String = when (kind) {
        Kind.MISSING -> "$pointer: missing (expected $expected)"
        Kind.UNEXPECTED -> "$pointer: unexpected (got $actual)"
        Kind.TYPE -> "$pointer: expected $expected, got $actual"
        Kind.VALUE -> "$pointer: expected $expected, got $actual"
        Kind.LENGTH -> "$pointer: expected $expected items, got $actual"
    }
}

/** Structural comparison of two JSON documents. Object property order is ignored; array order is not. */
public object StructuralComparison {
    /** Most differences reported for one comparison. */
    public const val MAX_DIFFERENCES: Int = 50

    /** Compares [expected] with [actual], skipping JSON Pointers listed in [ignore] (and everything below them). */
    public fun compare(
        expected: JsonNode,
        actual: JsonNode,
        numbers: NumberComparison = NumberComparison.VALUE,
        ignore: Set<String> = emptySet(),
    ): List<Difference> {
        val out = mutableListOf<Difference>()
        walk(expected, actual, "", numbers, ignore, out)
        return out
    }

    private fun walk(e: JsonNode, a: JsonNode, at: String, numbers: NumberComparison, ignore: Set<String>, out: MutableList<Difference>) {
        if (out.size >= MAX_DIFFERENCES || ignored(at, ignore)) return
        val pointer = at.ifEmpty { "/" }
        when {
            e.isObject && a.isObject -> {
                val names = (e.fieldNames().asSequence() + a.fieldNames().asSequence()).toSortedSet()
                for (name in names) {
                    val child = "$at/${escape(name)}"
                    val ev = e.get(name)
                    val av = a.get(name)
                    when {
                        ignored(child, ignore) -> Unit
                        av == null -> out += Difference(child, Difference.Kind.MISSING, render(ev!!), null)
                        ev == null -> out += Difference(child, Difference.Kind.UNEXPECTED, null, render(av))
                        else -> walk(ev, av, child, numbers, ignore, out)
                    }
                    if (out.size >= MAX_DIFFERENCES) return
                }
            }
            e.isArray && a.isArray -> {
                if (e.size() != a.size()) out += Difference(pointer, Difference.Kind.LENGTH, e.size().toString(), a.size().toString())
                for (i in 0 until minOf(e.size(), a.size())) walk(e.get(i), a.get(i), "$at/$i", numbers, ignore, out)
            }
            e.isNumber && a.isNumber -> {
                val same = if (numbers == NumberComparison.VALUE) {
                    e.decimalValue().compareTo(a.decimalValue()) == 0
                } else {
                    e.decimalValue() == a.decimalValue()
                }
                if (!same) out += Difference(pointer, Difference.Kind.VALUE, render(e), render(a))
            }
            type(e) != type(a) -> out += Difference(pointer, Difference.Kind.TYPE, "${type(e)} ${render(e)}", "${type(a)} ${render(a)}")
            e != a -> out += Difference(pointer, Difference.Kind.VALUE, render(e), render(a))
        }
    }

    private fun ignored(pointer: String, ignore: Set<String>): Boolean =
        ignore.any { pointer == it || pointer.startsWith("$it/") }

    private fun type(n: JsonNode): String = when {
        n.isObject -> "object"
        n.isArray -> "array"
        n.isTextual -> "string"
        n.isNumber -> "number"
        n.isBoolean -> "boolean"
        n.isNull -> "null"
        else -> "value"
    }

    /** Values are shown so a tester can fix the mapping; long values are shortened. */
    internal fun render(n: JsonNode): String {
        val text = when {
            n.isObject -> "{...}"
            n.isArray -> "[${n.size()} items]"
            n.isNumber -> n.decimalValue().toPlainString()
            else -> n.toString()
        }
        return if (text.length <= 80) text else text.take(77) + "..."
    }

    private fun escape(name: String): String = name.replace("~", "~0").replace("/", "~1")
}
