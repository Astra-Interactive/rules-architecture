package ru.astrainteractive.klibs.rules.detekt.util

import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.name.ClassId

/**
 * Whether [type] is the class [classId] or has it among its supertypes, nullability ignored.
 */
internal fun KaSession.isClassOrSubclassOf(type: KaType, classId: ClassId): Boolean {
    val types = sequenceOf(type).plus(type.allSupertypes)
    return types.any { candidate -> (candidate as? KaClassType)?.classId == classId }
}
