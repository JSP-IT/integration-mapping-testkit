package com.jspit.mapping

import com.fasterxml.jackson.databind.JsonNode
import java.nio.file.Files
import java.nio.file.Path

internal fun json(text: String): JsonNode = Json.parse(text.toByteArray(), "test")

internal fun mapping(fields: String): Mapping = Mapping.parse(json("""{"format": "jsp-mapping/1", "fields": $fields}"""))

internal fun mapOne(fields: String, input: String): MappingOutcome = Mapper(mapping(fields)).apply(json(input))

internal fun write(dir: Path, name: String, content: String): Path {
    val path = dir.resolve(name)
    Files.createDirectories(path.parent)
    Files.writeString(path, content)
    return path
}

internal val repoRoot: Path = generateSequence(Path.of("").toAbsolutePath()) { it.parent }
    .first { Files.isDirectory(it.resolve("examples")) && Files.exists(it.resolve("settings.gradle.kts")) }
