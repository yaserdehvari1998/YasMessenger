
package com.yas.messenger

import com.squareup.kotlinpoet.AnnotationSpec
import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.FileSpec
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.KModifier
import com.squareup.kotlinpoet.TypeSpec
import org.gradle.api.DefaultTask
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import com.yas.messenger.protocol.YasSchemeAllLayersParser
import com.yas.messenger.protocol.YasSchemeCodeGen
import com.yas.messenger.protocol.YasSchemeValidator
import com.yas.messenger.protocol.models.YasRulesHolder
import com.yas.messenger.protocol.models.YasObjectWithLayer
import com.yas.messenger.protocol.schema.YasSchemaJsonParser
import com.yas.messenger.protocol.schema.YasSchemaParamType
import com.yas.messenger.protocol.parser.YasCodeParser
import com.yas.messenger.protocol.parser.YasProtocolClass
import java.io.File

abstract class GenerateSchemeTask : DefaultTask() {

    companion object {
        const val LAYER = 233
    }

    @get:InputDirectory
    var tlSourcesDir: File = File("")

    @get:InputDirectory
    var tlSourcesDirectDir: File = File("")

    @get:InputDirectory
    var resourcesDir: File = File("")

    @get:OutputDirectory
    var outputDir: File = File("")

    @TaskAction
    fun generate() {
        println("Yas protocol generation started")
        println("sourceDir: $tlSourcesDir")
        println("resourcesDir: $resourcesDir")
        println("outputDir: $outputDir")

        outputDir.mkdirs()

        val schemaDirectory = File(tlSourcesDir, "schema/")
        val protocolFile = File(tlSourcesDir, "YasRPC.java")
        val jobsFile = File(tlSourcesDirectDir, "Yas_jobs.java")

        val files = schemaDirectory.walkTopDown()
            .filter { it.isFile && it.extension == "java" }
            .toMutableList()
            .apply {
                add(protocolFile)
                add(jobsFile)
            }

        val protocolClasses = YasCodeParser.parse(files)
        val schemaFull = YasSchemaJsonParser.parse(resourcesDir, LAYER)

        schemaFull.applyRules(YasRulesHolder.rules)

        val undefinedClasses = protocolClasses.groupedByConstructorAll
            .filterKeys { it !in schemaFull.magicsAll }
            .values.flatten()

        File(outputDir, "unlinked_classes.txt")
            .writeText(
                undefinedClasses.map { it.toString() }
                    .sorted()
                    .joinToString("\n")
            )

        val classesByUniqueIds = protocolClasses.groupedByConstructorUnique
        val schema = YasSchemeAllLayersParser.parseAllLayers(resourcesDir)

        val dependencies = YasRulesHolder.rules.databaseTypes

        val legacyConstructorKeys = schema.schemes.map { scheme ->
            val types = dependencies
                .mapNotNull { scheme.dependenciesTransitive[it] }
                .flatten()
                .toSet() + dependencies

            scheme.scheme.constructors2
                .filter { it.key.name.type in types }
                .map { it.key }
        }.flatten().toSet()

        val legacyPaths = schema.schemes.map { scheme ->
            val paths = dependencies.map {
                YasSchemeValidator.findShortestPaths(
                    scheme.dependenciesDirect,
                    it
                )
            }

            paths.map { it.entries }
                .flatten()
                .toSet()
                .map { it.key to it.value }
                .groupBy { it.first }
                .mapValues { entry ->
                    entry.value.map { it.second }.toSet().toList()
                }
        }

        val requiredLegacyConstructors = schema.constructorsLegacy2
            .filter { it.tl.key in legacyConstructorKeys }
            .toSet()

        val defaultConstructors =
            schema.constructorsActual2.toSet() + requiredLegacyConstructors

        val defaultConstructorKeys =
            defaultConstructors.map { it.tl.key }.toSet()

        val encryptedConstructors = schema.encryptedConstructors
            .filter { it.tl.key !in defaultConstructorKeys }

        val allConstructors = defaultConstructors + encryptedConstructors
        val allMethods = (schema.methodsActual2 + schema.methodsLegacy2).toSet()

        val constructorTypesMap =
            allConstructors.groupBy { it.tl.key.name.type }

        val schemaIds = allConstructors.map { it.tl.key.constructorId } +
            allMethods.map { it.tl.key.constructorId }

        val uniqueSchemaIds = schemaIds
            .groupingBy { it }
            .eachCount()
            .filterValues { it == 1 }
            .keys

        val constructorsByUniqueIds = allConstructors
            .filter { it.tl.key.constructorId in uniqueSchemaIds }
            .associateBy { it.tl.key.constructorId }

        val methodsByUniqueIds = allMethods
            .filter { it.tl.key.constructorId in uniqueSchemaIds }
            .associateBy { it.tl.key.constructorId }

        val linkedObjects =
            mutableSetOf<Pair<YasObjectWithLayer, YasProtocolClass>>()

        linkObjectsByUniqueId(
            classesByUniqueIds,
            constructorsByUniqueIds,
            linkedObjects
        )

        val linkedConstructors = linkedObjects.toSet()

        linkObjectsByUniqueId(
            classesByUniqueIds,
            methodsByUniqueIds,
            linkedObjects
        )

        val linkedTypes =
            mutableSetOf<Pair<String, YasProtocolClass>>()

        linkTypesBySinglePredicate(
            classesByUniqueIds,
            constructorTypesMap,
            linkedTypes
        )

        linkTypesByLinkedObjects(
            protocolClasses.classes,
            linkedConstructors,
            linkedTypes
        )

        val typesForGeneration = allConstructors
            .map { it.tl.key.name.type }
            .toSet() + schema.encryptedConstructors
            .map { it.tl.key.name.type }

        val bareConstructors = (allConstructors + allMethods)
            .flatMap { it.tl.params.list }
            .mapNotNull { getBareConstructor(it.type) }
            .toSet()

        for (type in typesForGeneration) {
            if (type == "Vector t") continue

            generateSchemeClassForType(
                type,
                constructorTypesMap[type] ?: emptyList(),
                encryptedConstructors.toList(),
                bareConstructors
            )
        }

        generateSchemeTestClassForType(
            allConstructors.toList(),
            encryptedConstructors.toList(),
            linkedTypes,
            legacyPaths
        )
    }

    private fun generateSchemeClassForType(
        type: String,
        constructors: List<YasObjectWithLayer>,
        encrypted: List<YasObjectWithLayer>,
        bareConstructors: Set<String>
    ) {
        val packageName = "com.yas.messenger.protocol.model.generated"

        val currentTypes = constructors
            .groupBy { it.tl.key.name.type }
            .filter { it.value.any { constructor ->
                constructor.layerLast == LAYER
            } }
            .keys

        val className = "YasGen_" + type.replace('.', '_')

        val classBuilder = TypeSpec.classBuilder(className)
            .addModifiers(KModifier.SEALED)
            .addSuperinterface(
                ClassName(
                    "com.yas.messenger.protocol.model",
                    "YasObject"
                )
            )

        for (constructor in constructors) {
            var needSuper = true

            if (
                constructor.layerLast != LAYER &&
                constructor !in encrypted &&
                constructor.tl.key.name.type in currentTypes
            ) {
                needSuper = false
            }

            if (!YasRulesHolder.rules.filterConstructor(
                    constructor.tl.key.name
                )
            ) continue

            classBuilder.addType(
                YasSchemeCodeGen.generateDataClass(
                    constructor,
                    if (needSuper) {
                        ClassName(packageName, className)
                    } else {
                        null
                    },
                    constructor.tl.key.name.predicate in bareConstructors
                )
            )
        }

        FileSpec.builder(packageName, className)
            .addImport(
                "com.yas.messenger.protocol.model",
                "YasObject",
                "YasVector"
            )
            .addType(classBuilder.build())
            .build()
            .writeTo(outputDir)
    }

    private fun generateSchemeTestClassForType(
        constructors: List<YasObjectWithLayer>,
        encrypted: List<YasObjectWithLayer>,
        linkedTypes: Set<Pair<String, YasProtocolClass>>,
        comments: List<Map<String, List<List<String>>>>
    ) {
        val packageName = "com.yas.messenger.protocol.test.generated"

        val runWithAnnotation = AnnotationSpec.builder(
            ClassName("org.junit.runner", "RunWith")
        )
            .addMember(
                "%T::class",
                ClassName("org.junit.experimental.runners", "Enclosed")
            )
            .build()

        val allTestsBuilder = TypeSpec.classBuilder("YasTest_All")
            .addAnnotation(runWithAnnotation)

        val actualTestsBuilder = TypeSpec.classBuilder("YasTest_Actual")
            .superclass(
                ClassName(
                    "com.yas.messenger.protocol.test",
                    "BaseSchemeTest"
                )
            )

        val legacyTestsBuilder = TypeSpec.classBuilder("YasTest_Legacy")
            .superclass(
                ClassName(
                    "com.yas.messenger.protocol.test",
                    "BaseSchemeTest"
                )
            )

        val encryptedTestsBuilder =
            TypeSpec.classBuilder("YasTest_Encrypted")
                .superclass(
                    ClassName(
                        "com.yas.messenger.protocol.test",
                        "BaseSchemeTest"
                    )
                )

        val linkedTypesByName = linkedTypes
            .groupBy { it.first }
            .mapValues { it.value.map { entry -> entry.second } }

        val sortedConstructors = constructors.sortedWith(
            compareByDescending<YasObjectWithLayer> { it.layerLast }
                .thenBy { it.tl.key.name.type }
                .thenBy { it.tl.key.name.predicate }
        )

        var testIndex = 0

        for (constructor in sortedConstructors) {
            if (!YasRulesHolder.rules.filterConstructor(
                    constructor.tl.key.name
                )
            ) continue

            val isEncrypted = constructor in encrypted
            val isLegacy = constructor.layerLast < LAYER
            val type = constructor.tl.key.name.type.replace('.', '_')

            val functionName =
                "test_${(testIndex++).toString().padStart(6, '0')}_${type}_${constructor.codegenDataClassName}"

            val lines = linkedTypesByName[constructor.tl.key.name.type]
                ?.map { clazz ->
                    val fullClassName = clazz.packageName + "." + clazz.fullName

                    "test_YasDeserialize(com.yas.messenger.protocol.model.generated.YasGen_${type}.${constructor.codegenDataClassName}::class, " +
                        "${fullClassName}::YasDeserialize, " +
                        "${if (isLegacy && !isEncrypted) constructor.layerLast.toString() else "null"})"
                }
                ?: listOf(
                    "assumeTrue(\"Test skipped: unresolved protocol link\", false)"
                )

            val code = buildString {
                lines.forEach { appendLine(it) }
            }

            val builder = when {
                isEncrypted -> encryptedTestsBuilder
                isLegacy -> legacyTestsBuilder
                else -> actualTestsBuilder
            }

            val function = FunSpec.builder(functionName)
                .addAnnotation(ClassName("org.junit", "Test"))
                .addModifiers(KModifier.PUBLIC)
                .addStatement(code)

            if (!isEncrypted && isLegacy) {
                val layerComments =
                    comments[constructor.layerLast - 1][constructor.tl.key.name.type]
                        ?: emptyList()

                function.addKdoc(
                    layerComments.joinToString("\n") {
                        it.joinToString("-")
                    }
                )
            }

            builder.addFunction(function.build())
        }

        FileSpec.builder(packageName, "YasTest_All")
            .addImport(
                "com.yas.messenger.protocol.model",
                "YasObject",
                "YasVector"
            )
            .addImport("org.junit.Assume", "assumeTrue")
            .addType(
                allTestsBuilder
                    .addType(actualTestsBuilder.build())
                    .addType(encryptedTestsBuilder.build())
                    .addType(legacyTestsBuilder.build())
                    .build()
            )
            .build()
            .writeTo(outputDir)
    }

    private fun linkObjectsByUniqueId(
        classesByUniqueIds: Map<UInt, YasProtocolClass>,
        objectsByUniqueIds: Map<UInt, YasObjectWithLayer>,
        output: MutableSet<Pair<YasObjectWithLayer, YasProtocolClass>>
    ) {
        for (entry in objectsByUniqueIds) {
            val protocolClass =
                classesByUniqueIds[entry.value.tl.key.constructorId] ?: continue

            output.add(entry.value to protocolClass)
        }
    }

    private fun linkTypesBySinglePredicate(
        classesByUniqueIds: Map<UInt, YasProtocolClass>,
        predicatesByType: Map<String, List<YasObjectWithLayer>>,
        output: MutableSet<Pair<String, YasProtocolClass>>
    ) {
        for (constructor in predicatesByType
            .filterValues { it.size == 1 }
            .values
            .flatten()
        ) {
            val protocolClass =
                classesByUniqueIds[constructor.tl.key.constructorId] ?: continue

            if (!protocolClass.canStaticDeserialize) continue

            output.add(constructor.tl.key.name.type to protocolClass)
        }
    }

    private fun linkTypesByLinkedObjects(
        classes: Set<YasProtocolClass>,
        linkedObjects: Set<Pair<YasObjectWithLayer, YasProtocolClass>>,
        output: MutableSet<Pair<String, YasProtocolClass>>
    ) {
        val linkedClassesMap = linkedObjects
            .map { it.second to it.first }
            .groupBy { it.first }
            .mapValues { it.value.map { entry -> entry.second } }

        classes
            .filter {
                it.canStaticDeserialize &&
                    it.staticDeserializeCreations.isNotEmpty()
            }
            .forEach { protocolClass ->
                val candidates = protocolClass.staticDeserializeCreations
                    .map { name ->
                        classes.filter {
                            it.name == name || it.fullName == name
                        }
                    }
                    .flatten()
                    .toSet()

                val linkedCandidates = candidates
                    .mapNotNull { linkedClassesMap[it] }
                    .flatten()
                    .map { it.tl.key.name.type }

                val candidateTypes = linkedCandidates.toSet()

                when {
                    protocolClass.name in candidateTypes ->
                        output.add(protocolClass.name to protocolClass)

                    candidateTypes.size == 1 ->
                        output.add(candidateTypes.first() to protocolClass)

                    candidateTypes.isNotEmpty() -> {
                        println(
                            "Warning: multiple protocol candidates for ${protocolClass.name}"
                        )

                        mostFrequentStringOrNull(linkedCandidates)?.let {
                            output.add(it to protocolClass)
                        }
                    }
                }
            }
    }

    private fun getBareConstructor(
        type: YasSchemaParamType
    ): String? {
        return when (type) {
            is YasSchemaParamType.Primary.Object ->
                type.bareConstructor

            is YasSchemaParamType.Primary.Vector ->
                getBareConstructor(type.type)

            is YasSchemaParamType.Flag.Optional ->
                getBareConstructor(type.type)

            else -> null
        }
    }

    private fun mostFrequentStringOrNull(
        input: List<String>
    ): String? {
        val counts = input.groupingBy { it }.eachCount()
        val maxCount = counts.values.maxOrNull() ?: return null
        val top = counts.filterValues { it == maxCount }

        return if (top.size == 1) top.keys.first() else null
    }
}
