package glass.yasan.weedkiller

/** Tells the project's own classes from everything else in the app. */
internal class PackageFilter(
    packages: Set<String>,
) {
    private val prefixes = packages.map { name -> "$name." }

    operator fun contains(className: String): Boolean = prefixes.any(className::startsWith)
}
