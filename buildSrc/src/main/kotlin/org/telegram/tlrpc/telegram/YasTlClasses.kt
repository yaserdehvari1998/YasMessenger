
package com.yas.messenger.tlrpc.parser

data class YasTlClasses(
    val classes: Set<YasTlClass>
) {
    val groupedByConstructorAll =
        classes.groupBy { it.constructor }
            .mapNotNull { (key, value) -> key?.let { it to value } }
            .toMap()

    val groupedByConstructorUnique =
        groupedByConstructorAll
            .filterValues { it.size == 1 }
            .mapValues { it.value.first() }

    val groupedByConstructorDuplicated =
        groupedByConstructorAll.filterValues { it.size != 1 }
}
