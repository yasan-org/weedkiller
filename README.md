<p align="center">
  <a href="https://github.com/yasan-org/weedkiller/actions/workflows/jvm.yml"><img alt="JVM" src="https://github.com/yasan-org/weedkiller/actions/workflows/jvm.yml/badge.svg"/></a>
  <a href="https://central.sonatype.com/artifact/glass.yasan.weedkiller/gradle-plugin"><img alt="version" src="https://img.shields.io/maven-central/v/glass.yasan.weedkiller/gradle-plugin?label=version"/></a>
  <a href="https://github.com/yasan-org/weedkiller/blob/main/LICENSE"><img alt="License" src="https://img.shields.io/github/license/yasan-org/weedkiller"/></a>
  <a href="https://kotlinlang.org"><img alt="Kotlin" src="https://img.shields.io/badge/dynamic/toml?url=https://raw.githubusercontent.com/yasan-org/weedkiller/main/gradle/libs.versions.toml&amp;query=$.versions.jetbrains-kotlin&amp;label=Kotlin&amp;color=purple"/></a>
</p>

# Weedkiller

A Gradle plugin that finds dead code in Android apps, using R8.

## Quick start

**1. Apply the plugin** to your app module, from [Maven Central](https://central.sonatype.com/namespace/glass.yasan.weedkiller):

```kotlin
plugins {
    id("glass.yasan.weedkiller") version "<version>"
}
```

**2. Set your own packages.** Subpackages are included, and nothing outside them is reported:

```kotlin
weedkiller {
    packages.add("com.example.app")
}
```

**3. Run the check:**

```bash
./gradlew -Pglass.yasan.weedkiller=true :app:weedkillerCheck
```

The property is required. It adds the `weedkiller` build type the check runs on, which normal builds don't have.

## What it catches

| Code | Result |
| --- | --- |
| Classes nothing reaches | Fails the check |
| Baseline entries that are no longer dead | Fails the check |
| Functions and properties nothing reaches | Listed in the report only |

Dead members don't fail the check because Kotlin inlines constants and inline functions, so they always look unused.

It skips:

- Generated code
- Code marked with `@Preview` or another [exempt annotation](#exempt-annotations)
- Classes R8 can't judge, such as annotations and classes that hold only constants

## Reports

- **Console:** each dead class, with its file and line
- **Full report:** `app/build/reports/weedkiller/report.txt`
- **GitHub Actions:** annotations and a job summary

## Exempt annotations

Use these to keep code that R8 can't see being used:

```kotlin
weedkiller {
    exemptAnnotations.add("com.example.app.ui.PreviewWithTest")
}
```

## Baseline

If your app already has dead code, accept what is there now and fail only on new findings:

```bash
./gradlew -Pglass.yasan.weedkiller=true :app:weedkillerBaseline
```

This writes `app/weedkiller-baseline.txt`. Running it again rewrites the file with everything that is dead at that point, including new dead classes, so run the check first.

## Limitations

- Only Android application modules are supported.
- Product flavors are not supported yet.
