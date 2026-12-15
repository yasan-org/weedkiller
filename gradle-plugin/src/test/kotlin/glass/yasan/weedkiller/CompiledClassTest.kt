package glass.yasan.weedkiller

import org.objectweb.asm.Opcodes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CompiledClassTest {
    private companion object {
        private const val CONSTANTS_ONLY = "constants only"
        private const val INTERFACE = Opcodes.ACC_PUBLIC or Opcodes.ACC_INTERFACE or Opcodes.ACC_ABSTRACT
    }

    @Test
    fun givenObjectWithOnlyConstants_whenJudged_thenR8CannotJudgeIt() {
        // given
        val fields = listOf(field("INSTANCE"), field("TAG", constant = 1), field("\$stable"))
        val methods = listOf(method("<init>"), method("<clinit>"))

        // when
        val reason = reason(classFile(fields = fields, methods = methods))

        // then
        assertEquals(CONSTANTS_ONLY, reason)
    }

    @Test
    fun givenMethodOrPlainFieldBesideConstants_whenJudged_thenR8CanJudgeIt() {
        // given
        val withMethod = classFile(fields = listOf(field("TAG", constant = 1)), methods = listOf(method("draw")))
        val withField = classFile(fields = listOf(field("TAG", constant = 1), field("SIZE")))

        // when
        val reasons = listOf(reason(withMethod), reason(withField))

        // then
        assertEquals(listOf(null, null), reasons)
    }

    @Test
    fun givenObjectWithoutConstants_whenJudged_thenR8CanJudgeIt() {
        // given
        val emptyObject = classFile(fields = listOf(field("INSTANCE")), methods = listOf(method("<init>")))

        // when
        val reason = reason(emptyObject)

        // then
        assertNull(reason)
    }

    @Test
    fun givenCompanionWithConstantsInOuterClass_whenJudged_thenR8CannotJudgeIt() {
        // given
        val companion = classFile(methods = listOf(method("<init>")))
        val outer = classFile(fields = listOf(field("EXTRA", constant = 2), field("Companion")))
        val plainOuter = classFile(fields = listOf(field("Companion")))

        // when
        val reasons = listOf(reason(companion, outer), reason(companion, plainOuter))

        // then
        assertEquals(listOf(CONSTANTS_ONLY, null), reasons)
    }

    @Test
    fun givenAnnotationsAndInterfaces_whenJudged_thenOnlyInterfaceWithMembersIsJudgeable() {
        // given
        val annotation = classFile(INTERFACE or Opcodes.ACC_ANNOTATION)
        val marker = classFile(INTERFACE)
        val api = classFile(INTERFACE, methods = listOf(method("run")))

        // when
        val reasons = listOf(annotation, marker, api).map { bytes -> reason(bytes) }

        // then
        assertEquals(listOf("annotation", "interface without members", null), reasons)
    }

    @Test
    fun givenFileWithoutMembers_whenJudged_thenR8CannotJudgeIt() {
        // given
        val facade = classFile(isFileFacade = true)
        val plain = classFile()

        // when
        val reasons = listOf(reason(facade), reason(plain))

        // then
        assertEquals(listOf("file facade without members", null), reasons)
    }

    private fun reason(
        bytes: ByteArray,
        outer: ByteArray? = null,
    ): String? = CompiledClass.parse(bytes).unjudgeableReason(outer?.let(CompiledClass::parse))
}
