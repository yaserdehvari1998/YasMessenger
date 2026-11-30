
package com.yas.messenger

import org.gradle.api.Plugin
import org.gradle.api.Project
import java.io.File

class YasTestGeneratorPlugin : Plugin<Project> {

    override fun apply(project: Project) {

        val generateSchemeTask = project.tasks.register(
            "generateYasScheme",
            GenerateSchemeTask::class.java
        ) {
            tlSourcesDir = File(
                project.rootDir,
                "YasMessenger/src/main/java/com/yas/messenger/protocol"
            )

            tlSourcesDirectDir = File(
                project.rootDir,
                "YasMessengerStandalone/src/main/java/com/yas/messenger/protocol"
            )

            resourcesDir = project.file("yas-protocol-schema")
            outputDir = project.file("src/androidTest/kotlin")
        }

        project.afterEvaluate {
            project.tasks.matching {
                it.name.contains("preBuild", ignoreCase = true)
            }.configureEach {
                println("Connecting Yas scheme generation before: ${this.name}")
                dependsOn(generateSchemeTask)
            }
        }
    }
}
