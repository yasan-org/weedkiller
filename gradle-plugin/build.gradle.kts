import com.vanniktech.maven.publish.DeploymentValidation
import org.gradle.plugins.signing.Sign
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.detekt)
    alias(libs.plugins.jetbrains.dokka)
    alias(libs.plugins.jetbrains.kotlin.jvm)
    alias(libs.plugins.vanniktech.maven.publish)
    `java-gradle-plugin`
    id("com.autonomousapps.dependency-analysis")
}

// The Android Gradle plugin the sample app of the functional tests applies. It has to share a class loader
// with this plugin, as it does in a real build.
val sampleAppClasspath = configurations.create("sampleAppClasspath") {
    isCanBeConsumed = false
}

dependencies {
    // `compileOnly`: the app brings its own Android Gradle plugin.
    compileOnly(libs.android.gradle.api)
    implementation(libs.ow2.asm)
    implementation(libs.ow2.asm.tree)

    testImplementation(kotlin("test"))

    sampleAppClasspath(libs.android.gradle.plugin)
}

kotlin {
    explicitApi()
    compilerOptions {
        jvmTarget.set(JvmTarget.fromTarget(libs.versions.jvm.target.library.get()))
    }
}

java {
    sourceCompatibility = JavaVersion.toVersion(libs.versions.jvm.target.library.get())
    targetCompatibility = JavaVersion.toVersion(libs.versions.jvm.target.library.get())
}

tasks.pluginUnderTestMetadata {
    pluginClasspath.from(sampleAppClasspath)
}

tasks.test {
    systemProperty("glass.yasan.weedkiller.compileSdk", libs.versions.android.sdk.compile.get())
    // The sample app's builds reuse the downloads of this one.
    systemProperty("glass.yasan.weedkiller.gradleUserHome", gradle.gradleUserHomeDir.path)
}

gradlePlugin {
    plugins {
        register("weedkiller") {
            id = "glass.yasan.weedkiller"
            implementationClass = "glass.yasan.weedkiller.WeedkillerPlugin"
        }
    }
}

mavenPublishing {
    publishToMavenCentral(
        automaticRelease = true,
        validateDeployment = DeploymentValidation.NONE,
    )

    signAllPublications()

    pom {
        name.set("Weedkiller")
        description.set("A Gradle plugin that fails an Android app's build when R8 finds code nothing reaches.")
        inceptionYear.set("2026")
        url.set("https://github.com/yasan-org/weedkiller/")
        licenses {
            license {
                name.set("The Apache License, Version 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                distribution.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
            }
        }
        developers {
            developer {
                id.set("yasanglass")
                name.set("Yasan Glass")
                url.set("https://github.com/yasanglass/")
            }
        }
        scm {
            url.set("https://github.com/yasan-org/weedkiller/")
            connection.set("scm:git:git://github.com/yasan-org/weedkiller.git")
            developerConnection.set("scm:git:ssh://git@github.com/yasan-org/weedkiller.git")
        }
    }
}

publishing {
    repositories.maven {
        name = "GitHubPackages"
        url = uri("https://maven.pkg.github.com/yasan-org/weedkiller")
        credentials(PasswordCredentials::class)
    }
}

tasks.withType<Sign>().configureEach {
    isEnabled = gradle.startParameter.taskNames.none { it.contains("MavenLocal") }
}

tasks.withType<Jar>().configureEach {
    from(rootProject.file("LICENSE")) {
        into("META-INF")
    }
}
