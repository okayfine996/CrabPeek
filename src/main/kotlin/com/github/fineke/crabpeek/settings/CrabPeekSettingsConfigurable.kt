package com.github.okayfine.crabpeek.settings

import com.intellij.openapi.options.Configurable
import com.intellij.openapi.project.Project
import com.intellij.ui.TitledSeparator
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import javax.swing.*

/**
 * Settings UI configuration page
 */
class CrabPeekSettingsConfigurable(private val project: Project) : Configurable {

    private var enableHoverCheckbox: JBCheckBox? = null
    private var hoverDelaySpinner: JSpinner? = null

    override fun getDisplayName(): String = "CrabPeek"

    override fun createComponent(): JComponent {
        val state = CrabPeekSettingsState.getInstance(project).state

        // Create components
        enableHoverCheckbox = JBCheckBox("Enable hover preview", state.enableHoverPreview)

        hoverDelaySpinner = JSpinner(SpinnerNumberModel(
            state.hoverDelayMs.toInt(),
            0,
            5000,
            100
        )).apply {
            maximumSize = preferredSize
        }

        val delayLabel = JBLabel("Delay before showing preview:")
        val delayDescription = JBLabel("Time to wait after hovering (in milliseconds)").apply {
            font = JBUI.Fonts.smallFont()
            foreground = UIUtil.getContextHelpForeground()
        }

        val hoverDescription = JBLabel(
            "<html>When enabled, hovering over a macro will:<br>" +
            "• Show cached expansion immediately<br>" +
            "• Trigger background expansion if not cached</html>"
        ).apply {
            font = JBUI.Fonts.smallFont()
            foreground = UIUtil.getContextHelpForeground()
            border = JBUI.Borders.emptyLeft(23)
        }

        // Build form layout
        return FormBuilder.createFormBuilder()
            .addComponent(TitledSeparator("Hover Preview"))
            .addComponent(enableHoverCheckbox!!)
            .addComponent(hoverDescription, JBUI.scale(5))
            .addVerticalGap(15)
            .addLabeledComponent(delayLabel, hoverDelaySpinner!!)
            .addComponentToRightColumn(delayDescription, JBUI.scale(5))
            .addVerticalGap(10)
            .addComponentFillVertically(JPanel(), 0)
            .panel
    }

    override fun isModified(): Boolean {
        val state = CrabPeekSettingsState.getInstance(project).state
        return enableHoverCheckbox?.isSelected != state.enableHoverPreview ||
                (hoverDelaySpinner?.value as? Int)?.toLong() != state.hoverDelayMs
    }

    override fun apply() {
        val state = CrabPeekSettingsState.getInstance(project).state
        state.enableHoverPreview = enableHoverCheckbox?.isSelected ?: true
        state.hoverDelayMs = (hoverDelaySpinner?.value as? Int)?.toLong() ?: 500L
    }

    override fun reset() {
        val state = CrabPeekSettingsState.getInstance(project).state
        enableHoverCheckbox?.isSelected = state.enableHoverPreview
        hoverDelaySpinner?.value = state.hoverDelayMs.toInt()
    }
}
