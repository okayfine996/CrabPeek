package com.github.okayfine.crabpeek.expansion

import com.intellij.openapi.diagnostic.Logger

/**
 * Observability logging for expansion operations
 */
object ExpansionTelemetry {
    private val LOG = Logger.getInstance(ExpansionTelemetry::class.java)

    fun logExpansionStarted(target: ExpansionTarget) {
        LOG.info("Expansion started: ${target.kind} at ${target.filePath}:${target.range}")
    }

    fun logExpansionSuccess(targetId: String, lineCount: Int, durationMs: Long) {
        LOG.info("Expansion succeeded: $targetId, lines=$lineCount, duration=${durationMs}ms")
    }

    fun logExpansionFailure(targetId: String, error: String, durationMs: Long) {
        LOG.warn("Expansion failed: $targetId, error=$error, duration=${durationMs}ms")
    }

    fun logCacheHit(targetId: String) {
        LOG.info("Cache hit: $targetId")
    }

    fun logCacheMiss(targetId: String) {
        LOG.info("Cache miss: $targetId")
    }

    fun logCacheInvalidation(targetId: String) {
        LOG.info("Cache invalidated: $targetId")
    }
}
