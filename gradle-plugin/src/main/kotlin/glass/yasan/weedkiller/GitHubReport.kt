package glass.yasan.weedkiller

import java.io.File

/** The [findings] as GitHub Actions shows them: annotations on the changed files and a job summary. */
internal class GitHubReport(
    private val findings: Findings,
    private val workspace: File,
    private val updateCommand: String,
) {
    private companion object {
        /** GitHub shows 10 annotations of a step and drops the rest. */
        private const val ANNOTATION_LIMIT = 10
    }

    fun annotations(): List<String> {
        val all = findings.all
        val shown = if (all.size > ANNOTATION_LIMIT) all.take(ANNOTATION_LIMIT - 1) else all
        val rest = all.size - shown.size
        return shown.map { finding ->
            val file = escapeProperty(relativePath(finding.location.file))
            val title = escapeProperty("Dead code: ${finding.className.substringAfterLast('.')}")
            "::error file=$file,line=${finding.location.line},title=$title::${escape(finding.description)}"
        } + listOfNotNull(
            "::error title=$rest more dead code findings::See the job summary for the full list."
                .takeIf { rest > 0 },
        )
    }

    fun summary(): String = buildString {
        appendLine("### Dead code")
        appendLine()
        if (findings.isEmpty()) {
            appendLine("No new dead code.")
        } else {
            val counts = listOf(
                findings.new.size to ("unreachable class" to "unreachable classes"),
                findings.outdated.size to ("outdated baseline entry" to "outdated baseline entries"),
            )
            appendLine(
                counts.filter { (count, _) -> count > 0 }
                    .joinToString(postfix = ".") { (count, label) -> count.counted(label.first, label.second) },
            )
            appendLine()
            appendLine("| Kind | Class | Location |")
            appendLine("| --- | --- | --- |")
            findings.new.forEach { finding -> appendLine(row("New dead class", finding)) }
            findings.outdated.forEach { finding -> appendLine(row("Outdated baseline entry", finding)) }
            if (findings.outdated.isNotEmpty()) {
                appendLine()
                appendLine("Remove outdated entries with `$updateCommand`.")
            }
        }
    }

    private fun row(
        kind: String,
        finding: Finding,
    ): String {
        val location = "${relativePath(finding.location.file)}:${finding.location.line}"
        return "| $kind | `${finding.className}` | `$location` |"
    }

    private fun relativePath(file: File): String =
        (if (file.startsWith(workspace)) file.relativeTo(workspace) else file).invariantSeparatorsPath

    private fun escape(text: String) = text.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")

    private fun escapeProperty(text: String) = escape(text).replace(":", "%3A").replace(",", "%2C")
}
