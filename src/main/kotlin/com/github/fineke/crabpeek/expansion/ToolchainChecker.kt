package com.github.okayfine.crabpeek.expansion

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.OSProcessHandler
import com.intellij.openapi.project.Project

/**
 * Toolchain checking and guidance
 */
object ToolchainChecker {

    fun checkCargo(project: Project): CheckResult {
        return try {
            val commandLine = GeneralCommandLine().apply {
                exePath = "cargo"
                addParameter("--version")
            }

            val handler = OSProcessHandler(commandLine)
            handler.startNotify()
            handler.waitFor(5000)

            val exitCode = handler.exitCode ?: -1

            if (exitCode == 0) {
                CheckResult.Available
            } else {
                CheckResult.Missing(
                    tool = "cargo",
                    guidance = "Install Rust toolchain from: https://rustup.rs/"
                )
            }
        } catch (e: Exception) {
            CheckResult.Missing(
                tool = "cargo",
                guidance = "Install Rust toolchain from: https://rustup.rs/\n\nError: ${e.message}"
            )
        }
    }

    fun checkCargoExpand(project: Project): CheckResult {
        return try {
            val commandLine = GeneralCommandLine().apply {
                exePath = "cargo"
                addParameters("expand", "--version")
            }

            val handler = OSProcessHandler(commandLine)
            handler.startNotify()
            handler.waitFor(5000)

            val exitCode = handler.exitCode ?: -1

            if (exitCode == 0) {
                CheckResult.Available
            } else {
                CheckResult.Missing(
                    tool = "cargo-expand",
                    guidance = "Install with: cargo install cargo-expand"
                )
            }
        } catch (e: Exception) {
            CheckResult.Missing(
                tool = "cargo-expand",
                guidance = "Install with: cargo install cargo-expand\nError: ${e.message}"
            )
        }
    }

    sealed class CheckResult {
        object Available : CheckResult()
        data class Missing(val tool: String, val guidance: String) : CheckResult()
    }
}
