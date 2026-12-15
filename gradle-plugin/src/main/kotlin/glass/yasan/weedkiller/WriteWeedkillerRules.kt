package glass.yasan.weedkiller

import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/** Writes the R8 rules that keep usage.txt to unreachable code only, under the source names. */
@DisableCachingByDefault(because = "Writing two lines is faster than fetching them from a cache.")
internal abstract class WriteWeedkillerRules : DefaultTask() {
    private companion object {
        private const val RULES = "-dontoptimize\n-dontobfuscate\n"
    }

    @get:OutputFile
    abstract val output: RegularFileProperty

    @TaskAction
    fun write() {
        output.get().asFile.writeText(RULES)
    }
}
