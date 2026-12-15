package glass.yasan.weedkiller

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SourceFilesTest {
    private companion object {
        private const val LINE_OF_ITEM_IN_A = 5
        private const val LINE_OF_B = 9
        private const val LINE_OF_ITEM_IN_B = 11
        private const val LINE_OF_COMPANION_IN_B = 12
        private val nestedSource = """
            package p

            /** Replaces the old class Item. */
            class A {
                class Item
                companion object
            }

            class B {
                // class Item was here
                class Item
                companion object {
                    const val X = 1
                }
            }
        """.trimIndent().lines()
    }

    private val directory: File = createTempDirectory("weedkiller").toFile()

    @AfterTest
    fun deleteDirectory() {
        directory.deleteRecursively()
    }

    @Test
    fun givenNestedDeclarations_whenLocated_thenLineFollowsNestingAndSkipsComments() {
        // given
        val names = listOf("A.Item", "B.Item", "B.Companion", "B.Missing", "NestedKt")

        // when
        val lines = names.map { name -> SourceFiles.declarationLine(nestedSource, name.split('.')) }

        // then
        assertEquals(
            listOf(LINE_OF_ITEM_IN_A, LINE_OF_ITEM_IN_B, LINE_OF_COMPANION_IN_B, LINE_OF_B, null),
            lines,
        )
    }

    @Test
    fun givenSameFileNameInSeveralPlaces_whenLocated_thenPackageAndDeclarationDecide() {
        // given
        source("lib/src/androidMain/kotlin/Clock.kt", "package a\n\nfun now() = 1\n")
        val expected = source("lib/src/commonMain/kotlin/Clock.kt", "package a\n\nclass Clock\n")
        source("other/src/main/kotlin/b/Clock.kt", "package b\n\nclass Clock\n")

        // when
        val location = index().locate("a.Clock", clock())

        // then
        assertEquals(SourceLocation(expected, 3), location)
    }

    @Test
    fun givenOutputDirectories_whenIndexed_thenTheirSourcesAreGenerated() {
        // given
        source("lib/build/generated/Clock.kt", "package a")
        source("app/out/generated/Clock.kt", "package b")
        source("lib/src/main/kotlin/c/build/Clock.kt", "package c.build")
        val output = outputDirectories(
            modules = listOf(directory, directory.resolve("app")),
            artifacts = listOf(directory.resolve("app/out/intermediates/classes"), File("/elsewhere/library.jar")),
        )

        // when
        val sources = index(output)
        val generated = listOf("a.Clock", "b.Clock", "c.build.Clock").filter { name ->
            sources.isGenerated(
                name,
                clock(),
            )
        }

        // then
        assertEquals(setOf(directory.resolve("app/out")), output)
        assertEquals(listOf("a.Clock", "b.Clock"), generated)
    }

    private fun clock(): CompiledClass = CompiledClass.parse(classFile(sourceFile = "Clock.kt"))

    private fun index(outputDirectories: Set<File> = emptySet()): SourceFiles =
        SourceFiles.index(setOf(directory), outputDirectories)

    private fun source(
        path: String,
        text: String,
    ): File = directory.resolve(path).apply {
        parentFile.mkdirs()
        writeText(text)
    }
}
