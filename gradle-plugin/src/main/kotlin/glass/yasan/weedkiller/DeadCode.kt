package glass.yasan.weedkiller

/** A class that is dead in bytecode but does not fail the check, and why. */
internal data class SparedClass(
    val name: String,
    val reason: String,
)

/** What R8 removed of the project's own code, without what compilers and code generators wrote. */
internal class DeadCode(
    val classes: List<String>,
    val unjudgeable: List<SparedClass>,
    val exempt: List<SparedClass>,
    val members: List<String>,
) {
    fun report(): String = buildString {
        classes.forEach { name -> appendLine("CLASS $name") }
        unjudgeable.forEach { (name, reason) -> appendLine("BLIND $name # $reason") }
        exempt.forEach { (name, reason) -> appendLine("EXEMPT $name # $reason") }
        members.forEach { member -> appendLine("MEMBER $member") }
    }

    fun summary(): String = "${classes.size.counted("dead class", "dead classes")}, " +
        "${unjudgeable.size} that R8 cannot judge, ${exempt.size} exempt and " +
        members.size.counted("dead member", "dead members")

    companion object {
        /**
         * A nested name that is not capitalised belongs to an anonymous class, a lambda, a coroutine or an inline
         * function. Those, like `$DefaultImpls`, are part of a member, so they are left to that member's line.
         */
        private val anonymousClass = Regex("""[$](?![A-Z])|[$]DefaultImpls$""")
        private val generatedClass = Regex(
            """[$][$]serializer|ComposableSingletons[$]|[$]WhenMappings$|\.BuildConfig$|\.R$|\.R[$]""" +
                """|_Impl($|[$])|[$][$]ExternalSynthetic""",
        )
        private val generatedMember = Regex("""[$]default\b|[$]lambda""")

        fun find(
            usage: Usage,
            packages: PackageFilter,
            classes: CompiledClasses,
            sources: SourceFiles,
        ): DeadCode {
            fun isOwn(name: String): Boolean = name in packages &&
                generatedClass !in name &&
                anonymousClass !in name &&
                classes[name]?.let { compiled -> sources.isGenerated(name, compiled) } != true

            val dead = mutableListOf<String>()
            val unjudgeable = mutableListOf<SparedClass>()
            val exempt = mutableListOf<SparedClass>()
            usage.classes.filter(::isOwn).forEach { name ->
                val exemptReason = classes.exemptReason(name)
                val unjudgeableReason = classes.unjudgeableReason(name)
                when {
                    exemptReason != null -> exempt += SparedClass(name, exemptReason)
                    unjudgeableReason != null -> unjudgeable += SparedClass(name, unjudgeableReason)
                    else -> dead += name
                }
            }
            val members = usage.members
                .filter { member ->
                    isOwn(member.className) &&
                        generatedMember !in member.signature &&
                        classes.exemptReason(member.className) == null &&
                        !classes.isExempt(member)
                }
                .map { member -> "${member.className} # ${member.signature}" }
                .sorted()
            return DeadCode(dead, unjudgeable, exempt, members)
        }
    }
}

internal fun Int.counted(
    one: String,
    many: String,
): String = "$this ${if (this == 1) one else many}"
