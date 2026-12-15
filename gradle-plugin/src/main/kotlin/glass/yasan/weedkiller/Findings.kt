package glass.yasan.weedkiller

import groovy.json.JsonOutput

/** A failure of the check, at the class's declaration or the baseline's line. */
internal data class Finding(
    val className: String,
    val location: SourceLocation,
    val description: String,
)

/** The [new] dead classes, and the [outdated] baseline entries of classes that are no longer dead. */
internal class Findings(
    val new: List<Finding>,
    val outdated: List<Finding>,
) {
    val all: List<Finding> = new + outdated

    fun isEmpty(): Boolean = all.isEmpty()

    fun json(): String = JsonOutput.prettyPrint(
        JsonOutput.toJson(
            all.map { finding ->
                mapOf(
                    "class" to finding.className,
                    "path" to finding.location.file.path,
                    "line" to finding.location.line,
                    "description" to finding.description,
                )
            },
        ),
    ) + "\n"

    /** What is wrong and what to do about it. */
    fun message(updateCommand: String): String = listOfNotNull(
        new.takeIf { findings -> findings.isNotEmpty() }?.let { findings ->
            "${findings.size.counted("class", "classes")} nothing reaches:\n${list(findings)}\n" +
                "Delete the code. If only previews or other code R8 cannot see use it, mark it with one of the " +
                "weedkiller.exemptAnnotations."
        },
        outdated.takeIf { findings -> findings.isNotEmpty() }?.let { findings ->
            val entries = findings.size.counted("baseline entry", "baseline entries")
            "$entries no longer dead:\n${list(findings)}\nRemove them with $updateCommand"
        },
    ).joinToString("\n\n")

    private fun list(findings: List<Finding>) = findings.joinToString("\n") { (name, location) ->
        "  - $name (${location.file}:${location.line})"
    }

    companion object {
        fun compare(
            dead: List<String>,
            baseline: Baseline,
            locate: (String) -> SourceLocation?,
        ): Findings = Findings(
            new = (dead - baseline.lines.keys).map { name ->
                Finding(
                    className = name,
                    location = locate(name) ?: SourceLocation(baseline.file, 1),
                    description = "Nothing reaches $name: delete it.",
                )
            },
            outdated = (baseline.lines - dead.toSet()).toSortedMap().map { (name, line) ->
                Finding(
                    className = name,
                    location = SourceLocation(baseline.file, line),
                    description = "$name is no longer dead: remove it from the baseline.",
                )
            },
        )
    }
}
