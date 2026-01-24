package com.github.okayfine.crabpeek.expansion

/**
 * Expansion error classification and message mapping
 */
object ExpansionErrorMapper {

    enum class ErrorCategory {
        MISSING_TOOL,
        SYNTAX_ERROR,
        DEPENDENCY_ERROR,
        PERMISSION_ERROR,
        COMPILATION_ERROR,
        CONFIGURATION_ERROR,
        UNKNOWN
    }

    data class ErrorInfo(
        val category: ErrorCategory,
        val userMessage: String,
        val guidance: String?
    )

    fun classify(stderr: String): ErrorInfo {
        return when {
            // Missing tool
            stderr.contains("cargo-expand") && stderr.contains("not found") -> {
                ErrorInfo(
                    category = ErrorCategory.MISSING_TOOL,
                    userMessage = "cargo-expand is not installed",
                    guidance = "Install with: cargo install cargo-expand"
                )
            }

            // Syntax errors
            stderr.contains("error: expected") ||
            stderr.contains("unexpected token") ||
            stderr.contains("error: this file contains an unclosed delimiter") -> {
                ErrorInfo(
                    category = ErrorCategory.SYNTAX_ERROR,
                    userMessage = "Expansion failed: fix syntax errors first",
                    guidance = "Check your code for syntax errors and fix them before expanding"
                )
            }

            // Dependency errors
            stderr.contains("error: no matching package named") ||
            stderr.contains("failed to resolve") ||
            stderr.contains("can't find crate") -> {
                ErrorInfo(
                    category = ErrorCategory.DEPENDENCY_ERROR,
                    userMessage = "Dependency resolution failed",
                    guidance = "Run 'cargo check' to resolve dependencies first"
                )
            }

            // Permission errors (macOS sandbox, tmpdir)
            stderr.contains("Permission denied") ||
            stderr.contains("Operation not permitted") -> {
                ErrorInfo(
                    category = ErrorCategory.PERMISSION_ERROR,
                    userMessage = "Permission denied",
                    guidance = "Check file permissions or try closing and reopening RustRover"
                )
            }

            // Generic compilation errors
            stderr.contains("could not compile") ||
            stderr.contains("error: aborting due to") ||
            stderr.contains("error[E") -> {
                ErrorInfo(
                    category = ErrorCategory.COMPILATION_ERROR,
                    userMessage = "Expansion failed: fix compilation errors first",
                    guidance = "Fix all compilation errors before expanding macros"
                )
            }

            // Configuration errors
            stderr.contains("Cargo.toml") && stderr.contains("not found") -> {
                ErrorInfo(
                    category = ErrorCategory.CONFIGURATION_ERROR,
                    userMessage = "Not a Cargo project",
                    guidance = "Make sure you're in a Rust project directory with Cargo.toml"
                )
            }

            // Unknown errors
            else -> {
                ErrorInfo(
                    category = ErrorCategory.UNKNOWN,
                    userMessage = "Expansion failed",
                    guidance = "Check the error details for more information"
                )
            }
        }
    }
}
