package com.github.okayfine.crabpeek.settings

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.project.Project

/**
 * Settings state persistence
 */
@Service(Service.Level.PROJECT)
@State(
    name = "CrabPeekSettings",
    storages = [Storage("crabPeekSettings.xml")]
)
class CrabPeekSettingsState : PersistentStateComponent<CrabPeekSettingsState.State> {

    data class State(
        var enableHoverPreview: Boolean = true,
        var hoverDelayMs: Long = 500
    )

    private var myState = State()

    override fun getState(): State {
        return myState
    }

    override fun loadState(state: State) {
        myState = state
    }

    companion object {
        fun getInstance(project: Project): CrabPeekSettingsState {
            return project.getService(CrabPeekSettingsState::class.java)
        }
    }
}
