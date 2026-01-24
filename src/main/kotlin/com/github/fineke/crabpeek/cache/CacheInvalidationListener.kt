package com.github.okayfine.crabpeek.cache

import com.github.okayfine.crabpeek.expansion.ExpansionTarget
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange

/**
 * Listen for PSI changes and invalidate related cache
 */
class CacheInvalidationListener(private val project: Project) : DocumentListener {
    private val cache = ExpansionCache.getInstance(project)

    override fun documentChanged(event: DocumentEvent) {
        val document = event.document
        val file = FileDocumentManager.getInstance().getFile(document) ?: return
        val filePath = file.path

        val changeRange = TextRange(event.offset, event.offset + event.newLength)

        // Find all potentially affected cache entries
        // Simplified implementation: invalidate by file path prefix
        cache.clear() // TODO: Optimize for precise range detection
    }
}
