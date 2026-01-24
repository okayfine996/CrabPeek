package com.github.okayfine.crabpeek.hover

import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.event.EditorFactoryEvent
import com.intellij.openapi.editor.event.EditorFactoryListener
import com.intellij.openapi.project.Project

/**
 * Editor factory listener: Register hover listeners for Rust files
 */
class ExpansionHoverEditorListener : EditorFactoryListener {

    override fun editorCreated(event: EditorFactoryEvent) {
        val editor = event.editor
        val project = editor.project ?: return

        // Only register for Rust files
        if (!isRustFile(editor)) {
            return
        }

        // Register hover listener
        val hoverListener = ExpansionHoverListener(project, editor)
        editor.addEditorMouseMotionListener(hoverListener)
    }

    override fun editorReleased(event: EditorFactoryEvent) {
        // Cleanup happens automatically when editor is disposed
    }

    private fun isRustFile(editor: Editor): Boolean {
        val virtualFile = editor.virtualFile ?: return false
        return virtualFile.extension == "rs"
    }
}
