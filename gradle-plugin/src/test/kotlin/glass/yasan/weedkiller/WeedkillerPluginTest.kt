package glass.yasan.weedkiller

import org.gradle.testkit.runner.GradleRunner
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Runs the plugin on a small Android app with a library module. */
class WeedkillerPluginTest {
    private companion object {
        private const val CHECK = ":app:weedkillerCheck"
        private const val ENABLED = "-Pglass.yasan.weedkiller=true"
        private const val UPDATE = ":app:weedkillerBaseline"
    }

    // Canonical, because macOS reaches its temporary directory through a link.
    private val project: File = createTempDirectory("weedkiller-sample").toFile().canonicalFile
    private val baseline = project.resolve("app/weedkiller-baseline.txt")
    private val android = System.getProperty("glass.yasan.weedkiller.compileSdk").split('.').let { (major, minor) ->
        "compileSdk { version = release($major) { minorApiLevel = $minor } }; defaultConfig { minSdk = 26 }"
    }

    init {
        write(
            "settings.gradle.kts",
            """
            pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
            dependencyResolutionManagement { repositories { google(); mavenCentral() } }
            include(":app", ":lib")
            """.trimIndent(),
        )
        write("gradle.properties", "org.gradle.configuration-cache=true\norg.gradle.jvmargs=-Xmx1g")
        write(
            "app/build.gradle.kts",
            """
            plugins {
                id("com.android.application")
                id("glass.yasan.weedkiller")
            }
            android { namespace = "com.example.app"; $android }
            weedkiller {
                packages.add("com.example")
                exemptAnnotations.add("com.example.lib.Keep")
            }
            dependencies { implementation(project(":lib")) }
            """.trimIndent(),
        )
        write(
            "lib/build.gradle.kts",
            """
            plugins { id("com.android.library") }
            android { namespace = "com.example.lib"; $android }
            """.trimIndent(),
        )
        write(
            "app/src/main/AndroidManifest.xml",
            """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <application><activity android:name=".Main" android:exported="false" /></application>
            </manifest>
            """.trimIndent(),
        )
        write(
            "app/src/main/kotlin/Main.kt",
            """
            package com.example.app
            class Main : android.app.Activity() { val id = com.example.lib.Used().id() }
            """.trimIndent(),
        )
        write(
            "lib/src/main/kotlin/Lib.kt",
            """
            package com.example.lib
            annotation class Keep
            class Used { fun id() = hashCode() }
            @Keep class Kept { fun id() = hashCode() }
            """.trimIndent(),
        )
    }

    @AfterTest
    fun deleteProject() {
        project.deleteRecursively()
    }

    @Test
    fun givenNoDeadClass_whenCheckedTwice_thenItPassesAndReusesConfigurationCache() {
        // given
        val first = run(CHECK, ENABLED).build()

        // when
        val second = run(CHECK, ENABLED).build()

        // then
        assertContains(first.output, "No new dead code.")
        assertContains(second.output, "Reusing configuration cache.")
        assertContains(report("report.txt"), "EXEMPT com.example.lib.Kept # @Keep")
    }

    @Test
    fun givenDeadClassInLibrary_whenChecked_thenItFailsAtItsDeclarationUntilBaselined() {
        // given
        val source = write(
            "lib/src/main/kotlin/Old.kt",
            "package com.example.lib\n\nclass Old { fun id() = hashCode() }",
        )

        // when
        val failed = run(CHECK, ENABLED).buildAndFail()
        val updated = run(UPDATE, ENABLED).build()
        val passed = run(CHECK, ENABLED).build()

        // then
        assertContains(failed.output, "  - com.example.lib.Old ($source:3)")
        assertContains(updated.output, "Wrote 1 dead class")
        assertEquals("com.example.lib.Old\n", baseline.readText())
        assertContains(passed.output, "No new dead code.")
    }

    @Test
    fun givenOutdatedBaselineEntry_whenChecked_thenItFailsUntilUpdated() {
        // given
        baseline.writeText("com.example.lib.Gone\n")

        // when
        val failed = run(CHECK, ENABLED).buildAndFail()
        run(UPDATE, ENABLED).build()

        // then
        assertContains(failed.output, "  - com.example.lib.Gone ($baseline:1)")
        assertContains(failed.output, "./gradlew $ENABLED $UPDATE")
        assertContains(report("findings.json"), "com.example.lib.Gone")
        assertFalse(baseline.exists())
    }

    @Test
    fun givenProjectIsolation_whenChecked_thenItPasses() {
        // given
        val arguments = arrayOf(CHECK, ENABLED, "-Dorg.gradle.unsafe.isolated-projects=true")

        // when
        val result = run(*arguments).build()

        // then
        assertContains(result.output, "No new dead code.")
    }

    @Test
    fun givenNoProperty_whenRun_thenThereIsNoVariantAndTheTaskSaysWhatToAdd() {
        // given
        val tasks = run(":app:tasks", "--all").build()

        // when
        val failed = run(CHECK).buildAndFail()

        // then
        assertFalse("Weedkiller" in tasks.output)
        assertContains(failed.output, "Run weedkillerCheck with $ENABLED")
    }

    @Test
    fun givenProductFlavors_whenChecked_thenItSaysTheyAreUnsupported() {
        // given
        project.resolve("app/build.gradle.kts").appendText(
            "\nandroid { flavorDimensions += \"a\"; productFlavors { create(\"x\"); create(\"y\") } }\n",
        )

        // when
        val failed = run(CHECK, ENABLED).buildAndFail()

        // then
        assertContains(failed.output, "Product flavors are not supported yet: found xWeedkiller, yWeedkiller.")
    }

    private fun run(vararg arguments: String): GradleRunner = GradleRunner.create()
        .withProjectDir(project)
        .withTestKitDir(File(System.getProperty("glass.yasan.weedkiller.gradleUserHome")))
        .withPluginClasspath()
        .withArguments(*arguments, "--stacktrace")

    private fun report(name: String): String = project.resolve("app/build/reports/weedkiller/$name").readText()

    private fun write(
        path: String,
        text: String,
    ): File = project.resolve(path).apply {
        parentFile.mkdirs()
        writeText(text)
    }
}
