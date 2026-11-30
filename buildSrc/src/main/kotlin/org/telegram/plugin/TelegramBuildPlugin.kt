package com.yas.messenger.plugin

import com.android.build.api.variant.AndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.register
import com.yas.messenger.tasks.localization.YasGenerateLocalizationUtilsJavaTask

class YasBuildPlugin : Plugin<Project> {

    override fun apply(project: Project) {

        val androidComponents =
            project.extensions.findByType(AndroidComponentsExtension::class.java)
                ?: error(
                    "Apply com.android.application/library before com.yas.messenger.build-plugin"
                )

        androidComponents.onVariants { variant ->

            val suffix = variant.name.replaceFirstChar { it.uppercase() }

            val task =
                project.tasks.register<YasGenerateLocalizationUtilsJavaTask>(
                    "generate${suffix}YasLocalizationUtilsJava"
                ) {

                    localizationFiles.from(
                        project.fileTree("src/main/res") {
                            include("values-*/strings.xml")
                        }
                    )

                    javaOutputDir.set(
                        project.layout.buildDirectory.dir(
                            "generated/yasLocalizationUtilsJava/${variant.name}"
                        )
                    )
                }

            variant.sources.java?.addGeneratedSourceDirectory(
                task,
                YasGenerateLocalizationUtilsJavaTask::javaOutputDir
            )
        }
    }
}