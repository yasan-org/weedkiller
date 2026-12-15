package glass.yasan.weedkiller

import com.android.build.api.artifact.ScopedArtifact
import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.ApplicationVariant
import com.android.build.api.variant.ScopedArtifacts
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.TaskProvider

/**
 * Fails an Android application's build when it holds a class nothing reaches.
 *
 * It adds the `weedkiller` build type: release with R8's optimization and obfuscation off, so R8's usage.txt
 * lists exactly the code unreachable from the manifest and the keep rules, under the source names. It is never
 * shipped, and only a build run with `-Pglass.yasan.weedkiller=true` has it: everywhere else it would only add a
 * variant that duplicates release.
 */
public class WeedkillerPlugin : Plugin<Project> {
    private companion object {
        private const val ANDROID_APPLICATION_PLUGIN_ID = "com.android.application"
        private const val BASELINE_FILE = "weedkiller-baseline.txt"
        private const val BUILD_TYPE = "weedkiller"
        private const val CHECK_TASK = "weedkillerCheck"
        private const val DEBUG = "debug"
        private const val ENABLED_PROPERTY = "glass.yasan.weedkiller"
        private const val EXTENSION = "weedkiller"
        private const val GROUP = "verification"
        private const val RELEASE = "release"
        private const val REPORT_DIRECTORY = "reports/weedkiller"
        private const val RULES_FILE = "weedkiller/rules.pro"
        private const val RULES_TASK = "writeWeedkillerRules"
        private const val UPDATE_TASK = "weedkillerBaseline"
    }

    override fun apply(target: Project): Unit = with(target) {
        val extension = extensions.create(EXTENSION, WeedkillerExtension::class.java)
        pluginManager.withPlugin(ANDROID_APPLICATION_PLUGIN_ID) {
            val tasks = registerTasks(extension)
            if (providers.gradleProperty(ENABLED_PROPERTY).map(String::toBoolean).getOrElse(false)) {
                configureApplication(tasks)
            } else {
                tasks.forEach { provider ->
                    provider.configure { task ->
                        task.problem.set("Run ${task.name} with -P$ENABLED_PROPERTY=true, which adds its build type.")
                    }
                }
            }
        }
    }

    private fun Project.registerTasks(extension: WeedkillerExtension): List<TaskProvider<out WeedkillerTask>> {
        val check = tasks.register(CHECK_TASK, WeedkillerCheck::class.java) { task ->
            task.description = "Fails on classes nothing reaches and on outdated dead code baseline entries."
            task.updateCommand.set("./gradlew -P$ENABLED_PROPERTY=true ${taskPrefix()}$UPDATE_TASK")
            task.reportDirectory.set(layout.buildDirectory.dir(REPORT_DIRECTORY))
            task.inGitHubActions.set(
                providers.environmentVariable("GITHUB_ACTIONS").map(String::toBoolean).orElse(false),
            )
            task.gitHubSummary.set(providers.environmentVariable("GITHUB_STEP_SUMMARY"))
            task.gitHubWorkspace.set(providers.environmentVariable("GITHUB_WORKSPACE").orElse(rootDir.path))
        }
        val update = tasks.register(UPDATE_TASK, WeedkillerBaseline::class.java) { task ->
            task.description = "Rewrites the dead code baseline, or deletes it when no dead class is left."
        }
        // Through `isolated`, so reading where the other modules are keeps project isolation intact.
        val modules = rootProject.allprojects.map { module -> module.isolated.projectDirectory }
        val builds = listOf(rootDir) + gradle.includedBuilds.map { build -> build.projectDir }
        return listOf(check, update).onEach { provider ->
            provider.configure { task ->
                task.group = GROUP
                task.packages.set(extension.packages)
                task.exemptAnnotations.set(extension.exemptAnnotations)
                task.baseline.set(layout.projectDirectory.file(BASELINE_FILE))
                task.moduleDirectories.set(modules)
                task.buildDirectories.from(builds)
            }
        }
    }

    private fun Project.taskPrefix(): String = if (path == ":") path else "$path:"

    private fun Project.configureApplication(weedkillerTasks: List<TaskProvider<out WeedkillerTask>>) {
        val rules = tasks.register(RULES_TASK, WriteWeedkillerRules::class.java) { task ->
            task.description = "Writes the R8 rules of the $BUILD_TYPE build type."
            task.output.set(layout.buildDirectory.file(RULES_FILE))
        }
        val androidComponents = extensions.getByType(ApplicationAndroidComponentsExtension::class.java)
        // In `finalizeDsl`, so the copy sees the release configuration the app's own build script sets.
        androidComponents.finalizeDsl { android ->
            android.buildTypes.create(BUILD_TYPE) { buildType ->
                buildType.initWith(android.buildTypes.getByName(RELEASE))
                buildType.isMinifyEnabled = true
                buildType.signingConfig = android.signingConfigs.findByName(DEBUG)
                buildType.matchingFallbacks += RELEASE
            }
        }
        val variants = mutableListOf<String>()
        androidComponents.onVariants(androidComponents.selector().withBuildType(BUILD_TYPE)) { variant ->
            variant.proguardFiles.add(rules.flatMap { task -> task.output })
            variants += variant.name
            if (variants.size == 1) {
                weedkillerTasks.forEach { task -> variant.connect(task) }
            } else {
                weedkillerTasks.forEach { provider ->
                    provider.configure { task ->
                        task.problem.set("Product flavors are not supported yet: found ${variants.joinToString()}.")
                    }
                }
            }
        }
    }

    private fun <T : WeedkillerTask> ApplicationVariant.connect(provider: TaskProvider<T>) {
        // The partitioned mapping, because the readable one costs a full Compose mapping merge to produce.
        val mapping = artifacts.get(SingleArtifact.OBFUSCATION_MAPPING_PARTITION_FILE)
        provider.configure { task -> task.mapping.set(mapping) }
        artifacts.forScope(ScopedArtifacts.Scope.ALL)
            .use(provider)
            .toGet(ScopedArtifact.CLASSES, WeedkillerTask::classJars, WeedkillerTask::classDirectories)
    }
}
