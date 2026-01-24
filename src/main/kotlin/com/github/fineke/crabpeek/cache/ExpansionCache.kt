package com.github.okayfine.crabpeek.cache

import com.github.okayfine.crabpeek.expansion.ExpansionResult
import com.intellij.openapi.components.Service
import com.intellij.openapi.project.Project
import java.util.concurrent.ConcurrentHashMap

/**
 * LRU + TTL cache implementation
 */
@Service(Service.Level.PROJECT)
class ExpansionCache(private val project: Project) {
    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val accessOrder = LinkedHashMap<String, Long>(16, 0.75f, true)
    private val maxSize = 100

    fun get(targetId: String): ExpansionResult? {
        val entry = cache[targetId] ?: return null
        
        if (entry.isExpired()) {
            remove(targetId)
            return null
        }

        synchronized(accessOrder) {
            accessOrder[targetId] = System.currentTimeMillis()
        }

        return entry.result
    }

    fun put(result: ExpansionResult) {
        val entry = CacheEntry.create(result)
        cache[result.targetId] = entry

        synchronized(accessOrder) {
            accessOrder[result.targetId] = System.currentTimeMillis()
            evictIfNeeded()
        }
    }

    fun invalidate(targetId: String) {
        cache.computeIfPresent(targetId) { _, entry ->
            entry.copy(invalidatedByChange = true)
        }
    }

    fun remove(targetId: String) {
        cache.remove(targetId)
        synchronized(accessOrder) {
            accessOrder.remove(targetId)
        }
    }

    fun clear() {
        cache.clear()
        synchronized(accessOrder) {
            accessOrder.clear()
        }
    }

    private fun evictIfNeeded() {
        while (accessOrder.size > maxSize) {
            val eldest = accessOrder.keys.firstOrNull() ?: break
            cache.remove(eldest)
            accessOrder.remove(eldest)
        }
    }

    companion object {
        fun getInstance(project: Project): ExpansionCache {
            return project.getService(ExpansionCache::class.java)
        }
    }
}
