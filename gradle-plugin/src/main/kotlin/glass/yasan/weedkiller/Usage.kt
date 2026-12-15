package glass.yasan.weedkiller

/** R8's usage.txt: the classes it removed, and the members it removed from the classes it kept. */
internal class Usage(
    val classes: Set<String>,
    val members: List<Member>,
) {
    data class Member(
        val className: String,
        val signature: String,
    )

    companion object {
        fun parse(text: String): Usage {
            val classes = sortedSetOf<String>()
            val members = mutableListOf<Member>()
            var keptClass: String? = null
            val lines = text.lineSequence().filterNot { line -> line.isBlank() || line.trimStart().startsWith("#") }
            lines.forEach { line ->
                val name = line.trim()
                if (line.first().isWhitespace()) {
                    keptClass?.let { owner -> members += Member(owner, name) }
                } else {
                    keptClass = name.removeSuffix(":").takeIf { name.endsWith(":") }
                    if (keptClass == null) classes += name
                }
            }
            return Usage(classes, members)
        }
    }
}
