package glass.yasan.weedkiller

import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.FieldNode
import org.objectweb.asm.tree.MethodNode
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class DeadCodeTest {
    private companion object {
        private const val PACKAGE = "com.example.clock"
        private const val KOTLIN_FILE = "Clock.kt"
    }

    private val directory: File = createTempDirectory("weedkiller").toFile()
    private val compiled = mutableMapOf<String, ByteArray>()

    @AfterTest
    fun deleteDirectory() {
        directory.deleteRecursively()
    }

    @Test
    fun givenUsage_whenAnalysed_thenOnlyOwnHandwrittenClassesAreDead() {
        // given
        val usage = """
            # compiler: R8
            $PACKAGE.OldPicker
            $PACKAGE.OldPicker${'$'}Companion
            $PACKAGE.Repository${'$'}DefaultImpls
            $PACKAGE.Repository${'$'}observe${'$'}1
            $PACKAGE.Settings${'$'}${'$'}serializer
            $PACKAGE.ComposableSingletons${'$'}MainKt
            $PACKAGE.Database_Impl
            $PACKAGE.Database_Impl${'$'}1
            $PACKAGE.Mode${'$'}WhenMappings
            $PACKAGE.BuildConfig
            $PACKAGE.R
            $PACKAGE.R${'$'}string
            $PACKAGE.Main${'$'}${'$'}ExternalSyntheticLambda0
            ${PACKAGE}extra.Other
            com.library.Unused
        """.trimIndent()

        // when
        val found = analyse(usage)

        // then
        assertEquals(listOf("$PACKAGE.OldPicker", "$PACKAGE.OldPicker\$Companion"), found.classes)
    }

    @Test
    fun givenMembersOfKeptClasses_whenAnalysed_thenCompilerGeneratedOnesAreLeftOut() {
        // given
        val usage = """
            $PACKAGE.ClockKt:
                public static final void unused()
                public static synthetic void Clock${'$'}default(int,int)
                private static final kotlin.Unit Clock${'$'}lambda${'$'}0(int)
            $PACKAGE.Repository${'$'}DefaultImpls:
                public static void observe()
            com.library.Kept:
                public void unused()
        """.trimIndent()

        // when
        val found = analyse(usage)

        // then
        assertEquals(listOf("$PACKAGE.ClockKt # public static final void unused()"), found.members)
        assertEquals(emptyList(), found.classes)
    }

    @Test
    fun givenExemptAnnotationOnClass_whenAnalysed_thenItCoversNestedClassesAndMembers() {
        // given
        compile("State", classFile(annotation = IGNORE))
        compile("State\$Item", classFile(methods = listOf(method("label"))))

        // when
        val found = analyse(
            """
            $PACKAGE.State${'$'}Item
            $PACKAGE.State:
                public void unused()
            """.trimIndent(),
        )

        // then
        assertEquals(listOf(SparedClass("$PACKAGE.State\$Item", "@IgnoreDeadCode")), found.exempt)
        assertEquals(emptyList(), found.classes + found.members)
    }

    @Test
    fun givenFileOfTopLevelDeclarations_whenAnalysed_thenItIsExemptOnlyWhenEveryMemberIs() {
        // given
        val preview = method("ClockPreview", annotation = PREVIEW)
        val lambda = method("ClockPreview\$lambda\$0", access = Opcodes.ACC_STATIC or Opcodes.ACC_SYNTHETIC)
        val items = field("items", annotation = IGNORE)
        val getter = method("getItems")
        compile("PreviewsKt", classFile(listOf(items), listOf(preview, lambda, getter), isFileFacade = true))
        compile("MixedKt", classFile(methods = listOf(preview, method("helper")), isFileFacade = true))
        compile("LooksLikeKt", classFile(methods = listOf(preview)))

        // when
        val found = analyse("$PACKAGE.PreviewsKt\n$PACKAGE.MixedKt\n$PACKAGE.LooksLikeKt")

        // then
        assertEquals(
            listOf(SparedClass("$PACKAGE.PreviewsKt", "every member @IgnoreDeadCode/@Preview")),
            found.exempt,
        )
        assertEquals(listOf("$PACKAGE.LooksLikeKt", "$PACKAGE.MixedKt"), found.classes)
    }

    @Test
    fun givenExemptMembers_whenAnalysed_thenMangledNamesAndAccessorsMatch() {
        // given
        val fields = listOf(field("isDark", annotation = IGNORE), field("size", annotation = IGNORE))
        val methods = listOf(
            method("space-jSaE0eg", annotation = IGNORE),
            method("isDark"),
            method("setDark"),
            method("live"),
        )
        compile("ClockKt", classFile(fields, methods, isFileFacade = true))

        // when
        val found = analyse(
            """
            $PACKAGE.ClockKt:
                private static final void space-jSaE0eg(long)
                public static final boolean isDark()
                public static final void setDark(boolean)
                private static final int size
                public static final void live()
            """.trimIndent(),
        )

        // then
        assertEquals(listOf("$PACKAGE.ClockKt # public static final void live()"), found.members)
    }

    @Test
    fun givenClassWithoutHandwrittenSource_whenAnalysed_thenItIsGenerated() {
        // given
        source("module/src/main/kotlin/$KOTLIN_FILE")
        source("module/build/generated/Res.kt")
        compile("Clock", classFile(sourceFile = KOTLIN_FILE))
        compile("Res", classFile(sourceFile = "Res.kt"))

        // when
        val found = analyse("$PACKAGE.Clock\n$PACKAGE.Res\n$PACKAGE.Res:\n    void read()")

        // then
        assertEquals(listOf("$PACKAGE.Clock"), found.classes)
        assertEquals(emptyList(), found.members)
    }

    @Test
    fun givenEveryKind_whenReported_thenEachLineNamesItsKind() {
        // given
        compile("Keys", classFile(listOf(field("TAG", constant = 1))))
        compile("State", classFile(annotation = IGNORE))

        // when
        val found = analyse("$PACKAGE.Keys\n$PACKAGE.Old\n$PACKAGE.State\n$PACKAGE.Kept:\n    void unused()")

        // then
        assertEquals(
            """
            CLASS $PACKAGE.Old
            BLIND $PACKAGE.Keys # constants only
            EXEMPT $PACKAGE.State # @IgnoreDeadCode
            MEMBER $PACKAGE.Kept # void unused()

            """.trimIndent(),
            found.report(),
        )
    }

    private fun classFile(
        fields: List<FieldNode>,
        methods: List<MethodNode> = emptyList(),
        isFileFacade: Boolean = false,
    ): ByteArray = classFile(
        access = Opcodes.ACC_PUBLIC or Opcodes.ACC_FINAL,
        fields = fields,
        methods = methods,
        isFileFacade = isFileFacade,
    )

    private fun compile(
        name: String,
        bytes: ByteArray,
    ) {
        compiled["$PACKAGE.$name"] = bytes
    }

    private fun source(path: String) {
        directory.resolve(path).apply { parentFile.mkdirs() }.writeText("package $PACKAGE\n")
    }

    private fun analyse(usage: String): DeadCode = DeadCode.find(
        usage = Usage.parse(usage),
        packages = PackageFilter(setOf(PACKAGE)),
        classes = CompiledClasses(compiled, setOf(IGNORE, PREVIEW)),
        sources = SourceFiles.index(roots = setOf(directory), outputDirectories = emptySet()),
    )
}
