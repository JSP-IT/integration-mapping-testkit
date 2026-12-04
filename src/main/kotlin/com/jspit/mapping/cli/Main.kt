package com.jspit.mapping.cli

import com.jspit.mapping.Json
import com.jspit.mapping.JsonLimits
import com.jspit.mapping.JsonReadException
import com.jspit.mapping.Mapper
import com.jspit.mapping.Mapping
import com.jspit.mapping.MappingFormatException
import com.jspit.mapping.Reports
import com.jspit.mapping.SuiteResult
import com.jspit.mapping.SuiteRunner
import java.io.IOException
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess

internal const val EXIT_OK = 0
internal const val EXIT_FAILED = 1
internal const val EXIT_USAGE = 2

private const val VERSION = "0.1.0"

private val usage = """
    Usage:
      mapping-testkit test <suite.json>... [--junit <report.xml>] [--max-bytes <n>]
      mapping-testkit map --mapping <mapping.json> --input <input.json> [--output <file>]
      mapping-testkit check <mapping.json>...
      mapping-testkit --version

    Runs deterministic tests of declarative integration field mappings. Only the named
    files (and fixtures inside each suite's directory) are read; nothing is contacted.

    Exit codes: 0 all cases passed (or the command succeeded), 1 a case failed or the
    mapping failed, 2 usage error or an invalid mapping, suite or fixture file.
""".trimIndent()

public fun main(args: Array<String>) {
    exitProcess(run(args.toList(), System.out, System.err))
}

internal fun run(args: List<String>, out: PrintStream, err: PrintStream): Int {
    if (args.isEmpty() || args[0] in setOf("-h", "--help", "help")) {
        out.println(usage)
        return EXIT_OK
    }
    return try {
        when (args[0]) {
            "--version", "version" -> {
                out.println("mapping-testkit $VERSION")
                EXIT_OK
            }
            "test" -> test(args.drop(1), out, err)
            "map" -> map(args.drop(1), out, err)
            "check" -> check(args.drop(1), out, err)
            else -> usageError(err, "unknown command '${clean(args[0])}'")
        }
    } catch (e: UsageException) {
        usageError(err, e.message ?: "invalid arguments")
    } catch (e: MappingFormatException) {
        err.println("error: ${Reports.clean(e.message ?: "invalid file")}")
        EXIT_USAGE
    } catch (e: JsonReadException) {
        err.println("error: ${Reports.clean(e.message ?: "unreadable file")}")
        EXIT_USAGE
    }
}

private class UsageException(message: String) : Exception(message)

private class Options(args: List<String>, valued: Set<String>) {
    val values = mutableMapOf<String, String>()
    val positional = mutableListOf<String>()

    init {
        var i = 0
        while (i < args.size) {
            val a = args[i]
            when {
                a in valued -> {
                    if (i + 1 >= args.size) throw UsageException("$a needs a value")
                    if (values.put(a, args[i + 1]) != null) throw UsageException("$a is given twice")
                    i += 2
                }
                a.startsWith("-") -> throw UsageException("unknown option '${clean(a)}'")
                else -> {
                    positional += a
                    i++
                }
            }
        }
    }
}

private fun limits(options: Options): JsonLimits {
    val max = options.values["--max-bytes"] ?: return JsonLimits()
    val n = max.toLongOrNull()?.takeIf { it > 0 } ?: throw UsageException("--max-bytes must be a positive integer")
    return JsonLimits(maxBytes = n)
}

private fun test(args: List<String>, out: PrintStream, err: PrintStream): Int {
    val options = Options(args, setOf("--junit", "--max-bytes"))
    if (options.positional.isEmpty()) throw UsageException("give at least one suite file")
    val junit = options.values["--junit"]
    if (junit != null) refuseOverwrite(junit, options.positional)
    val runner = SuiteRunner(limits(options))
    val results = mutableListOf<SuiteResult>()
    for (suite in options.positional) results += runner.run(Path.of(suite))
    out.print(Reports.text(results))
    if (junit != null && !write(junit, Reports.junitXml(results), err)) return EXIT_USAGE
    return if (results.all { it.passed == it.results.size }) EXIT_OK else EXIT_FAILED
}

private fun map(args: List<String>, out: PrintStream, err: PrintStream): Int {
    val options = Options(args, setOf("--mapping", "--input", "--output", "--max-bytes"))
    if (options.positional.isNotEmpty()) throw UsageException("unexpected argument '${clean(options.positional[0])}'")
    val mappingPath = options.values["--mapping"] ?: throw UsageException("--mapping is required")
    val inputPath = options.values["--input"] ?: throw UsageException("--input is required")
    val output = options.values["--output"]
    if (output != null) refuseOverwrite(output, listOf(mappingPath, inputPath))
    val limits = limits(options)
    val mapping = Mapping.load(Path.of(mappingPath), limits)
    val outcome = Mapper(mapping).apply(Json.readFile(Path.of(inputPath), limits))
    if (!outcome.succeeded) {
        outcome.errors.forEach { err.println(Reports.clean("${it.code} at ${it.target}: ${it.message}")) }
        return EXIT_FAILED
    }
    val text = Json.write(outcome.output!!)
    if (output == null) out.print(text) else if (!write(output, text, err)) return EXIT_USAGE
    return EXIT_OK
}

private fun check(args: List<String>, out: PrintStream, err: PrintStream): Int {
    val options = Options(args, setOf("--max-bytes"))
    if (options.positional.isEmpty()) throw UsageException("give at least one mapping file")
    for (file in options.positional) {
        val mapping = Mapping.load(Path.of(file), limits(options))
        out.println("${clean(file)}: OK (${mapping.fields.size} rules)")
    }
    return EXIT_OK
}

private fun refuseOverwrite(output: String, inputs: List<String>) {
    val target = Path.of(output).toAbsolutePath().normalize()
    if (inputs.any { Path.of(it).toAbsolutePath().normalize() == target }) {
        throw UsageException("the output file must not overwrite an input file")
    }
}

private fun write(path: String, text: String, err: PrintStream): Boolean = try {
    Files.writeString(Path.of(path), text)
    true
} catch (e: IOException) {
    err.println("error: cannot write ${clean(path)}")
    false
}

private fun usageError(err: PrintStream, message: String): Int {
    err.println("error: ${Reports.clean(message)}")
    err.println("Run 'mapping-testkit --help' for usage.")
    return EXIT_USAGE
}

private fun clean(s: String): String = Reports.clean(s).take(200)
