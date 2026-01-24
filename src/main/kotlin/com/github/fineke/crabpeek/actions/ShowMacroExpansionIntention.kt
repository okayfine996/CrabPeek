package com.github.okayfine.crabpeek.actions

import com.github.okayfine.crabpeek.expansion.ExpansionCoordinator
import com.intellij.codeInsight.intention.IntentionAction
import com.intellij.codeInsight.intention.PriorityAction
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFile

/**
 * Intention action: Trigger macro expansion in the editor
 */
class ShowMacroExpansionIntention : IntentionAction, PriorityAction {

    override fun getText(): String = "Show Macro Expansion"

    override fun getFamilyName(): String = "CrabPeek"

    override fun isAvailable(project: Project, editor: Editor, file: PsiFile): Boolean {
        // Only available in Rust files
        return file.name.endsWith(".rs")
    }

    override fun invoke(project: Project, editor: Editor, file: PsiFile) {
        val offset = editor.caretModel.offset
        val element = file.findElementAt(offset) ?: return

        val coordinator = ExpansionCoordinator.getInstance(project)
        coordinator.triggerExpansion(element, editor)
    }

    override fun startInWriteAction(): Boolean = false

    override fun getPriority(): PriorityAction.Priority = PriorityAction.Priority.NORMAL
}
