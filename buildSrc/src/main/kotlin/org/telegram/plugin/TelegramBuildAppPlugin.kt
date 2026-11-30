package com.yas.messenger.plugin

import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.api.variant.ApplicationVariant
import com.android.build.gradle.internal.res.LinkApplicationAndroidResourcesTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.register
import com.yas.messenger.tasks.YasGenerateStringResourceIdsAssetTask
import com.yas.messenger.tasks.YasGenerateLottieMetadataAssetFileTask
import com.yas.messenger.tasks.YasStringsTask

class YasBuildAppPlugin : Plugin<Project> {

    override fun apply(project: Project) {

        val yasModule = project.project(":YasMessenger")

        val androidComponents =
            project.extensions.findByType(AndroidComponentsExtension::class.java)
                ?: error(
                    "Apply com.android.application/library before com.yas.messenger.build-app-plugin"
                )

        androidComponents.onVariants { variant ->

            val suffix = variant.name.replaceFirstChar { it.uppercase() }

            val task = project.tasks.register<YasStringsTask>(
                "generate${suffix}YasStrings"
            ) {

                stringsXml.from(
                    yasModule.fileTree("src/main/res/values") {
                        include("strings.xml")
                    },
                    project.fileTree("src/main/res/values") {
                        include("strings.xml")
                    }
                )

                localizationFiles.from(
                    yasModule.fileTree("src/main/res") {
                        include("values-*/strings.xml")
                    },
                    project.fileTree("src/main/res") {
                        include("values-*/strings.xml")
                    }
                )

                stringsOutputDir.set(
                    project.layout.buildDirectory.dir(
                        "generated/yasStrings/${variant.name}/res"
                    )
                )

                assetsOutputDir.set(
                    project.layout.buildDirectory.dir(
                        "generated/yasStrings/${variant.name}/assets"
                    )
                )

                stableIdsFile.set(
                    project.layout.buildDirectory.file(
                        "generated/yasStrings/${variant.name}/stable-ids.txt"
                    )
                )

                resourcePackageName.set(
                    (variant as ApplicationVariant).applicationId
                )
            }

            variant.sources.res?.addGeneratedSourceDirectory(
                task,
                YasStringsTask::stringsOutputDir
            )

            variant.sources.assets?.addGeneratedSourceDirectory(
                task,
                YasStringsTask::assetsOutputDir
            )

            (variant as ApplicationVariant).androidResources.aaptAdditionalParameters.addAll(
                task.flatMap { yasStringsTask ->
                    yasStringsTask.stableIdsFile.map { stableIdsFile ->
                        listOf(
                            "--stable-ids",
                            stableIdsFile.asFile.absolutePath
                        )
                    }
                }
            )

            project.tasks
                .withType(LinkApplicationAndroidResourcesTask::class.java)
                .configureEach {

                    if (name == "process${suffix}Resources") {
                        dependsOn(task)

                        doFirst {
                            println("=== $path ===")
                            println("AAPT additional parameters:")

                            aaptAdditionalParameters.get().forEach {
                                println("  $it")
                            }
                        }
                    }
                }
        }

        androidComponents.onVariants { variant ->

            val suffix = variant.name.replaceFirstChar { it.uppercase() }

            val task =
                project.tasks.register<YasGenerateStringResourceIdsAssetTask>(
                    "generate${suffix}YasStringResourceIdsAsset"
                ) {

                    runtimeSymbolList.set(
                        variant.artifacts.get(SingleArtifact.RUNTIME_SYMBOL_LIST)
                    )

                    outputDir.set(
                        project.layout.buildDirectory.dir(
                            "generated/yasStringResourceIds/${variant.name}/assets"
                        )
                    )
                }

            variant.sources.assets?.addGeneratedSourceDirectory(
                task,
                YasGenerateStringResourceIdsAssetTask::outputDir
            )
        }

        androidComponents.onVariants { variant ->

            val suffix = variant.name.replaceFirstChar { it.uppercase() }

            val lottieTask =
                project.tasks.register<YasGenerateLottieMetadataAssetFileTask>(
                    "generate${suffix}YasLottieMeta"
                ) {

                    runtimeSymbolList.set(
                        variant.artifacts.get(SingleArtifact.RUNTIME_SYMBOL_LIST)
                    )

                    rawResourceDirs.from(
                        yasModule.fileTree("src/main/res") {
                            include("raw*/*.json")
                        },
                        project.fileTree("src/main/res") {
                            include("raw*/*.json")
                        }
                    )
                }

            variant.sources.assets?.addGeneratedSourceDirectory(
                lottieTask,
                YasGenerateLottieMetadataAssetFileTask::outputDir
            )
        }
    }
}