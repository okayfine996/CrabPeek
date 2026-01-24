package com.github.okayfine.crabpeek.hover

import com.github.okayfine.crabpeek.expansion.ExpansionResult
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import javax.swing.*

/**
 * Expansion result popup: loading + content preview + line truncation
 */
object ExpansionPopup {

    private const val MAX_PREVIEW_LINES = 20

    fun show(project: Project, editor: Editor, result: ExpansionResult) {
        val panel = createPopupPanel(project, editor, result)

        val popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(panel, null)
            .setTitle("Macro Expansion Preview")
            .setResizable(true)
            .setMovable(true)
            .setRequestFocus(true)
            .setCancelOnClickOutside(true)
            .setCancelOnOtherWindowOpen(true)
            .setCancelKeyEnabled(true) // Close with Esc
            .createPopup()

        // Auto-close when cursor moves
        val caretListener = object : com.intellij.openapi.editor.event.CaretListener {
            override fun caretPositionChanged(event: com.intellij.openapi.editor.event.CaretEvent) {
                popup.cancel()
                editor.caretModel.removeCaretListener(this)
            }
        }
        editor.caretModel.addCaretListener(caretListener)

        popup.showInBestPositionFor(editor)
    }

    private fun createPopupPanel(project: Project, editor: Editor, result: ExpansionResult): JPanel {
        val panel = JPanel(BorderLayout())
        panel.preferredSize = Dimension(600, 400)

        if (!result.isSuccess) {
            panel.add(JBLabel("Expansion failed: ${result.stderrSummary}"), BorderLayout.CENTER)
            return panel
        }

        val lines = result.content.lines()
        val preview = if (lines.size > MAX_PREVIEW_LINES) {
            lines.take(MAX_PREVIEW_LINES).joinToString("\n") + 
            "\n\n... (${lines.size - MAX_PREVIEW_LINES} more lines)"
        } else {
            result.content
        }

        val textArea = JTextArea(preview).apply {
            isEditable = false
            font = editor.colorsScheme.getFont(com.intellij.openapi.editor.colors.EditorFontType.PLAIN)
        }

        val scrollPane = JBScrollPane(textArea)
        panel.add(scrollPane, BorderLayout.CENTER)

        // If content is too long, show "Open Full Preview" button
        if (lines.size > MAX_PREVIEW_LINES) {
            val button = JButton("Open Full Preview").apply {
                addActionListener {
                    ExpansionFullPreview.open(project, result)
                }
            }
            val buttonPanel = JPanel().apply {
                border = JBUI.Borders.empty(5)
                add(button)
            }
            panel.add(buttonPanel, BorderLayout.SOUTH)
        }

        return panel
    }
}
