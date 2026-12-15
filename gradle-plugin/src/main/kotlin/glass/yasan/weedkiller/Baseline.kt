package glass.yasan.weedkiller

import java.io.File

/** The dead classes tolerated for now: one class name a line, `#` starting a comment line. */
internal class Baseline(
    val file: File,
) {
    /** The line of each entry. */
    val lines: Map<String, Int> by lazy {
        if (!file.exists()) {
            emptyMap()
        } else {
            file.readLines()
                .mapIndexed { index, line -> line.trim() to index + 1 }
                .filterNot { (entry, _) -> entry.isEmpty() || entry.startsWith("#") }
                .toMap()
        }
    }

    fun write(classes: List<String>) {
        if (classes.isEmpty()) {
            file.delete()
        } else {
            file.writeText(classes.joinToString(separator = "\n", postfix = "\n"))
        }
    }
}
