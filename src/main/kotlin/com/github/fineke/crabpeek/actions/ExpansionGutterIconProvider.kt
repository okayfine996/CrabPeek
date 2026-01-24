package com.github.okayfine.crabpeek.actions

import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerProvider
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.psi.PsiElement
import com.intellij.icons.AllIcons

/**
 * Gutter icon provider: Display icons next to expandable elements
 */
class ExpansionGutterIconProvider : LineMarkerProvider {

    override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? {
        // TODO: Actual implementation needs to determine if this is an expandable Rust PSI element
        // Returning null as a placeholder
        return null
    }
}
