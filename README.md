<p align="center">
  <a href="https://github.com/yasan-org/weedkiller/actions/workflows/jvm.yml"><img alt="JVM" src="https://github.com/yasan-org/weedkiller/actions/workflows/jvm.yml/badge.svg"/></a>
  <a href="https://central.sonatype.com/artifact/glass.yasan.weedkiller/gradle-plugin"><img alt="version" src="https://img.shields.io/maven-central/v/glass.yasan.weedkiller/gradle-plugin?label=version"/></a>
  <a href="https://github.com/yasan-org/weedkiller/blob/main/LICENSE"><img alt="License" src="https://img.shields.io/github/license/yasan-org/weedkiller"/></a>
  <a href="https://kotlinlang.org"><img alt="Kotlin" src="https://img.shields.io/badge/dynamic/toml?url=https://raw.githubusercontent.com/yasan-org/weedkiller/main/gradle/libs.versions.toml&amp;query=$.versions.jetbrains-kotlin&amp;label=Kotlin&amp;color=purple"/></a>
</p>

A Gradle plugin that finds dead code in Android apps.

## Installation

Published on [Maven Central](https://central.sonatype.com/namespace/glass.yasan.weedkiller):

```kotlin
plugins {
    id("glass.yasan.weedkiller") version "<version>"
}
```

## Usage

Apply it to your app module and tell it which packages are yours with [`WeedkillerExtension`](https://github.com/yasan-org/weedkiller/blob/main/gradle-plugin/src/main/kotlin/glass/yasan/weedkiller/WeedkillerExtension.kt):

```kotlin
weedkiller {
    packages.add("com.example.app")
}
```

Then run the check:

```bash
./gradlew -Pglass.yasan.weedkiller=true :app:weedkillerCheck
```

The property adds a `weedkiller` build type, a copy of `release` with R8's optimization and obfuscation turned off, so R8's `usage.txt` lists everything nothing reaches under its source names. Normal builds don't have it.

Any dead class in your packages fails the check, pointing at the file and line it is declared on. Dead members are only listed in the report, since inlined constants and functions always look unused. The full report is written to `app/build/reports/weedkiller/report.txt`, and on GitHub Actions the findings are also shown as annotations and in the job summary.

Code that R8 can't see being used, such as previews, can be marked with an exempt annotation. `@Preview` is always exempt:

```kotlin
weedkiller {
    packages.add("com.example.app")
    exemptAnnotations.add("com.example.app.ui.PreviewWithTest")
}
```

Only Android application modules are supported for now, without product flavors.

## Baseline

For an app that already has dead code, write a baseline of what it finds now:

```bash
./gradlew -Pglass.yasan.weedkiller=true :app:weedkillerBaseline
```

The baseline is kept in `app/weedkiller-baseline.txt` and can only shrink: the check also fails on entries that are no longer dead, and running `weedkillerBaseline` again removes them.
