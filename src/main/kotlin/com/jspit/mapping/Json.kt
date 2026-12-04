package com.jspit.mapping

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.core.StreamReadConstraints
import com.fasterxml.jackson.core.StreamReadFeature
import com.fasterxml.jackson.core.json.JsonReadFeature
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.databind.json.JsonMapper
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** Limits applied to every JSON document the toolkit reads (mappings, suites and fixtures). */
public data class JsonLimits(
    /** Largest accepted file, in bytes. */
    val maxBytes: Long = 5L * 1024 * 1024,
    /** Deepest accepted nesting of objects and arrays. */
    val maxDepth: Int = 64,
    /** Longest accepted string value, in characters. */
    val maxStringLength: Int = 1_000_000,
    /** Longest accepted number literal, in characters. Guards BigDecimal arithmetic. */
    val maxNumberLength: Int = 100,
) {
    init {
        require(maxBytes > 0 && maxDepth > 0 && maxStringLength > 0 && maxNumberLength > 0) { "limits must be positive" }
    }
}

/** A JSON document could not be read. The message never contains document content. */
public class JsonReadException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Strict, bounded JSON reading and deterministic writing. */
public object Json {
    internal fun mapper(limits: JsonLimits): ObjectMapper =
        JsonMapper.builder()
            .disable(JsonReadFeature.ALLOW_JAVA_COMMENTS, JsonReadFeature.ALLOW_SINGLE_QUOTES, JsonReadFeature.ALLOW_NON_NUMERIC_NUMBERS)
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .enable(SerializationFeature.INDENT_OUTPUT)
            // Keep the written scale of decimals (19.90 stays 19.90), so exact comparisons are possible.
            .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
            .build()
            .also {
                it.factory.setStreamReadConstraints(
                    StreamReadConstraints.builder()
                        .maxNestingDepth(limits.maxDepth)
                        .maxStringLength(limits.maxStringLength)
                        .maxNumberLength(limits.maxNumberLength)
                        .build(),
                )
            }

    private val writer: ObjectMapper = mapper(JsonLimits())

    /** Reads a JSON file within [limits]. */
    public fun readFile(path: Path, limits: JsonLimits = JsonLimits()): JsonNode {
        val size = try {
            Files.size(path)
        } catch (e: IOException) {
            throw JsonReadException("cannot read ${path.fileName}", e)
        }
        if (size > limits.maxBytes) {
            throw JsonReadException("${path.fileName} is larger than ${limits.maxBytes} bytes")
        }
        val bytes = try {
            Files.readAllBytes(path)
        } catch (e: IOException) {
            throw JsonReadException("cannot read ${path.fileName}", e)
        }
        return parse(bytes, path.fileName.toString(), limits)
    }

    /** Parses JSON text within [limits]. [name] identifies the document in messages. */
    public fun parse(bytes: ByteArray, name: String, limits: JsonLimits = JsonLimits()): JsonNode {
        if (bytes.size > limits.maxBytes) {
            throw JsonReadException("$name is larger than ${limits.maxBytes} bytes")
        }
        try {
            return mapper(limits).readTree(bytes) ?: throw JsonReadException("$name is empty")
        } catch (e: JsonProcessingException) {
            val where = e.location?.let { " at line ${it.lineNr}, column ${it.columnNr}" } ?: ""
            throw JsonReadException("$name is not valid JSON$where: ${kind(e)}", e)
        } catch (e: IOException) {
            throw JsonReadException("$name could not be read", e)
        }
    }

    /** Writes [node] as indented JSON with LF line endings. */
    public fun write(node: JsonNode): String = writer.writeValueAsString(node).replace("\r\n", "\n") + "\n"

    /** A content-free description of a parse failure. */
    private fun kind(e: JsonProcessingException): String {
        val text = e.originalMessage ?: ""
        return when {
            text.contains("Duplicate field", ignoreCase = true) || text.contains("duplicate", ignoreCase = true) -> "duplicate property"
            text.contains("nesting depth", ignoreCase = true) -> "nested too deeply"
            text.contains("String value length", ignoreCase = true) -> "string too long"
            text.contains("Number value length", ignoreCase = true) -> "number too long"
            text.contains("Trailing token", ignoreCase = true) -> "content after the document"
            text.contains("end-of-input", ignoreCase = true) -> "unexpected end of input"
            else -> "syntax error"
        }
    }
}
