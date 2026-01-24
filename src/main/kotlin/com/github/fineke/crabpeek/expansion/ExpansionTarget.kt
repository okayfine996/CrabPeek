package com.github.okayfine.crabpeek.expansion

import com.intellij.openapi.util.TextRange

/**
 * Represents an expandable Rust syntax element
 */
data class ExpansionTarget(
    val id: String,
    val kind: TargetKind,
    val filePath: String,
    val range: TextRange,
    val targetContext: TargetContext,
    val itemPath: String? = null  // Full path of element, e.g. "types::inner::InnerL4Order"
) {
    enum class TargetKind {
        STRUCT,
        ENUM,
        FN,
        TRAIT,
        IMPL,
        MOD,
        MACRO
    }

    enum class TargetContext {
        BIN,
        TEST,
        EXAMPLE,
        LIB
    }

    companion object {
        fun generateId(filePath: String, range: TextRange, context: TargetContext): String {
            return "$filePath:${range.startOffset}-${range.endOffset}:$context"
        }
    }
}
