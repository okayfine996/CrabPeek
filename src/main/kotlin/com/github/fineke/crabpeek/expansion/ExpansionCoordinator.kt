package com.github.okayfine.crabpeek.expansion

import com.github.okayfine.crabpeek.cache.ExpansionCache
import com.github.okayfine.crabpeek.hover.ExpansionFullPreview
import com.intellij.openapi.components.Service
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement

/**
 * Expansion workflow coordinator: target resolve → run → cache → show
 */
@Service(Service.Level.PROJECT)
class ExpansionCoordinator(private val project: Project) {

    private val targetResolver = TargetResolver(project)
    private val runner = CargoExpandRunner(project)
    private val cache = ExpansionCache.getInstance(project)

    fun triggerExpansion(element: PsiElement, editor: Editor) {
        // Use non-strict mode for manual trigger - allows fallback to file expansion
        val target = targetResolver.resolve(element, strictMode = false)
        if (target == null) {
            ExpansionStatusNotifier.notifyError(project, "Cannot resolve expansion target")
            return
        }

        ExpansionTelemetry.logExpansionStarted(target)

        // Check cache
        val cached = cache.get(target.id)
        if (cached != null) {
            ExpansionTelemetry.logCacheHit(target.id)
            showResult(cached, editor)
            return
        }

        ExpansionTelemetry.logCacheMiss(target.id)

        // Show loading notification
        ExpansionStatusNotifier.notifyExpanding(project, target.kind.name)

        // Execute expansion asynchronously
        val startTime = System.currentTimeMillis()
        runner.expandAsync(
            target = target,
            onSuccess = { result ->
                val duration = System.currentTimeMillis() - startTime
                ExpansionTelemetry.logExpansionSuccess(result.targetId, result.lineCount, duration)
                
                cache.put(result)
                showResult(result, editor)
                
                ExpansionStatusNotifier.notifySuccess(
                    project,
                    "Expansion completed: ${result.lineCount} lines"
                )
            },
            onFailure = { result ->
                val duration = System.currentTimeMillis() - startTime
                ExpansionTelemetry.logExpansionFailure(
                    result.targetId,
                    result.stderrSummary ?: "Unknown error",
                    duration
                )
                
                ExpansionStatusNotifier.notifyFailure(
                    project,
                    "Expansion failed",
                    result.stderrSummary
                )
            }
        )
    }

    private fun showResult(result: ExpansionResult, editor: Editor) {
        // Display expansion result in the editor's right split view
        ExpansionFullPreview.open(project, result)
    }

    companion object {
        fun getInstance(project: Project): ExpansionCoordinator {
            return project.getService(ExpansionCoordinator::class.java)
        }
    }
}
