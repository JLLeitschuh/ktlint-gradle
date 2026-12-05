package org.jlleitschuh.gradle.ktlint

import org.assertj.core.api.Assertions.assertThat
import org.gradle.util.GradleVersion
import org.jlleitschuh.gradle.ktlint.testdsl.CommonTest
import org.jlleitschuh.gradle.ktlint.testdsl.GradleTestVersions
import org.jlleitschuh.gradle.ktlint.testdsl.build
import org.jlleitschuh.gradle.ktlint.testdsl.project
import org.junit.jupiter.api.DisplayName

@GradleTestVersions
class EnforceSupportedKotlinVersionTest : AbstractPluginTest() {

    // a kotlin version that exists and is higher than the one ktlint 1.8.0 was built against (2.2.21) to simulate a BOM forcing a newer version
    private val simulatedBomForcedKotlinVersion = "2.4.20"

    @DisplayName("Should force the known Kotlin compiler version when enforceSupportedKotlinVersion is enabled")
    @CommonTest
    fun forcesKnownKotlinVersionWhenEnabled(
        gradleVersion: GradleVersion
    ) {
        project(gradleVersion) {
            //language=Groovy
            buildGradle.appendText(
                """

                ktlint.version = "1.8.0"
                ktlint.enforceSupportedKotlinVersion = true

                dependencies {
                    constraints {
                        add("ktlint", "org.jetbrains.kotlin:kotlin-stdlib:$simulatedBomForcedKotlinVersion")
                    }
                }

                ${printKtlintKotlinStdlibVersionTask()}
                """.trimIndent()
            )

            build("printKtlintKotlinStdlibVersion") {
                assertThat(output).contains("KOTLIN_STDLIB_VERSION=2.2.21")
            }
        }
    }

    @DisplayName("Should not override a forced version when enforceSupportedKotlinVersion is disabled")
    @CommonTest
    fun doesNotOverrideForcedVersionWhenDisabled(
        gradleVersion: GradleVersion
    ) {
        project(gradleVersion) {
            //language=Groovy
            buildGradle.appendText(
                """

                ktlint.version = "1.8.0"
                // enforceSupportedKotlinVersion left at its default (false)

                dependencies {
                    constraints {
                        add("ktlint", "org.jetbrains.kotlin:kotlin-stdlib:$simulatedBomForcedKotlinVersion")
                    }
                }

                ${printKtlintKotlinStdlibVersionTask()}
                """.trimIndent()
            )

            build("printKtlintKotlinStdlibVersion") {
                assertThat(output).contains("KOTLIN_STDLIB_VERSION=$simulatedBomForcedKotlinVersion")
            }
        }
    }

    private fun printKtlintKotlinStdlibVersionTask(): String =
        //language=Groovy
        """
        tasks.register("printKtlintKotlinStdlibVersion") {
            doLast {
                def stdlib = configurations.ktlint.incoming.resolutionResult.allComponents.find {
                    it.moduleVersion?.name == "kotlin-stdlib"
                }
                println("KOTLIN_STDLIB_VERSION=" + stdlib.moduleVersion.version)
            }
        }
        """.trimIndent()
}
