package com.github.okayfine.crabpeek.expansion

import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import com.intellij.openapi.util.TextRange

/**
 * Infer the cargo target corresponding to current PSI element
 */
class TargetResolver(private val project: Project) {

    private val LOG = Logger.getInstance(TargetResolver::class.java)

    /**
     * Resolve expansion target from PSI element
     * @param element The PSI element at cursor/hover position
     * @param strictMode If true, only resolve macro elements (for hover). If false, fallback to file expansion (for manual trigger)
     */
    fun resolve(element: PsiElement, strictMode: Boolean = true): ExpansionTarget? {
        val containingFile = element.containingFile ?: return null
        val filePath = containingFile.virtualFile?.path ?: return null

        // Traverse up to find macro element
        var currentElement: PsiElement? = element
        var kind: ExpansionTarget.TargetKind? = null
        var targetElement: PsiElement? = null

        LOG.info("🔍 Starting resolve (strictMode=$strictMode) at element: ${element.javaClass.simpleName}, text: '${element.text.take(50)}'")

        // In strict mode (hover), only check 3 levels
        // In non-strict mode (manual), check more levels
        val maxLevels = if (strictMode) 3 else 10
        
        for (i in 0 until maxLevels) {
            if (currentElement == null) break

            LOG.debug("  Level $i: Checking ${currentElement.javaClass.simpleName}")
            // In non-strict mode, allow matching non-macro elements
            kind = determineKind(currentElement, allowNonMacro = !strictMode)
            if (kind != null) {
                targetElement = currentElement
                LOG.info("✅ Found ${kind.name} at level $i: ${currentElement.javaClass.simpleName}")
                break
            }

            currentElement = currentElement.parent
        }

        // If no specific macro found
        if (kind == null || targetElement == null) {
            if (strictMode) {
                // Strict mode (hover): return null
                LOG.debug("❌ No macro found in element hierarchy (strict mode)")
                return null
            } else {
                // Non-strict mode (manual trigger): fallback to expanding entire file
                LOG.info("⚠️ No specific macro found, falling back to file expansion")
                kind = ExpansionTarget.TargetKind.MOD
                targetElement = containingFile
            }
        }

        val range = targetElement.textRange ?: return null
        val context = inferContext(filePath)

        val id = ExpansionTarget.generateId(filePath, range, context)

        // Determine if module path is needed
        // 1. If it's src/lib.rs or src/main.rs, don't use itemPath (use --lib or --bin)
        // 2. If it's src/bin/xxx.rs, tests/, examples/, don't use itemPath (use --bin/--test/--example)
        // 3. If it's a submodule (like src/order_book/mod.rs), use module path
        val itemPath: String? = if (shouldUseModulePath(filePath, context)) {
            val modulePath = extractModulePath(targetElement, filePath)
            LOG.info("Using module path: $modulePath for file: $filePath")
            modulePath
        } else {
            LOG.info("Not using module path for file: $filePath, context: $context")
            null
        }

        return ExpansionTarget(
            id = id,
            kind = kind,
            filePath = filePath,
            range = range,
            targetContext = context,
            itemPath = itemPath
        )
    }

    private fun determineKind(element: PsiElement, allowNonMacro: Boolean = false): ExpansionTarget.TargetKind? {
        // In strict mode (hover): only match macros
        // In non-strict mode (manual): also match struct, enum, fn, etc.
        val elementClass = element.javaClass.simpleName
        val fullClassName = element.javaClass.name
        val fullText = element.text ?: ""
        
        LOG.debug("    Checking: class=$elementClass, fullClass=$fullClassName, textLen=${fullText.length}")

        // Check 1: Macro-related class names (always check)
        // RustRover uses class names like: RsMacroCall, RsMacroExpr, etc.
        if (elementClass.contains("Macro", ignoreCase = true) || 
            fullClassName.contains("Macro", ignoreCase = true)) {
            LOG.info("    ✅ Found macro by class name: $elementClass (fullClass=$fullClassName)")
            return ExpansionTarget.TargetKind.MACRO
        }

        // Check 2: Attribute macros (always check)
        // Includes: derive, test, tokio::main, cfg, async_trait, etc.
        if (elementClass.contains("Attr", ignoreCase = true) || 
            elementClass.contains("MetaItem", ignoreCase = true) ||
            elementClass.contains("OuterAttr", ignoreCase = true)) {
            // Only check small attributes to avoid matching large code blocks
            // Most attributes are under 200 chars
            if (fullText.length <= 200) {
                val trimmedText = fullText.trim()
                // Check if it's an attribute (starts with #[)
                // Pattern: #[identifier] or #[identifier(...)] or #[path::to::identifier]
                if (trimmedText.startsWith("#[")) {
                    LOG.info("    ✅ Found attribute macro: $elementClass, text='${fullText.take(50)}'")
                    return ExpansionTarget.TargetKind.MACRO
                } else {
                    LOG.debug("    Attribute element but doesn't start with #[: $elementClass")
                }
            } else {
                LOG.debug("    Attribute element too large (${fullText.length} chars): $elementClass")
            }
        }

        // Check 3: Function-like macros by text pattern (always check, for small elements)
        // Pattern: println!(...), vec![...], assert!{...}, etc.
        // Only check very small elements to avoid matching parent containers
        if (fullText.length in 1..150) {
            val trimmedText = fullText.trim()
            // Match: identifier!(, identifier![, identifier!{
            // Must be at the start to ensure it's the macro itself, not a parent containing it
            val functionMacroPattern = Regex("""^[\w:]+!\s*[\[({]""")
            if (functionMacroPattern.find(trimmedText) != null) {
                LOG.info("    ✅ Found function-like macro by pattern: $elementClass, text='${trimmedText.take(50)}'")
                return ExpansionTarget.TargetKind.MACRO
            }
        }

        // Check 4: Non-macro elements (only in non-strict mode)
        if (allowNonMacro) {
            val text = fullText.take(200)
            
            return when {
                elementClass.contains("Struct") || text.matches(Regex(".*\\bstruct\\s+\\w+.*", RegexOption.DOT_MATCHES_ALL)) ->
                    ExpansionTarget.TargetKind.STRUCT

                elementClass.contains("Enum") || text.matches(Regex(".*\\benum\\s+\\w+.*", RegexOption.DOT_MATCHES_ALL)) ->
                    ExpansionTarget.TargetKind.ENUM

                elementClass.contains("Function") || elementClass.contains("Fn") ||
                    text.matches(Regex(".*\\bfn\\s+\\w+.*", RegexOption.DOT_MATCHES_ALL)) ->
                    ExpansionTarget.TargetKind.FN

                elementClass.contains("Trait") || text.matches(Regex(".*\\btrait\\s+\\w+.*", RegexOption.DOT_MATCHES_ALL)) ->
                    ExpansionTarget.TargetKind.TRAIT

                elementClass.contains("Impl") || text.matches(Regex(".*\\bimpl\\s+.*", RegexOption.DOT_MATCHES_ALL)) ->
                    ExpansionTarget.TargetKind.IMPL

                elementClass.contains("Mod") || text.matches(Regex(".*\\bmod\\s+\\w+.*", RegexOption.DOT_MATCHES_ALL)) ->
                    ExpansionTarget.TargetKind.MOD

                else -> null
            }
        }

        LOG.debug("    ❌ No macro in: $elementClass")
        return null
    }

    private fun inferContext(filePath: String): ExpansionTarget.TargetContext {
        return when {
            filePath.contains("/tests/") -> ExpansionTarget.TargetContext.TEST
            filePath.contains("/examples/") -> ExpansionTarget.TargetContext.EXAMPLE
            filePath.contains("/bin/") || filePath.endsWith("/src/main.rs") -> ExpansionTarget.TargetContext.BIN
            else -> ExpansionTarget.TargetContext.LIB
        }
    }

    /**
     * Determine if module path should be used instead of --lib/--bin parameters
     *
     * Returns true when:
     * - File is a submodule in lib (not src/lib.rs)
     *
     * Returns false when:
     * - src/lib.rs → use --lib
     * - src/main.rs → use --bin
     * - src/bin/xxx.rs → use --bin xxx
     * - tests/xxx.rs → use --test xxx
     * - examples/xxx.rs → use --example xxx
     */
    private fun shouldUseModulePath(filePath: String, context: ExpansionTarget.TargetContext): Boolean {
        // For BIN/TEST/EXAMPLE, use corresponding parameter, don't use module path
        if (context != ExpansionTarget.TargetContext.LIB) {
            return false
        }

        // For LIB context, check if it's root file
        // If it's src/lib.rs, don't use module path
        if (filePath.endsWith("/src/lib.rs")) {
            return false
        }

        // Other LIB files (submodules) use module path
        return true
    }

    /**
     * Extract module path of element
     *
     * Note: We expand entire module (file), not specific type
     * Because `cargo expand module::Type` only outputs type definition, not impl from derive macros
     *
     * Example: any element in types/inner.rs -> "types::inner"
     *
     * If expanding entire file (targetElement is PsiFile), return null
     */
    private fun extractItemPath(element: PsiElement, filePath: String, kind: ExpansionTarget.TargetKind): String? {
        // If it's entire file, don't return itemPath (let cargo expand expand entire file)
        if (element is com.intellij.psi.PsiFile) {
            LOG.info("Element is PsiFile, expanding entire file")
            return null
        }

        // Extract module path from file path
        val modulePath = extractModulePath(element, filePath)
        if (modulePath == null) {
            LOG.warn("Cannot extract module path from: $filePath")
            return null
        }

        // If module path is empty (file is in src/ root), return null
        // Let cargo expand use --lib or --bin parameter
        if (modulePath.isEmpty()) {
            LOG.info("File is at crate root, using target context instead of item path")
            return null
        }

        // Return module path (without specific type name)
        // This way can expand entire module, including all impl blocks from derive macros
        LOG.info("Extracted module path: $modulePath from file: $filePath")

        return modulePath
    }

    /**
     * Extract module path from PSI element
     *
     * Uses PSI API (crateRelativePath) for accurate module path resolution,
     * falls back to file path parsing if PSI API is unavailable.
     *
     * Example: element in types/inner.rs -> "types::inner"
     * Example: element in lib.rs -> ""
     * Example: element in order_book/mod.rs -> "order_book"
     */
    private fun extractModulePath(element: PsiElement, filePath: String): String? {
        // Strategy 1: Use PSI API (most accurate, handles #[path] attributes)
        val psiPath = extractModulePathFromPsi(element)
        if (psiPath != null) {
            LOG.info("✅ Extracted module path from PSI API: '$psiPath'")
            return psiPath
        }

        // Strategy 2: Fallback to file path parsing
        LOG.info("⚠️ PSI API unavailable, falling back to file path parsing")
        return extractModulePathFromFilePath(filePath)
    }

    /**
     * Extract module path using Rust PSI API (via reflection)
     *
     * Uses RustRover's built-in Rust PSI API to get crateRelativePath.
     * This method uses reflection to access the API dynamically at runtime,
     * avoiding compile-time dependency on Rust plugin classes.
     *
     * Handles #[path] attributes and non-standard module structures correctly.
     */
    private fun extractModulePathFromPsi(element: PsiElement): String? {
        try {
            // Try to find element with crateRelativePath property
            var current: PsiElement? = element

            // Search up to 5 levels in element hierarchy
            for (i in 0 until 5) {
                if (current == null) break

                // Try to access crateRelativePath via reflection
                val path = getCrateRelativePath(current)
                if (path != null) {
                    LOG.info("✅ Found crateRelativePath from ${current.javaClass.simpleName}: '$path'")
                    return path
                }

                current = current.parent
            }

            // Also try containingFile
            val containingFile = element.containingFile
            if (containingFile != null) {
                val path = getCrateRelativePath(containingFile)
                if (path != null) {
                    LOG.info("✅ Found crateRelativePath from containing file: '$path'")
                    return path
                }
            }

            LOG.debug("No crateRelativePath property found in element hierarchy")
            return null

        } catch (e: Exception) {
            LOG.warn("Failed to extract module path from PSI: ${e.message}")
            return null
        }
    }

    /**
     * Get crateRelativePath property from element using reflection
     *
     * RustRover's Rust PSI elements (RsQualifiedNamedElement) have a crateRelativePath property.
     * We access it via reflection to avoid compile-time dependency.
     */
    private fun getCrateRelativePath(element: PsiElement): String? {
        try {
            // Check if element's class name indicates it's a Rust element
            val className = element.javaClass.name
            if (!className.contains("Rs") && !className.contains("rust", ignoreCase = true)) {
                return null
            }

            // Try to get crateRelativePath via Kotlin property
            val kClass = element::class
            val property = kClass.members.find { it.name == "crateRelativePath" }
            if (property != null) {
                val value = property.call(element)
                if (value is String && value.isNotEmpty()) {
                    LOG.debug("Got crateRelativePath via Kotlin reflection: '$value'")
                    return value
                }
                // Empty string means root module
                if (value is String && value.isEmpty()) {
                    LOG.debug("Got empty crateRelativePath (root module)")
                    return ""
                }
            }

            // Try to get crateRelativePath via Java method
            val method = element.javaClass.methods.find {
                it.name == "getCrateRelativePath" || it.name == "crateRelativePath"
            }
            if (method != null) {
                val value = method.invoke(element)
                if (value is String && value.isNotEmpty()) {
                    LOG.debug("Got crateRelativePath via Java reflection: '$value'")
                    return value
                }
                if (value is String && value.isEmpty()) {
                    LOG.debug("Got empty crateRelativePath (root module)")
                    return ""
                }
            }

            return null

        } catch (e: Exception) {
            LOG.debug("Failed to get crateRelativePath from ${element.javaClass.simpleName}: ${e.message}")
            return null
        }
    }

    /**
     * Extract module path from file path (fallback method)
     * Example: /path/to/server/src/types/inner.rs -> "types::inner"
     * Example: /path/to/server/src/lib.rs -> ""
     * Example: /path/to/server/src/order_book/mod.rs -> "order_book"
     */
    private fun extractModulePathFromFilePath(filePath: String): String? {
        // Find src/ directory
        val srcIndex = filePath.lastIndexOf("/src/")
        if (srcIndex == -1) return null

        // Extract path after src/
        val pathAfterSrc = filePath.substring(srcIndex + 5)  // +5 to skip "/src/"

        // Remove .rs extension
        val pathWithoutExtension = pathAfterSrc.removeSuffix(".rs")

        // Check if it's root module file (lib.rs or main.rs)
        if (pathWithoutExtension == "lib" || pathWithoutExtension == "main") {
            return ""
        }

        // Check if it's mod.rs
        if (pathWithoutExtension.endsWith("/mod")) {
            // src/order_book/mod.rs -> order_book
            val withoutMod = pathWithoutExtension.removeSuffix("/mod")
            return withoutMod.replace("/", "::")
        }

        // Normal file: src/types/inner.rs -> types::inner
        return pathWithoutExtension.replace("/", "::")
    }

    /**
     * Extract name from PSI element
     * Example: "struct InnerL4Order" -> "InnerL4Order"
     */
    private fun extractItemName(element: PsiElement, kind: ExpansionTarget.TargetKind): String? {
        // Only take first 500 characters for matching (element name usually at the front)
        val text = element.text.take(500)

        // Use different regex to extract name based on kind
        // Use MULTILINE mode to ensure ^ matches start of each line
        val pattern = when (kind) {
            ExpansionTarget.TargetKind.STRUCT -> {
                // Match: pub(crate) struct Name or struct Name or pub struct Name
                Regex("""(?:^|[\s\n])(?:pub(?:\([^)]*\))?\s+)?struct\s+([A-Z]\w*)""", RegexOption.MULTILINE)
            }
            ExpansionTarget.TargetKind.ENUM -> {
                Regex("""(?:^|[\s\n])(?:pub(?:\([^)]*\))?\s+)?enum\s+([A-Z]\w*)""", RegexOption.MULTILINE)
            }
            ExpansionTarget.TargetKind.FN -> {
                Regex("""(?:^|[\s\n])(?:pub(?:\([^)]*\))?\s+)?fn\s+(\w+)""", RegexOption.MULTILINE)
            }
            ExpansionTarget.TargetKind.TRAIT -> {
                Regex("""(?:^|[\s\n])(?:pub(?:\([^)]*\))?\s+)?trait\s+([A-Z]\w*)""", RegexOption.MULTILINE)
            }
            ExpansionTarget.TargetKind.IMPL -> {
                // impl block might be "impl Foo" or "impl Trait for Foo"
                // Try to extract type name
                val implForPattern = Regex("""impl\s+.*\s+for\s+([A-Z]\w*)""")
                implForPattern.find(text)?.let {
                    return it.groupValues[1]
                }
                val implPattern = Regex("""impl\s+([A-Z]\w*)""")
                implPattern.find(text)?.let {
                    return it.groupValues[1]
                }
                return null
            }
            ExpansionTarget.TargetKind.MOD -> {
                Regex("""(?:^|[\s\n])(?:pub(?:\([^)]*\))?\s+)?mod\s+(\w+)""", RegexOption.MULTILINE)
            }
            ExpansionTarget.TargetKind.MACRO -> {
                // Macro might be derive or macro invocation
                // For now return null, let cargo expand expand entire file
                return null
            }
        }

        val match = pattern.find(text)
        val name = match?.groupValues?.get(1)

        // Validate if extracted name is reasonable
        // Rust type names usually at least 3 characters
        if (name != null && name.length < 3) {
            LOG.warn("Extracted name too short: '$name', treating as invalid")
            return null
        }

        LOG.info("Extracted item name: '$name' from element class: ${element.javaClass.simpleName}, text preview: ${text.take(100)}")

        return name
    }

    /**
     * Extract target name from file path
     * Example: src/bin/example_client.rs -> example_client
     */
    fun extractTargetName(filePath: String): String? {
        // Match src/bin/xxx.rs
        val binPattern = Regex(".*/src/bin/([^/]+)\\.rs$")
        binPattern.find(filePath)?.let {
            return it.groupValues[1]
        }

        // Match examples/xxx.rs
        val examplePattern = Regex(".*/examples/([^/]+)\\.rs$")
        examplePattern.find(filePath)?.let {
            return it.groupValues[1]
        }

        // Match tests/xxx.rs
        val testPattern = Regex(".*/tests/([^/]+)\\.rs$")
        testPattern.find(filePath)?.let {
            return it.groupValues[1]
        }

        return null
    }
}
