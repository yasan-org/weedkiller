import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.DetektExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

plugins {
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.jetbrains.dokka) apply false
    alias(libs.plugins.jetbrains.kotlin.jvm) apply false
    alias(libs.plugins.vanniktech.maven.publish) apply false
    alias(libs.plugins.autonomousapps.dependency.analysis)
}

dependencyAnalysis {
    issues {
        all {
            onAny {
                severity("fail")
            }
            // A module may use what its declared dependencies bring in without declaring it again.
            onUsedTransitiveDependencies {
                severity("ignore")
            }
        }
    }
    reporting {
        printBuildHealth(true)
    }
}

subprojects {
    group = "glass.yasan.weedkiller"
    version = "0.1.0"

    tasks.withType<KotlinCompilationTask<*>>().configureEach {
        compilerOptions.allWarningsAsErrors.set(true)
    }

    pluginManager.withPlugin("dev.detekt") {
        extensions.configure<DetektExtension> {
            buildUponDefaultConfig.set(true)
            config.setFrom(rootProject.layout.projectDirectory.file("config/detekt/detekt.yml"))
        }
        dependencies {
            "detektPlugins"("dev.detekt:detekt-rules-ktlint-wrapper:${libs.versions.detekt.get()}")
            "detektPlugins"(libs.compose.rules.detekt)
            "detektPlugins"(libs.yasan.detekt.rules.compose)
            "detektPlugins"(libs.yasan.detekt.rules.core)
        }
        tasks.register<Detekt>("detektFix") {
            group = "verification"
            description = "Applies detekt autocorrection across every source set of this project."
            autoCorrect.set(true)
            setSource(layout.projectDirectory.dir("src"))
        }
    }
}
