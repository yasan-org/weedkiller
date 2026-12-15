package glass.yasan.weedkiller

import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.UntrackedTask
import java.io.File

/**
 * Fails on dead classes missing from the baseline, and on baseline entries that are no longer dead, so the
 * baseline can only shrink. Members are only reported: kotlinc inlines constants and inline functions, whose
 * originals then always look dead.
 */
@UntrackedTask(because = "It searches the sources of every module, which are no inputs of it.")
internal abstract class WeedkillerCheck : WeedkillerTask() {
    @get:Input
    abstract val updateCommand: Property<String>

    @get:Input
    abstract val inGitHubActions: Property<Boolean>

    @get:Input
    @get:Optional
    abstract val gitHubSummary: Property<String>

    @get:Input
    abstract val gitHubWorkspace: Property<String>

    @get:OutputDirectory
    abstract val reportDirectory: DirectoryProperty

    override fun handle(
        deadCode: DeadCode,
        classes: CompiledClasses,
        sources: SourceFiles,
    ) {
        val baselineFile = baseline.get().asFile
        val findings = Findings.compare(deadCode.classes, Baseline(baselineFile)) { name ->
            classes[name]?.let { compiled -> sources.locate(name, compiled) }
        }
        val reports = reportDirectory.get().asFile
        val report = reports.resolve("report.txt")
        report.writeText(deadCode.report())
        reports.resolve("findings.json").writeText(findings.json())
        logger.lifecycle("${deadCode.summary()} in $report.")

        val command = updateCommand.get()
        val gitHub = GitHubReport(findings, File(gitHubWorkspace.get()), command)
        if (inGitHubActions.get()) {
            gitHub.annotations().forEach(logger::quiet)
        }
        gitHubSummary.orNull?.let { summary -> File(summary).appendText(gitHub.summary()) }

        if (findings.isEmpty()) {
            logger.lifecycle("No new dead code.")
        } else {
            throw GradleException(findings.message(command))
        }
    }
}
