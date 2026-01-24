package com.github.okayfine.crabpeek.cache

import com.github.okayfine.crabpeek.expansion.ExpansionResult
import java.time.Instant

/**
 * Cache entry
 */
data class CacheEntry(
    val targetId: String,
    val result: ExpansionResult,
    val expiresAt: Instant,
    val invalidatedByChange: Boolean = false
) {
    fun isExpired(): Boolean {
        return Instant.now().isAfter(expiresAt) || invalidatedByChange
    }

    companion object {
        private const val TTL_MINUTES = 10L

        fun create(result: ExpansionResult): CacheEntry {
            return CacheEntry(
                targetId = result.targetId,
                result = result,
                expiresAt = Instant.now().plusSeconds(TTL_MINUTES * 60)
            )
        }
    }
}
