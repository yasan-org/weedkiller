package glass.yasan.weedkiller

import org.gradle.api.tasks.UntrackedTask

/** Rewrites the baseline with the classes that are dead now, and deletes it when there are none. */
@UntrackedTask(because = "It searches the sources of every module, which are no inputs of it.")
internal abstract class WeedkillerBaseline : WeedkillerTask() {
    override fun handle(
        deadCode: DeadCode,
        classes: CompiledClasses,
        sources: SourceFiles,
    ) {
        val file = baseline.get().asFile
        Baseline(file).write(deadCode.classes)
        if (deadCode.classes.isEmpty()) {
            logger.lifecycle("No dead classes, so there is no baseline.")
        } else {
            logger.lifecycle("Wrote ${deadCode.classes.size.counted("dead class", "dead classes")} to $file.")
        }
    }
}
