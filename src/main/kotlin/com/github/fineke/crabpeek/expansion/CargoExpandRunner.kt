package com.github.okayfine.crabpeek.expansion

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.OSProcessHandler
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessListener
import com.intellij.execution.process.ProcessOutputTypes
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Key
import java.io.File
import java.time.Instant

/**
 * Execute cargo expand command
 */
class CargoExpandRunner(private val project: Project) {

    private val LOG = Logger.getInstance(CargoExpandRunner::class.java)

    // Track ongoing expansion tasks for cancellation
    private val ongoingTasks = mutableMapOf<String, ProgressIndicator>()

    fun expandAsync(
        target: ExpansionTarget,
        onSuccess: (ExpansionResult) -> Unit,
        onFailure: (ExpansionResult) -> Unit
    ) {
        // Cancel previous task for the same target if it exists
        synchronized(ongoingTasks) {
            val oldIndicator = ongoingTasks[target.id]
            if (oldIndicator != null && !oldIndicator.isCanceled) {
                LOG.info("Cancelling previous expansion task for target: ${target.id}")
                oldIndicator.cancel()
            }
        }

        ProgressManager.getInstance().run(object : Task.Backgroundable(
            project,
            "Expanding Macro: ${target.kind}",
            true
        ) {
            override fun run(indicator: ProgressIndicator) {
                // Register this task
                synchronized(ongoingTasks) {
                    ongoingTasks[target.id] = indicator
                }

                try {
                    indicator.text = "Running cargo expand..."
                    indicator.isIndeterminate = true

                    val result = runExpand(target, indicator)

                    // Check if cancelled before delivering result
                    if (indicator.isCanceled) {
                        LOG.info("Task was cancelled for target: ${target.id}")
                        return
                    }

                    if (result.isSuccess) {
                        onSuccess(result)
                    } else {
                        onFailure(result)
                    }
                } finally {
                    // Unregister this task
                    synchronized(ongoingTasks) {
                        ongoingTasks.remove(target.id)
                    }
                }
            }
        })
    }

    private fun runExpand(target: ExpansionTarget, indicator: ProgressIndicator): ExpansionResult {
        // Check if cargo is installed first
        val cargoCheck = ToolchainChecker.checkCargo(project)
        if (cargoCheck is ToolchainChecker.CheckResult.Missing) {
            LOG.warn("cargo not found: ${cargoCheck.guidance}")
            return createFailureResult(
                target,
                "Rust toolchain not found: ${cargoCheck.tool}\n\n${cargoCheck.guidance}"
            )
        }

        // Check if cargo-expand is installed
        val cargoExpandCheck = ToolchainChecker.checkCargoExpand(project)
        if (cargoExpandCheck is ToolchainChecker.CheckResult.Missing) {
            LOG.warn("cargo-expand not found: ${cargoExpandCheck.guidance}")
            return createFailureResult(
                target,
                "Tool not found: ${cargoExpandCheck.tool}\n\n${cargoExpandCheck.guidance}"
            )
        }

        val projectPath = project.basePath ?: return createFailureResult(
            target,
            "Project path not found"
        )

        // Find the crate that current file belongs to
        val crateInfo = findCrateInfo(target.filePath, projectPath)

        val commandLine = GeneralCommandLine().apply {
            exePath = "cargo"
            addParameters("expand")

            // If it's a workspace project, add -p parameter to specify package
            if (crateInfo.isWorkspace && crateInfo.packageName != null) {
                addParameters("-p", crateInfo.packageName)
                LOG.info("Detected workspace project, using -p ${crateInfo.packageName}")
            }

            // Decide parameters based on whether itemPath exists
            // Note: itemPath might be empty string (indicating file is in src/ root)
            if (!target.itemPath.isNullOrEmpty()) {
                // Has itemPath: expand specific module
                // Command format: cargo expand -p <package> <item_path>
                addParameters(target.itemPath)
                LOG.info("Expanding specific module: ${target.itemPath}")
            } else {
                // No itemPath: expand entire file
                // Need to use --lib, --bin, --test, --example parameters

                // Try to extract specific target name from file path
                val targetResolver = TargetResolver(project)
                val targetName = targetResolver.extractTargetName(target.filePath)

                // Build parameters based on context and target name
                when (target.targetContext) {
                    ExpansionTarget.TargetContext.BIN -> {
                        if (targetName != null) {
                            addParameters("--bin", targetName)
                        } else {
                            // Fallback: don't specify parameter, let cargo expand try auto-detect
                            LOG.info("Cannot extract bin name from path: ${target.filePath}, using auto-detect")
                        }
                    }
                    ExpansionTarget.TargetContext.TEST -> {
                        if (targetName != null) {
                            addParameters("--test", targetName)
                        }
                    }
                    ExpansionTarget.TargetContext.EXAMPLE -> {
                        if (targetName != null) {
                            addParameters("--example", targetName)
                        }
                    }
                    ExpansionTarget.TargetContext.LIB -> {
                        addParameters("--lib")
                    }
                }
                LOG.info("Expanding entire target (no specific item path)")
            }

            // Smart TMPDIR setup: prefer system temp directory, use project directory only when no permission
            LOG.info("=== TMPDIR Check Start ===")
            val tmpDir = TempDirChecker.getTemporaryDir(projectPath)
            if (tmpDir != null) {
                // System temp directory not available, use project directory as fallback
                withEnvironment("TMPDIR", tmpDir)
                LOG.info("✅ Set TMPDIR environment variable to: $tmpDir")
            } else {
                // System temp directory available, use system default
                LOG.info("ℹ️ Using system default temp dir (TMPDIR not set)")
            }
            LOG.info("=== TMPDIR Check End ===")

            // Use project root directory as working directory (workspace specifies package via -p parameter)
            workDirectory = File(projectPath)
        }

        // Print complete command line (for debugging)
        LOG.info("=== Cargo Expand Command ===")
        LOG.info("Command: ${commandLine.commandLineString}")
        LOG.info("Working Dir: ${commandLine.workDirectory?.absolutePath}")
        LOG.info("Environment: ${commandLine.environment}")
        LOG.info("=== Command End ===")

        val output = StringBuilder()
        val errors = StringBuilder()

        try {
            val handler = OSProcessHandler(commandLine)
            
            handler.addProcessListener(object : ProcessListener {
                override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
                    val text = event.text
                    // Use ProcessOutputTypes to correctly determine output type
                    if (outputType == ProcessOutputTypes.STDOUT) {
                        output.append(text)
                    } else if (outputType == ProcessOutputTypes.STDERR) {
                        errors.append(text)
                    } else {
                        // SYSTEM type messages are also logged to errors
                        errors.append(text)
                    }
                }
            })

            handler.startNotify()
            
            while (!handler.isProcessTerminated) {
                if (indicator.isCanceled) {
                    handler.destroyProcess()
                    return createFailureResult(target, "Cancelled by user")
                }
                Thread.sleep(100)
            }

            val exitCode = handler.exitCode ?: -1

            val outputStr = output.toString()
            val errorsStr = errors.toString()

            // Determine if successful
            // 1. exitCode == 0
            // 2. output is not empty, or errors contain expanded code characteristics
            val hasExpandedCode = outputStr.isNotEmpty() ||
                                  (errorsStr.contains("#![") || errorsStr.contains("extern crate"))

            LOG.info("cargo expand finished: exitCode=$exitCode, output.length=${outputStr.length}, errors.length=${errorsStr.length}")

            return if (exitCode == 0 && hasExpandedCode) {
                // If output is empty, use content from errors (remove compilation info)
                val rawContent = if (outputStr.isNotEmpty()) {
                    outputStr
                } else {
                    // cargo expand might output all content to stderr
                    // Try to extract expanded code (remove "Checking" and "Finished" compilation info)
                    extractExpandedCode(errorsStr)
                }

                // Format with rustfmt (fallback to raw content if rustfmt fails)
                val formattedContent = formatWithRustfmt(rawContent)

                // Remove redundant paths to improve readability
                val simplifiedContent = removeRedundantPaths(formattedContent)

                ExpansionResult(
                    targetId = target.id,
                    content = simplifiedContent,
                    generatedAt = Instant.now(),
                    status = ExpansionResult.Status.SUCCESS
                )
            } else {
                createFailureResult(target, errorsStr.take(500))
            }

        } catch (e: Exception) {
            return createFailureResult(target, "Error: ${e.message}")
        }
    }

    private fun createFailureResult(target: ExpansionTarget, error: String): ExpansionResult {
        return ExpansionResult(
            targetId = target.id,
            content = "",
            generatedAt = Instant.now(),
            status = ExpansionResult.Status.FAILED,
            stderrSummary = error
        )
    }

    /**
     * Extract expanded code from mixed output
     * Remove cargo compilation info (Checking, Compiling, Finished, etc.)
     */
    private fun extractExpandedCode(mixedOutput: String): String {
        val lines = mixedOutput.lines()
        val codeLines = mutableListOf<String>()
        var foundCodeStart = false

        for (line in lines) {
            // Skip cargo compilation info
            if (line.trim().startsWith("Checking ") ||
                line.trim().startsWith("Compiling ") ||
                line.trim().startsWith("Finished ") ||
                line.trim().startsWith("Downloaded ") ||
                line.trim().isEmpty()) {
                continue
            }

            // Detect code start marker
            if (!foundCodeStart && (line.contains("#![") || line.contains("extern crate") || line.contains("use "))) {
                foundCodeStart = true
            }

            if (foundCodeStart) {
                codeLines.add(line)
            }
        }

        return codeLines.joinToString("\n")
    }

    /**
     * Find the crate info that the file belongs to
     * Search upwards for the nearest directory containing Cargo.toml
     */
    private fun findCrateInfo(filePath: String, projectPath: String): CrateInfo {
        var currentDir = File(filePath).parentFile
        var foundCrateRoot: String? = null
        var foundPackageName: String? = null

        // Search upwards until finding a directory containing Cargo.toml
        while (currentDir != null && currentDir.path.startsWith(projectPath)) {
            val cargoToml = File(currentDir, "Cargo.toml")
            if (cargoToml.exists()) {
                // Only record the first (nearest) crate found
                if (foundCrateRoot == null) {
                    foundCrateRoot = currentDir.path
                    foundPackageName = parsePackageName(cargoToml)
                    LOG.info("Found crate at: $foundCrateRoot, package name: $foundPackageName")
                }
            }
            currentDir = currentDir.parentFile
        }

        // Check if project root is a workspace
        val rootCargoToml = File(projectPath, "Cargo.toml")
        val isWorkspace = rootCargoToml.exists() &&
                         rootCargoToml.readText().contains("[workspace]")

        if (isWorkspace) {
            LOG.info("Detected workspace project at root: $projectPath")
        }

        // If crate is found
        if (foundCrateRoot != null) {
            return CrateInfo(
                crateRoot = foundCrateRoot,
                packageName = foundPackageName,
                isWorkspace = isWorkspace
            )
        }

        // Fallback: use project root directory
        return CrateInfo(
            crateRoot = projectPath,
            packageName = null,
            isWorkspace = false
        )
    }

    /**
     * Parse package name from Cargo.toml
     */
    private fun parsePackageName(cargoToml: File): String? {
        try {
            val content = cargoToml.readText()

            // Match name = "xxx" in [package] section
            val packageNamePattern = Regex("""name\s*=\s*"([^"]+)"""")

            packageNamePattern.find(content)?.let {
                return it.groupValues[1]
            }
        } catch (e: Exception) {
            LOG.warn("Failed to parse Cargo.toml: ${cargoToml.path}", e)
        }
        return null
    }

    /**
     * Format expanded code with rustfmt
     * Fallback to raw content if rustfmt fails
     */
    private fun formatWithRustfmt(code: String): String {
        if (code.isBlank()) {
            return code
        }

        try {
            val commandLine = GeneralCommandLine().apply {
                exePath = "rustfmt"
                addParameter("--emit")
                addParameter("stdout")
            }

            val handler = OSProcessHandler(commandLine)
            val output = StringBuilder()
            val errors = StringBuilder()

            handler.addProcessListener(object : ProcessListener {
                override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
                    if (outputType == ProcessOutputTypes.STDOUT) {
                        output.append(event.text)
                    } else if (outputType == ProcessOutputTypes.STDERR) {
                        errors.append(event.text)
                    }
                }
            })

            handler.startNotify()

            // Write input to stdin
            val stdin = handler.process.outputStream
            stdin.write(code.toByteArray(Charsets.UTF_8))
            stdin.close()

            // Wait for process to complete (with timeout)
            handler.waitFor(10000)

            val exitCode = handler.exitCode ?: -1
            val formatted = output.toString()

            return if (exitCode == 0 && formatted.isNotBlank()) {
                LOG.info("✅ Successfully formatted code with rustfmt (${code.length} → ${formatted.length} bytes)")
                formatted
            } else {
                LOG.warn("⚠️ rustfmt failed (exit code: $exitCode), using raw content")
                if (errors.isNotEmpty()) {
                    LOG.warn("rustfmt error: ${errors.take(200)}")
                }
                code
            }
        } catch (e: Exception) {
            LOG.warn("⚠️ Failed to run rustfmt: ${e.message}, using raw content")
            return code
        }
    }

    /**
     * Remove redundant type paths to improve readability
     * Example: ::std::vec::Vec -> Vec, ::core::option::Option -> Option
     */
    private fun removeRedundantPaths(code: String): String {
        if (code.isBlank()) {
            return code
        }

        var result = code

        // Common standard library types and their full paths
        val redundantPaths = mapOf(
            // std types
            "::std::vec::Vec" to "Vec",
            "::std::string::String" to "String",
            "::std::collections::HashMap" to "HashMap",
            "::std::collections::HashSet" to "HashSet",
            "::std::collections::BTreeMap" to "BTreeMap",
            "::std::collections::BTreeSet" to "BTreeSet",
            "::std::boxed::Box" to "Box",
            "::std::rc::Rc" to "Rc",
            "::std::sync::Arc" to "Arc",
            "::std::cell::RefCell" to "RefCell",
            "::std::cell::Cell" to "Cell",

            // core types
            "::core::option::Option" to "Option",
            "::core::result::Result" to "Result",
            "::core::fmt::Debug" to "Debug",
            "::core::fmt::Display" to "Display",
            "::core::clone::Clone" to "Clone",
            "::core::copy::Copy" to "Copy",
            "::core::default::Default" to "Default",
            "::core::cmp::PartialEq" to "PartialEq",
            "::core::cmp::Eq" to "Eq",
            "::core::cmp::PartialOrd" to "PartialOrd",
            "::core::cmp::Ord" to "Ord",

            // alloc types
            "::alloc::vec::Vec" to "Vec",
            "::alloc::string::String" to "String",
            "::alloc::boxed::Box" to "Box",
            "::alloc::rc::Rc" to "Rc",
            "::alloc::sync::Arc" to "Arc"
        )

        // Replace each redundant path with simplified version
        for ((fullPath, simpleName) in redundantPaths) {
            // Use regex to ensure we're replacing complete paths, not partial matches
            // Match word boundaries to avoid replacing parts of other identifiers
            val pattern = Regex("\\b${Regex.escape(fullPath)}\\b")
            result = pattern.replace(result, simpleName)
        }

        LOG.info("✅ Removed redundant paths (${code.length} → ${result.length} bytes)")
        return result
    }

    /**
     * Crate information
     */
    private data class CrateInfo(
        val crateRoot: String,
        val packageName: String?,
        val isWorkspace: Boolean
    )
}
