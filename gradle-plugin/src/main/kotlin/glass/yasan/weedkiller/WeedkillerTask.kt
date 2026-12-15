package glass.yasan.weedkiller

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.Directory
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask

/** Finds the app's dead code from R8's usage.txt and hands it to [handle]. */
@UntrackedTask(because = "It searches the sources of every module, which are no inputs of it.")
internal abstract class WeedkillerTask : DefaultTask() {
    private companion object {
        private const val COMPOSE_PREVIEW = "androidx.compose.ui.tooling.preview.Preview"
        private const val USAGE_FILE = "usage.txt"
    }

    /** Why this build cannot run the check, when it cannot. */
    @get:Input
    @get:Optional
    abstract val problem: Property<String>

    @get:Input
    abstract val packages: SetProperty<String>

    @get:Input
    abstract val exemptAnnotations: SetProperty<String>

    /** R8's mapping. The Android Gradle plugin exposes no usage.txt, but R8 writes it next to this file. */
    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mapping: RegularFileProperty

    @get:Classpath
    abstract val classJars: ListProperty<RegularFile>

    @get:Classpath
    abstract val classDirectories: ListProperty<Directory>

    @get:Internal
    abstract val baseline: RegularFileProperty

    @get:Internal
    abstract val moduleDirectories: ListProperty<Directory>

    /** The root of this build and of every build it includes. */
    @get:Internal
    abstract val buildDirectories: ConfigurableFileCollection

    internal abstract fun handle(
        deadCode: DeadCode,
        classes: CompiledClasses,
        sources: SourceFiles,
    )

    @TaskAction
    fun run() {
        val usage = mapping.orNull?.asFile?.resolveSibling(USAGE_FILE)
        val failure = when {
            problem.isPresent -> problem.get()
            packages.get().isEmpty() -> "Set your own packages: weedkiller { packages.add(\"com.example\") }"
            usage?.exists() != true -> "$usage does not exist: R8 writes it next to its mapping."
            else -> null
        }
        if (failure != null) throw GradleException(failure)
        val packageFilter = PackageFilter(packages.get())
        val classFiles = (classDirectories.get() + classJars.get()).map { location -> location.asFile }
        val classes = CompiledClasses.read(classFiles, packageFilter, exemptAnnotations.get() + COMPOSE_PREVIEW)
        val sources = SourceFiles.index(
            roots = buildDirectories.files,
            outputDirectories = outputDirectories(
                modules = moduleDirectories.get().map { module -> module.asFile },
                artifacts = classFiles,
            ),
        )
        handle(
            DeadCode.find(Usage.parse(checkNotNull(usage).readText()), packageFilter, classes, sources),
            classes,
            sources,
        )
    }
}
