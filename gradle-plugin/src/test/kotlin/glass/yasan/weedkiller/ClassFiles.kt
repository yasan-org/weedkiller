package glass.yasan.weedkiller

import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AnnotationNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldNode
import org.objectweb.asm.tree.MethodNode

internal const val CONSTANT = Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC or Opcodes.ACC_FINAL
internal const val IGNORE = "com.example.IgnoreDeadCode"
internal const val PREVIEW = "androidx.compose.ui.tooling.preview.Preview"

internal fun field(
    name: String,
    access: Int = CONSTANT,
    constant: Int? = null,
    annotation: String? = null,
): FieldNode = FieldNode(access, name, "I", null, constant).apply {
    invisibleAnnotations = annotationNodes(annotation)
}

internal fun method(
    name: String,
    access: Int = Opcodes.ACC_PUBLIC or Opcodes.ACC_ABSTRACT,
    annotation: String? = null,
): MethodNode = MethodNode(access, name, "()V", null, null).apply {
    invisibleAnnotations = annotationNodes(annotation)
}

/** A class file as kotlinc would write it, with a `kotlin.Metadata` annotation. */
internal fun classFile(
    access: Int = Opcodes.ACC_PUBLIC or Opcodes.ACC_FINAL,
    fields: List<FieldNode> = emptyList(),
    methods: List<MethodNode> = emptyList(),
    sourceFile: String? = null,
    annotation: String? = null,
    isFileFacade: Boolean = false,
): ByteArray {
    val node = ClassNode().apply {
        version = Opcodes.V17
        this.access = access
        name = "com/example/Fixture"
        superName = "java/lang/Object"
        this.sourceFile = sourceFile
        this.fields = fields
        this.methods = methods
        visibleAnnotations = listOf(
            AnnotationNode("Lkotlin/Metadata;").apply {
                values = listOf("mv", listOf(2, 5, 0), "k", if (isFileFacade) 2 else 1)
            },
        )
        invisibleAnnotations = annotationNodes(annotation)
    }
    return ClassWriter(0).also(node::accept).toByteArray()
}

private fun annotationNodes(name: String?): List<AnnotationNode>? =
    name?.let { listOf(AnnotationNode("L${it.replace('.', '/')};")) }
