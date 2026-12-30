# Stack

## Used

| Tool | Why |
|---|---|
| Kotlin/JVM | Library sources are under `src/main/kotlin`; tests run on the JVM. The code uses `java.time` and `kotlin.random`. |
| Gradle (Kotlin DSL) | Commands in the repository use `./gradlew test` and `./gradlew build`; the wrapper pins the distribution in `gradle/wrapper/gradle-wrapper.properties`. |
| JUnit 5 | Tests under `src/test/kotlin` use `org.junit.jupiter.api.Test` and assertions; no property-based tests are present in the current test sources. |
| ktlint (Spotless) | The `ktlint_official` layout is applied and checked by Spotless. |
| Kotlin compiler + detekt | Compiler warnings as errors; detekt's default rules plus KDoc on the public API, any finding fails. |
| Kover | Line coverage report of the library; no coverage threshold is declared in the test sources. |
| Semgrep CE + OSV-Scanner | The factory's own rules; OSV advisories over the locked library dependencies and the whole lockfile. |
| gitleaks | Secret scanning locally and in CI. |
| GitHub Actions + Dependabot | Thin CI wrapper over the local gates; weekly dependency updates. |

## Discarded

| Tool | Why not |
|---|---|
| Maven | Gradle is the build the Kotlin tooling (compiler plugin, Kover, detekt) is made for. |
| Kotest | The current test sources use JUnit 5 Jupiter only. |
| Dokka | KDoc presence is enforced by detekt; a rendered site is not needed for a small library. |
| Explicit API mode | Visibility and return types everywhere add friction; KDoc on public declarations is required instead. |
| Shell scripts for gates | Not portable to Windows; the gates are a Java program in `scripts/Check.java`. |
