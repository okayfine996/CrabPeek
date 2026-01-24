package com.github.okayfine.crabpeek.expansion

import java.time.Instant

/**
 * Expansion result
 */
data class ExpansionResult(
    val targetId: String,
    val content: String,
    val generatedAt: Instant,
    val status: Status,
    val stderrSummary: String? = null,
    val lineCount: Int = content.lines().size
) {
    enum class Status {
        SUCCESS,
        FAILED
    }

    val isSuccess: Boolean
        get() = status == Status.SUCCESS
}
