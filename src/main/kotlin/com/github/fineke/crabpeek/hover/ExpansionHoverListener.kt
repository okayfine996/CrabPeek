package com.github.okayfine.crabpeek.hover

import com.github.okayfine.crabpeek.cache.ExpansionCache
import com.github.okayfine.crabpeek.expansion.CargoExpandRunner
import com.github.okayfine.crabpeek.expansion.ExpansionResult
import com.github.okayfine.crabpeek.expansion.ExpansionStatusNotifier
import com.github.okayfine.crabpeek.expansion.ExpansionTelemetry
import com.github.okayfine.crabpeek.expansion.TargetResolver
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.event.EditorMouseEvent
import com.intellij.openapi.editor.event.EditorMouseEventArea
import com.intellij.openapi.editor.event.EditorMouseMotionListener
import com.intellij.openapi.editor.ex.EditorEx
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.ui.awt.RelativePoint
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.panels.VerticalLayout
import com.intellij.util.Alarm
import java.awt.BorderLayout
import java.awt.Cursor
import java.awt.Dimension
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.BorderFactory
import javax.swing.JPanel

/**
 * Hover listener: Display quick preview for cache hit targets, trigger background expansion for cache misses
 */
class ExpansionHoverListener(private val project: Project, private val editor: Editor) : EditorMouseMotionListener {

    private val cache = ExpansionCache.getInstance(project)
    private val targetResolver = TargetResolver(project)
    private val runner = CargoExpandRunner(project)

    // Track current popup and last shown target to prevent duplicates
    private var currentPopup: com.intellij.openapi.ui.popup.JBPopup? = null
    private var lastShownTargetId: String? = null

    // Track ongoing expansions to prevent duplicate background tasks
    private val ongoingExpansions = mutableSetOf<String>()

    // Alarm for delayed hover display
    private val hoverAlarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, project)

    override fun mouseMoved(event: EditorMouseEvent) {
        if (event.area != EditorMouseEventArea.EDITING_AREA) {
            return
        }

        // Check if hover preview is enabled
        val config = HoverConfig.getInstance(project)
        if (!config.enableHoverPreview) {
            return
        }

        val offset = editor.xyToLogicalPosition(event.mouseEvent.point).let {
            editor.logicalPositionToOffset(it)
        }

        val psiFile = PsiDocumentManager.getInstance(project).getPsiFile(editor.document) ?: return
        val element = psiFile.findElementAt(offset) ?: return

        // Fast check: Only trigger hover if element has macro markers
        if (!hasMacroMarkers(element)) {
            return
        }

        val target = targetResolver.resolve(element) ?: return

        // Check cache first
        val cached = cache.get(target.id)

        if (cached != null) {
            // Cache hit: show preview with delay
            // Prevent showing the same popup multiple times
            if (currentPopup != null && currentPopup?.isVisible == true && lastShownTargetId == target.id) {
                return
            }

            // Close previous popup if it's for a different target
            if (lastShownTargetId != target.id) {
                currentPopup?.cancel()
                currentPopup = null
            }

            ExpansionTelemetry.logCacheHit(target.id)

            // Cancel any pending hover display
            hoverAlarm.cancelAllRequests()

            // Schedule delayed display (controlled by configuration)
            hoverAlarm.addRequest({
                // Display enhanced preview with "View Full" link
                lastShownTargetId = target.id
                showEnhancedPreview(cached, editor, event)
            }, config.hoverDelayMs.toInt())
        } else {
            // Cache miss: trigger background expansion
            ExpansionTelemetry.logCacheMiss(target.id)

            // Prevent duplicate background tasks for the same target
            if (ongoingExpansions.contains(target.id)) {
                return
            }

            ongoingExpansions.add(target.id)

            // Show loading notification only once per target
            // Note: Removed to prevent notification spam during hover
            // ExpansionStatusNotifier.notifyExpanding(project, target.kind.name)

            // Execute expansion asynchronously in background
            runner.expandAsync(
                target = target,
                onSuccess = { result ->
                    // Cache the result for future hover
                    cache.put(result)
                    ongoingExpansions.remove(target.id)

                    // Note: We don't automatically show the popup here
                    // User needs to hover again to see the cached result
                    // This is safer as the mouse position may have changed
                },
                onFailure = { result ->
                    ongoingExpansions.remove(target.id)
                    // Silently fail - no notification for background hover expansion
                }
            )
        }
    }

    private fun showEnhancedPreview(result: ExpansionResult, editor: Editor, event: EditorMouseEvent) {
        val contentPanel = JPanel(BorderLayout(10, 10)).apply {
            border = BorderFactory.createEmptyBorder(10, 10, 10, 10)
        }

        // Header: metadata
        val headerPanel = JPanel(VerticalLayout(5)).apply {
            add(JBLabel("<html><b>Macro Expansion Preview</b></html>"))
            add(JBLabel("Lines: ${result.lineCount} | Generated: ${result.generatedAt}"))
        }
        contentPanel.add(headerPanel, BorderLayout.NORTH)

        // Content: Create read-only editor with Rust syntax highlighting
        val editorFactory = EditorFactory.getInstance()
        val document = editorFactory.createDocument(result.content)
        val rustFileType = FileTypeManager.getInstance().getFileTypeByExtension("rs")

        val contentEditor = editorFactory.createEditor(document, project, rustFileType, true) as EditorEx
        contentEditor.apply {
            settings.isLineNumbersShown = true
            settings.isLineMarkerAreaShown = false
            settings.isFoldingOutlineShown = false
            settings.isRightMarginShown = false
            settings.isVirtualSpace = false
            settings.isCaretRowShown = false
        }

        // Set preferred size for the editor component
        contentEditor.component.preferredSize = Dimension(800, 600)

        contentPanel.add(contentEditor.component, BorderLayout.CENTER)

        // Footer: "View Full Expansion" link
        val viewFullLink = JBLabel("<html><a href='#'>→ Open in Editor (${result.lineCount} lines)</a></html>").apply {
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            addMouseListener(object : MouseAdapter() {
                override fun mouseClicked(e: MouseEvent?) {
                    ExpansionFullPreview.open(project, result)
                    // Close popup after opening in editor
                    currentPopup?.cancel()
                }
            })
        }
        contentPanel.add(viewFullLink, BorderLayout.SOUTH)

        // Show popup
        val popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(contentPanel, null)
            .setRequestFocus(false)
            .setFocusable(false)
            .setMovable(true)
            .setResizable(true)
            .setCancelOnMouseOutCallback { mouseEvent ->
                // Allow moving mouse within the popup
                false
            }
            .createPopup()

        // Add dispose listener to clear state and release editor when popup is closed
        popup.addListener(object : com.intellij.openapi.ui.popup.JBPopupListener {
            override fun onClosed(event: com.intellij.openapi.ui.popup.LightweightWindowEvent) {
                // Release editor resources
                editorFactory.releaseEditor(contentEditor)

                if (currentPopup === popup) {
                    currentPopup = null
                    lastShownTargetId = null
                }
            }
        })

        currentPopup = popup
        popup.show(RelativePoint(event.mouseEvent))
    }

    /**
     * Fast check: Does the element or its parents have macro markers?
     * Only hover if element contains:
     * - #[derive(...)] attribute
     * - Macro invocation with !
     */
    private fun hasMacroMarkers(element: PsiElement): Boolean {
        var current: PsiElement? = element

        // Check up to 5 parent levels (lightweight check)
        for (i in 0 until 5) {
            if (current == null) break

            val elementClass = current.javaClass.simpleName
            val text = current.text.take(100) // Check first 100 chars only

            // Check for derive attribute
            if (elementClass.contains("Attr") && text.contains("derive")) {
                return true
            }

            // Check for macro invocation (contains ! but not !=)
            if (text.contains("!") && !text.contains("!=")) {
                return true
            }

            // Check for #[attribute] pattern
            if (text.trimStart().startsWith("#[")) {
                return true
            }

            current = current.parent
        }

        return false
    }
}
