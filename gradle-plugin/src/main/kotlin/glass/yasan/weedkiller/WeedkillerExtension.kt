package glass.yasan.weedkiller

import org.gradle.api.provider.SetProperty

/** The `weedkiller { }` block of an Android application. */
public interface WeedkillerExtension {
    /** The packages of the project's own code, subpackages included. Nothing outside them is reported. */
    public val packages: SetProperty<String>

    /**
     * Fully qualified names of the annotations that mark code kept on purpose, which R8 cannot see being used.
     * They need binary or runtime retention. Compose's `@Preview` always counts as one.
     */
    public val exemptAnnotations: SetProperty<String>
}
