package com.github.okayfine.crabpeek.expansion

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.openapi.diagnostic.Logger
import java.io.File
import java.nio.file.Files

/**
 * Check if system temp directory is available
 * Only use project directory as fallback when there's no permission
 */
object TempDirChecker {

    private val LOG = Logger.getInstance(TempDirChecker::class.java)

    // Cache check result to avoid repeated checks
    @Volatile
    private var systemTmpDirAvailable: Boolean? = null

    /**
     * Check if system temp directory is writable
     *
     * Strategy 1: Test file creation in Java process
     * Strategy 2: Test file creation in subprocess (more accurate, since cargo expand runs as subprocess)
     *
     * @return true if system temp directory is available, false if fallback is needed
     */
    fun isSystemTmpDirAvailable(): Boolean {
        // Use cached result
        systemTmpDirAvailable?.let {
            LOG.info("Using cached temp dir check result: available=$it")
            return it
        }

        return try {
            // Get system temp directory
            val tmpDir = System.getProperty("java.io.tmpdir")
            if (tmpDir.isNullOrEmpty()) {
                LOG.warn("System temp dir (java.io.tmpdir) is not set")
                cacheResult(false)
                return false
            }

            LOG.info("Checking system temp dir: $tmpDir")

            val tmpFile = File(tmpDir)
            if (!tmpFile.exists()) {
                LOG.warn("System temp dir does not exist: $tmpDir")
                cacheResult(false)
                return false
            }

            // Step 1: Test in current process
            LOG.info("Step 1: Testing in current process (Java/IDE)")
            val testInCurrentProcess = try {
                val testFile = File.createTempFile("cargo-expand", ".tmp", tmpFile)
                LOG.info("  Created test file: ${testFile.absolutePath}")
                testFile.writeText("test")
                val content = testFile.readText()
                testFile.delete()

                if (content == "test") {
                    LOG.info("  ✅ Current process can write to temp dir")
                    true
                } else {
                    LOG.warn("  ❌ Current process read/write test failed")
                    false
                }
            } catch (e: Exception) {
                LOG.warn("  ❌ Current process test failed: ${e.javaClass.simpleName}: ${e.message}")
                false
            }

            if (!testInCurrentProcess) {
                LOG.warn("Current process cannot access temp dir, will use project directory")
                cacheResult(false)
                return false
            }

            // Step 2: Test in subprocess (more accurate, since cargo expand also runs as subprocess)
            LOG.info("Step 2: Testing in subprocess (simulating cargo expand)")
            val testInSubprocess = testSubprocessAccess(tmpDir)

            if (testInSubprocess) {
                LOG.info("✅ System temp dir is AVAILABLE (both current process and subprocess)")
                cacheResult(true)
                true
            } else {
                LOG.warn("❌ Subprocess cannot access temp dir (sandbox restriction)")
                LOG.warn("Will use project directory as fallback")
                cacheResult(false)
                false
            }
        } catch (e: Exception) {
            LOG.warn("❌ Failed to check system temp dir availability: ${e.javaClass.simpleName}: ${e.message}")
            LOG.warn("Will use project directory as fallback")
            cacheResult(false)
            false
        }
    }

    /**
     * Test temp directory access in subprocess
     * This more accurately reflects the actual permissions of cargo expand
     */
    private fun testSubprocessAccess(tmpDir: String): Boolean {
        return try {
            // Generate test file path
            val testFilePath = File(tmpDir, "cargo-expand-test-${System.currentTimeMillis()}.tmp").absolutePath

            // Use touch command to create file (in subprocess)
            val touchCmd = GeneralCommandLine().apply {
                exePath = "touch"
                addParameter(testFilePath)
            }

            LOG.info("  Executing subprocess: touch $testFilePath")
            val touchHandler = CapturingProcessHandler(touchCmd)
            val touchResult = touchHandler.runProcess(5000) // 5 second timeout

            if (touchResult.exitCode != 0) {
                LOG.warn("  ❌ Subprocess 'touch' failed: ${touchResult.stderr}")
                return false
            }

            LOG.info("  ✅ Subprocess successfully created file")

            // Cleanup test file
            try {
                val cleanupCmd = GeneralCommandLine().apply {
                    exePath = "rm"
                    addParameter("-f")
                    addParameter(testFilePath)
                }
                val cleanupHandler = CapturingProcessHandler(cleanupCmd)
                cleanupHandler.runProcess(2000)
                LOG.info("  Cleaned up test file")
            } catch (e: Exception) {
                LOG.warn("  Failed to cleanup test file: ${e.message}")
            }

            true
        } catch (e: Exception) {
            LOG.warn("  ❌ Subprocess test failed: ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }

    /**
     * Get the temp directory that should be used
     * @param projectPath Project root directory (fallback option)
     * @return Temp directory path, returns null to use system default
     */
    fun getTemporaryDir(projectPath: String): String? {
        return if (isSystemTmpDirAvailable()) {
            // System temp dir is available, return null (don't set TMPDIR, let cargo expand use system default)
            LOG.info("System temp dir is available, not setting TMPDIR")
            null
        } else {
            // System temp dir not available, use project directory as fallback
            // Create target/cargo-expand directory if it doesn't exist
            val fallbackDir = File(projectPath, "target/cargo-expand")
            try {
                if (!fallbackDir.exists()) {
                    fallbackDir.mkdirs()
                    LOG.info("Created fallback temp directory: ${fallbackDir.absolutePath}")
                }
                LOG.warn("System temp dir not available, setting TMPDIR to: ${fallbackDir.absolutePath}")
                fallbackDir.absolutePath
            } catch (e: Exception) {
                LOG.error("Failed to create fallback temp directory: ${e.message}")
                // Fallback to project root if directory creation fails
                LOG.warn("Using project root as last resort: $projectPath")
                projectPath
            }
        }
    }

    /**
     * Cache check result
     */
    private fun cacheResult(available: Boolean) {
        systemTmpDirAvailable = available
    }

    /**
     * Clear cache (for testing or re-checking)
     */
    fun clearCache() {
        systemTmpDirAvailable = null
    }
}
