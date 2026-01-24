package com.github.okayfine.crabpeek.hover

import com.github.okayfine.crabpeek.expansion.ExpansionResult
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.testFramework.LightVirtualFile
import java.io.File

/**
 * Display expansion result in the editor
 *
 * Due to incompatibility between different versions of IntelliJ Platform API,
 * using the simplest solution: open in a new tab.
 * Users can manually drag the tab to the right side for comparison.
 */
object ExpansionFullPreview {

    fun open(project: Project, result: ExpansionResult) {
        // Extract source file name from targetId
        // targetId format: "filePath:startOffset-endOffset:context"
        val sourceFileName = extractSourceFileName(result.targetId)

        val virtualFile = LightVirtualFile(
            "${sourceFileName}_expansion.rs",
            result.content
        ).apply {
            isWritable = false
        }

        // UI operations must be executed on EDT (Event Dispatch Thread)
        ApplicationManager.getApplication().invokeLater {
            if (!project.isDisposed) {
                val editorManager = FileEditorManager.getInstance(project)

                // Open expansion result in a new tab
                // Users can create a split view by dragging the tab to the right
                editorManager.openFile(virtualFile, true)
            }
        }
    }

    /**
     * Extract source file name (without extension) from targetId
     *
     * Examples:
     * - "/path/to/lib.rs:10-20:LIB" -> "lib"
     * - "/path/to/main.rs:30-40:BIN" -> "main"
     * - "/path/to/example_client.rs:50-60:BIN" -> "example_client"
     */
    private fun extractSourceFileName(targetId: String): String {
        // targetId format: "filePath:startOffset-endOffset:context"
        val filePath = targetId.substringBefore(":")

        // Extract file name from file path (without extension)
        val file = File(filePath)
        val fileName = file.name

        // Remove .rs extension
        return fileName.removeSuffix(".rs")
    }
}
