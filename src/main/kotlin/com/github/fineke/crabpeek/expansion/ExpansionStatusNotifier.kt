package com.github.okayfine.crabpeek.expansion

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.Project

/**
 * Status bar notification helper
 */
object ExpansionStatusNotifier {

    private const val NOTIFICATION_GROUP_ID = "CrabPeek.Notifications"

    fun notifySuccess(project: Project, message: String) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup(NOTIFICATION_GROUP_ID)
            .createNotification(message, NotificationType.INFORMATION)
            .notify(project)
    }

    fun notifyFailure(project: Project, message: String, details: String?) {
        val errorInfo = details?.let { ExpansionErrorMapper.classify(it) }

        val displayMessage = errorInfo?.userMessage ?: message
        val notification = NotificationGroupManager.getInstance()
            .getNotificationGroup(NOTIFICATION_GROUP_ID)
            .createNotification(displayMessage, NotificationType.WARNING)

        // Add guidance information
        if (errorInfo?.guidance != null) {
            notification.addAction(object : AnAction("Show Guidance") {
                override fun actionPerformed(e: AnActionEvent) {
                    showGuidanceDialog(project, errorInfo)
                }
            })
        }

        // Add details view
        if (!details.isNullOrBlank()) {
            notification.addAction(object : AnAction("View Details") {
                override fun actionPerformed(e: AnActionEvent) {
                    showDetailsDialog(project, details)
                }
            })
        }

        notification.notify(project)
    }

    private fun showGuidanceDialog(project: Project, errorInfo: ExpansionErrorMapper.ErrorInfo) {
        com.intellij.openapi.ui.Messages.showInfoMessage(
            project,
            errorInfo.guidance ?: "No guidance available",
            "Expansion Guidance"
        )
    }

    private fun showDetailsDialog(project: Project, details: String) {
        com.intellij.openapi.ui.Messages.showMessageDialog(
            project,
            details,
            "Expansion Error Details",
            com.intellij.openapi.ui.Messages.getErrorIcon()
        )
    }

    fun notifyError(project: Project, message: String) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup(NOTIFICATION_GROUP_ID)
            .createNotification(message, NotificationType.ERROR)
            .notify(project)
    }

    /**
     * Show a temporary loading notification
     * Used when background expansion is triggered by hover
     */
    fun notifyExpanding(project: Project, targetKind: String) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup(NOTIFICATION_GROUP_ID)
            .createNotification(
                "Expanding macro: $targetKind...",
                NotificationType.INFORMATION
            )
            .apply {
                // Auto-expire after 3 seconds
                setImportant(false)
            }
            .notify(project)
    }
}
