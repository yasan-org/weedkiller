package glass.yasan.weedkiller

import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

/** The project's own compiled classes, by name, and what the [exemptAnnotations] on them keep. */
internal class CompiledClasses(
    private val bytes: Map<String, ByteArray>,
    private val exemptAnnotations: Set<String>,
) {
    private val parsed = mutableMapOf<String, CompiledClass?>()

    operator fun get(name: String): CompiledClass? = parsed.getOrPut(name) { bytes[name]?.let(CompiledClass::parse) }

    fun unjudgeableReason(name: String): String? {
        val outer = if (name.endsWith(COMPANION_SUFFIX)) get(name.removeSuffix(COMPANION_SUFFIX)) else null
        return get(name)?.unjudgeableReason(outer)
    }

    /**
     * Why the class is kept on purpose: an exempt annotation on it or on a class it is nested in, or, for a
     * file's top-level declarations, on every one of them. Null when it is not.
     */
    fun exemptReason(name: String): String? {
        val enclosing = name.indices.filter { index -> name[index] == '$' }.map { index -> name.take(index) }
        val onClass = (enclosing + name).firstNotNullOfOrNull { candidate ->
            get(candidate)?.annotations?.intersect(exemptAnnotations)?.minOrNull()
        }
        return onClass?.let(::label) ?: exemptFileReason(name)
    }

    private fun exemptFileReason(name: String): String? {
        val file = get(name)?.takeIf(CompiledClass::isFileFacade) ?: return null
        val annotations = file.declaredMembers().map { member -> exemptAnnotationsOf(file, member) }
        return if (annotations.isEmpty() || annotations.any { found -> found.isEmpty() }) {
            null
        } else {
            "every member " + annotations.flatten().map(::label).toSortedSet().joinToString("/")
        }
    }

    /** Whether the member of a kept class, as usage.txt writes it, carries an exempt annotation. */
    fun isExempt(member: Usage.Member): Boolean {
        val owner = get(member.className) ?: return false
        val method = methodName.find(member.signature)
        val candidates = if (method != null) owner.methods else owner.fields
        val name = method?.groupValues?.get(1) ?: member.signature.substringAfterLast(' ')
        return candidates.any { candidate ->
            candidate.name == name && exemptAnnotationsOf(owner, candidate).isNotEmpty()
        }
    }

    private fun exemptAnnotationsOf(
        owner: CompiledClass,
        member: CompiledClass.Member,
    ): Set<String> = owner.annotationsOf(member).intersect(exemptAnnotations)

    private fun label(annotation: String) = "@" + annotation.substringAfterLast('.')

    companion object {
        private const val CLASS_EXTENSION = ".class"
        private const val COMPANION_SUFFIX = "\$Companion"
        private val methodName = Regex("""(?U)([\w$-]+)\(""")

        /** Reads the classes the [filter] holds from class directories and jars. */
        fun read(
            locations: List<File>,
            filter: PackageFilter,
            exemptAnnotations: Set<String>,
        ): CompiledClasses {
            val bytes = mutableMapOf<String, ByteArray>()
            locations.filter(File::exists).forEach { location ->
                val found = if (location.isDirectory) readDirectory(location, filter) else readJar(location, filter)
                found.forEach { (name, content) -> bytes.putIfAbsent(name, content) }
            }
            return CompiledClasses(bytes, exemptAnnotations)
        }

        private fun readDirectory(
            directory: File,
            filter: PackageFilter,
        ): Map<String, ByteArray> = directory.walk()
            .filter { file -> file.isFile && isWanted(file.relativeTo(directory).invariantSeparatorsPath, filter) }
            .associate { file -> className(file.relativeTo(directory).invariantSeparatorsPath) to file.readBytes() }

        private fun readJar(
            file: File,
            filter: PackageFilter,
        ): Map<String, ByteArray> = ZipFile(file).use { jar ->
            jar.entries().asSequence()
                .filter { entry -> isWanted(entry.name, filter) }
                .associate { entry -> className(entry.name) to jar.getInputStream(entry).use(InputStream::readBytes) }
        }

        private fun isWanted(
            path: String,
            filter: PackageFilter,
        ): Boolean = path.endsWith(CLASS_EXTENSION) && className(path) in filter

        private fun className(path: String): String = path.removeSuffix(CLASS_EXTENSION).replace('/', '.')
    }
}
