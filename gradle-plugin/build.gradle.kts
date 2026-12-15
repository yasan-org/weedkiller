import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.detekt)
    alias(libs.plugins.jetbrains.kotlin.jvm)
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
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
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
