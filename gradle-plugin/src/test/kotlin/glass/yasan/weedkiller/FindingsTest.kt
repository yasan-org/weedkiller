package glass.yasan.weedkiller

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FindingsTest {
    private companion object {
        private const val ANNOTATION_LIMIT = 10
        private const val DEAD = "com.example.Old"
        private const val GONE = "com.example.Gone"
        private const val UPDATE = "./gradlew weedkillerBaseline"
    }

    private val workspace: File = createTempDirectory("weedkiller").toFile()
    private val baseline = workspace.resolve("app/weedkiller-baseline.txt").apply { parentFile.mkdirs() }

    @AfterTest
    fun deleteWorkspace() {
        workspace.deleteRecursively()
    }

    @Test
    fun givenBaselinedClass_whenCompared_thenNothingIsFound() {
        // given
        baseline.writeText("# Kept for now\n$DEAD\n\n")

        // when
        val findings = compare(DEAD)

        // then
        assertTrue(findings.isEmpty())
        assertEquals("### Dead code\n\nNo new dead code.\n", gitHub(findings).summary())
    }

    @Test
    fun givenNewAndOutdatedClasses_whenCompared_thenEachIsReportedAtItsLine() {
        // given
        baseline.writeText("# Kept for now\n$GONE\n")

        // when
        val findings = compare(DEAD)

        // then
        assertEquals(listOf(DEAD to 7, GONE to 2), findings.all.map { it.className to it.location.line })
        assertContains(findings.message(UPDATE), "1 class nothing reaches:\n  - $DEAD (")
        assertContains(findings.message(UPDATE), "1 baseline entry no longer dead:\n  - $GONE (")
        assertContains(findings.message(UPDATE), UPDATE)
        assertContains(findings.json(), "\"line\": 7")
        assertEquals(
            listOf(
                "::error file=src/Old.kt,line=7,title=Dead code%3A Old::Nothing reaches $DEAD: delete it.",
                "::error file=app/weedkiller-baseline.txt,line=2,title=Dead code%3A Gone::" +
                    "$GONE is no longer dead: remove it from the baseline.",
            ),
            gitHub(findings).annotations(),
        )
        assertContains(gitHub(findings).summary(), "| New dead class | `$DEAD` | `src/Old.kt:7` |")
    }

    @Test
    fun givenMoreFindingsThanGitHubShows_whenAnnotated_thenLastOneCountsTheRest() {
        // given
        val dead = List(ANNOTATION_LIMIT + 1) { index -> "com.example.Old$index" }

        // when
        val annotations = gitHub(compare(*dead.toTypedArray())).annotations()

        // then
        assertEquals(ANNOTATION_LIMIT, annotations.size)
        assertContains(annotations.last(), "2 more dead code findings")
    }

    @Test
    fun givenNoDeadClass_whenBaselineIsWritten_thenItIsDeleted() {
        // given
        Baseline(baseline).write(listOf(DEAD))
        val written = baseline.readText()

        // when
        Baseline(baseline).write(emptyList())

        // then
        assertEquals("$DEAD\n", written)
        assertFalse(baseline.exists())
    }

    private fun compare(vararg dead: String): Findings =
        Findings.compare(dead.toList(), Baseline(baseline)) { SourceLocation(workspace.resolve("src/Old.kt"), 7) }

    private fun gitHub(findings: Findings): GitHubReport = GitHubReport(findings, workspace, UPDATE)
}
