package com.github.okayfine.crabpeek.hover

import com.github.okayfine.crabpeek.settings.CrabPeekSettingsState
import com.intellij.openapi.components.Service
import com.intellij.openapi.project.Project

/**
 * Hover configuration: reads from CrabPeekSettingsState
 */
@Service(Service.Level.PROJECT)
class HoverConfig(private val project: Project) {

    private val settings = CrabPeekSettingsState.getInstance(project)

    val enableHoverPreview: Boolean
        get() = settings.state.enableHoverPreview

    val hoverDelayMs: Long
        get() = settings.state.hoverDelayMs

    companion object {
        fun getInstance(project: Project): HoverConfig {
            return project.getService(HoverConfig::class.java)
        }
    }
}
