package glass.yasan.weedkiller

import java.io.File
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

internal data class SourceLocation(
    val file: File,
    val line: Int,
)

/** The source files people wrote, by file name. */
internal class SourceFiles(
    private val byName: Map<String, List<File>>,
) {
    private val packages = mutableMapOf<File, String>()

    /**
     * Whether a code generator wrote the class: its class file names a source file, and no such file is among
     * the sources.
     */
    fun isGenerated(
        name: String,
        compiled: CompiledClass,
    ): Boolean = compiled.sourceFile != null && find(name, compiled).isEmpty()

    /**
     * Where the class is declared, line 1 for a file's top-level declarations. Null when its source is not found.
     */
    fun locate(
        name: String,
        compiled: CompiledClass,
    ): SourceLocation? {
        val files = find(name, compiled)
        val nesting = name.substringAfterLast('.').split('$')
        return files.firstNotNullOfOrNull { file ->
            declarationLine(file.readLines(), nesting)?.let { line -> SourceLocation(file, line) }
        } ?: files.firstOrNull()?.let { file -> SourceLocation(file, 1) }
    }

    private fun find(
        name: String,
        compiled: CompiledClass,
    ): List<File> {
        val packageName = name.substringBeforeLast('.', missingDelimiterValue = "")
        return byName[compiled.sourceFile].orEmpty().filter { file -> packageOf(file) == packageName }
    }

    private fun packageOf(file: File): String = packages.getOrPut(file) {
        file.useLines { lines ->
            val declaration = lines.firstNotNullOfOrNull { line -> packageDeclaration.find(line) }
            declaration?.run { groupValues[1].replace("`", "") }.orEmpty()
        }
    }

    companion object {
        private const val BUILD_DIRECTORY = "build"
        private const val SOURCE_DIRECTORY = "src"
        private val commentStarts = listOf("//", "/*", "*")
        private val extensions = setOf("kt", "java")
        private val packageDeclaration = Regex("""^\s*package\s+([\w.`]+)""")

        /** Every source file below the [roots], outside build output and hidden directories. */
        fun index(
            roots: Set<File>,
            outputDirectories: Set<File>,
        ): SourceFiles {
            val found = linkedSetOf<File>()
            roots.forEach { root ->
                Files.walkFileTree(
                    root.toPath(),
                    object : SimpleFileVisitor<Path>() {
                        override fun preVisitDirectory(
                            dir: Path,
                            attrs: BasicFileAttributes,
                        ): FileVisitResult {
                            val directory = dir.toFile()
                            val isSkipped = directory != root &&
                                (directory in outputDirectories || isOutput(directory.relativeTo(root)))
                            return if (isSkipped) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE
                        }

                        override fun visitFile(
                            file: Path,
                            attrs: BasicFileAttributes,
                        ): FileVisitResult {
                            file.toFile().takeIf { source -> source.extension in extensions }?.let(found::add)
                            return FileVisitResult.CONTINUE
                        }
                    },
                )
            }
            return SourceFiles(found.sorted().groupBy(File::getName))
        }

        private fun isOutput(directory: File): Boolean {
            // Below `src`, `build` is a package like any other.
            val isInSources = SOURCE_DIRECTORY in directory.invariantSeparatorsPath.split('/')
            return directory.name.startsWith(".") || (directory.name == BUILD_DIRECTORY && !isInSources)
        }

        /**
         * The line that declares the innermost of the [nesting] names, each looked for after the one around it,
         * or of the deepest one found. Null when there is none.
         */
        fun declarationLine(
            lines: List<String>,
            nesting: List<String>,
        ): Int? {
            var found = 0
            nesting.forEach { name ->
                val declaration = when (name) {
                    "Companion" -> Regex("""\bcompanion\s+object\b""")
                    else -> Regex("""\b(class|object|interface)\s+`?${Regex.escape(name)}\b""")
                }
                (found until lines.size)
                    .firstOrNull { index ->
                        commentStarts.none(lines[index].trimStart()::startsWith) && declaration in lines[index]
                    }
                    ?.let { index -> found = index + 1 }
            }
            return found.takeIf { line -> line > 0 }
        }
    }
}

/**
 * The output directories of the [modules], read off where their class files are, for a module that moved its
 * output out of `build`.
 */
internal fun outputDirectories(
    modules: List<File>,
    artifacts: List<File>,
): Set<File> = artifacts
    .mapNotNull { artifact ->
        modules.filter { module -> artifact != module && artifact.startsWith(module) }
            .maxByOrNull { module -> module.path.length }
            ?.let { module -> module.resolve(artifact.relativeTo(module).invariantSeparatorsPath.substringBefore('/')) }
    }
    .toSet()
