package glass.yasan.weedkiller

import org.objectweb.asm.ClassReader
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AnnotationNode
import org.objectweb.asm.tree.ClassNode

/** The parts of a class file the check reads. */
internal class CompiledClass(
    val access: Int,
    val sourceFile: String?,
    val annotations: Set<String>,
    val fields: List<Member>,
    val methods: List<Member>,
    val isFileFacade: Boolean,
) {
    data class Member(
        val access: Int,
        val name: String,
        val annotations: Set<String>,
        val isConstant: Boolean,
    )

    val hasConstants: Boolean = fields.any(Member::isConstant)

    fun has(flag: Int): Boolean = access and flag != 0

    /**
     * Why R8 cannot judge this class from bytecode, or null when it can.
     *
     * kotlinc inlines every constant, so nothing references a class that holds only those; an annotation and an
     * interface without members only appear where erasure removes them. A companion counts the constants kotlinc
     * moves to its [outer] class. An object without any constant is referenced like any other class.
     */
    fun unjudgeableReason(outer: CompiledClass?): String? = when {
        has(Opcodes.ACC_ANNOTATION) -> "annotation"
        has(Opcodes.ACC_INTERFACE) -> "interface without members".takeIf { fields.isEmpty() && methods.isEmpty() }
        has(Opcodes.ACC_ENUM) || !holdsOnlyConstants() -> null
        hasConstants || outer?.hasConstants == true -> "constants only"
        isFileFacade && fields.isEmpty() && methods.isEmpty() -> "file facade without members"
        else -> null
    }

    private fun holdsOnlyConstants(): Boolean = methods.all { method -> method.name in initializers } &&
        fields.all { field ->
            field.access and STATIC_FINAL == STATIC_FINAL && (field.isConstant || field.name in holderFields)
        }

    /** The members the source declares, without what the compiler adds. */
    fun declaredMembers(): List<Member> = (methods + fields).filterNot { member ->
        member.access and Opcodes.ACC_SYNTHETIC != 0 || '$' in member.name || member.name in initializers
    }

    /**
     * The annotations on a member, and for an accessor those on its backing field: an annotation on a property
     * lands on the field, never on the getter or setter.
     */
    fun annotationsOf(member: Member): Set<String> {
        if (member !in methods) return member.annotations
        val backingFields = backingFieldNames(member.name)
        return member.annotations + fields.filter { field -> field.name in backingFields }.flatMap(Member::annotations)
    }

    companion object {
        private const val FILE_FACADE_KIND = 2
        private const val KOTLIN_METADATA = "Lkotlin/Metadata;"
        private const val KOTLIN_METADATA_KIND = "k"
        private const val STATIC_FINAL = Opcodes.ACC_STATIC or Opcodes.ACC_FINAL

        /**
         * The singleton of an object or companion (an interface's companion keeps `$$INSTANCE`), the companion
         * field, and the Compose compiler's stability flag.
         */
        private val holderFields = setOf("INSTANCE", "\$\$INSTANCE", "Companion", "\$stable")
        private val initializers = setOf("<init>", "<clinit>")

        fun parse(bytes: ByteArray): CompiledClass {
            val node = ClassNode().also { node -> ClassReader(bytes).accept(node, ClassReader.SKIP_CODE) }
            return CompiledClass(
                access = node.access,
                sourceFile = node.sourceFile,
                annotations = names(node.visibleAnnotations, node.invisibleAnnotations),
                fields = node.fields.map { field ->
                    Member(
                        access = field.access,
                        name = field.name,
                        annotations = names(field.visibleAnnotations, field.invisibleAnnotations),
                        isConstant = field.value != null,
                    )
                },
                methods = node.methods.map { method ->
                    Member(
                        access = method.access,
                        name = method.name,
                        annotations = names(method.visibleAnnotations, method.invisibleAnnotations),
                        isConstant = false,
                    )
                },
                isFileFacade = node.metadataKind() == FILE_FACADE_KIND,
            )
        }

        private fun names(vararg annotations: List<AnnotationNode>?): Set<String> = annotations
            .flatMap { nodes -> nodes.orEmpty() }
            .map { node -> node.desc.removePrefix("L").removeSuffix(";").replace('/', '.') }
            .toSet()

        /** The kind in `kotlin.Metadata`, which names a file's top-level declarations whatever the class is called. */
        private fun ClassNode.metadataKind(): Any? = visibleAnnotations.orEmpty()
            .firstOrNull { annotation -> annotation.desc == KOTLIN_METADATA }
            ?.values
            .orEmpty()
            .zipWithNext()
            .firstOrNull { (name, _) -> name == KOTLIN_METADATA_KIND }
            ?.second

        /** `foo` for `getFoo` and `setFoo`, and `isFoo` for `isFoo` and `setFoo`. */
        private fun backingFieldNames(method: String): Set<String> {
            fun property(prefix: String) = method.removePrefix(prefix)
                .takeIf { rest -> method.startsWith(prefix) && rest.firstOrNull()?.isUpperCase() == true }

            return setOfNotNull(
                (property("get") ?: property("set"))?.replaceFirstChar(Char::lowercaseChar),
                property("set")?.let { rest -> "is$rest" },
                property("is")?.let { method },
            )
        }
    }
}
