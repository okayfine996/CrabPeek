package com.github.okayfine.crabpeek.startup

import com.github.okayfine.crabpeek.expansion.TempDirChecker
import com.github.okayfine.crabpeek.expansion.ToolchainChecker
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity

/**
 * Project startup activity: Check temp directory permissions and cargo-expand installation
 */
class MyProjectActivity : ProjectActivity {

    private val LOG = Logger.getInstance(MyProjectActivity::class.java)

    override suspend fun execute(project: Project) {
        LOG.info("=== CrabPeek Plugin Startup ===")

        // Check cargo installation first
        val cargoCheck = ToolchainChecker.checkCargo(project)
        when (cargoCheck) {
            is ToolchainChecker.CheckResult.Available -> {
                LOG.info("✅ cargo is installed")

                // If cargo is available, check cargo-expand
                val cargoExpandCheck = ToolchainChecker.checkCargoExpand(project)
                when (cargoExpandCheck) {
                    is ToolchainChecker.CheckResult.Available -> {
                        LOG.info("✅ cargo-expand is installed")
                    }
                    is ToolchainChecker.CheckResult.Missing -> {
                        LOG.warn("⚠️ cargo-expand not found")
                        LOG.warn("")
                        LOG.warn("To use CrabPeek, you need to install cargo-expand:")
                        LOG.warn("  ${cargoExpandCheck.guidance}")
                        LOG.warn("")
                    }
                }
            }
            is ToolchainChecker.CheckResult.Missing -> {
                LOG.warn("⚠️ cargo not found")
                LOG.warn("")
                LOG.warn("CrabPeek requires Rust toolchain (cargo) to be installed:")
                LOG.warn("  ${cargoCheck.guidance}")
                LOG.warn("")
                LOG.warn("After installing Rust, you also need to install cargo-expand:")
                LOG.warn("  cargo install cargo-expand")
                LOG.warn("")
            }
        }

        // Check system temp directory availability
        val isTmpDirAvailable = TempDirChecker.isSystemTmpDirAvailable()

        if (!isTmpDirAvailable) {
            LOG.warn("⚠️ System temp directory not available for subprocesses")
            LOG.warn("")
            LOG.warn("This affects:")
            LOG.warn("  • CrabPeek's 'Show Macro Expansion': ✅ Will work (handles TMPDIR automatically)")
            LOG.warn("  • RustRover's 'Show expanded macro': ❌ May fail with permission errors")
            LOG.warn("")
            LOG.warn("Recommendation:")
            LOG.warn("  Use CrabPeek's 'Show Macro Expansion' instead of RustRover's built-in feature")
            LOG.warn("  (Press Alt+Enter on a macro, then select 'Show Macro Expansion')")
        } else {
            LOG.info("✅ System temp directory is available")
            LOG.info("Both CrabPeek and RustRover's cargo expand should work correctly")
        }

        LOG.info("=== Startup Complete ===")
    }
}