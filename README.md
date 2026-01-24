# CrabPeek

![Build](https://github.com/okayfine996/CrabPeek/workflows/Build/badge.svg)
[![Version](https://img.shields.io/jetbrains/plugin/v/29899.svg)](https://plugins.jetbrains.com/plugin/29899)
[![Downloads](https://img.shields.io/jetbrains/plugin/d/29899.svg)](https://plugins.jetbrains.com/plugin/29899)

## Overview
CrabPeek is a Rust macro expansion viewer for RustRover. It expands macros via an intention action and presents the result in a new editor tab, with hover previews for quick inspection.

<!-- Plugin description -->
**CrabPeek** - Macro Expansion Viewer for RustRover

Expand Rust macros directly in RustRover and inspect results in a dedicated editor tab. Hover provides cached previews, and failures come with clear guidance.

**Features:**
- In-editor macro expansion via intention action (Alt+Enter)
- Result display in a new editor tab
- Cached hover preview of expansions
- Actionable error feedback and guidance
- Settings UI for customization
- Supports workspace and multi-binary projects

**Requirements:**
- RustRover IDE (only)
- cargo-expand (`cargo install cargo-expand`)

**Usage:**
1. Place the caret on a Rust macro.
2. Press Alt+Enter and choose "Show Macro Expansion".
3. Review the expanded output in the new tab or via hover preview.

To keep everything working, do not remove `<!-- ... -->` sections.
<!-- Plugin description end -->

## Installation

- Using the IDE built-in plugin system:

  <kbd>Settings/Preferences</kbd> > <kbd>Plugins</kbd> > <kbd>Marketplace</kbd> > <kbd>Search for "CrabPeek"</kbd> >
  <kbd>Install</kbd>

- Using JetBrains Marketplace:

  Go to [JetBrains Marketplace](https://plugins.jetbrains.com/plugin/29899) and install it by clicking the <kbd>Install to ...</kbd> button in case your IDE is running.

  You can also download the [latest release](https://plugins.jetbrains.com/plugin/29899/versions) from JetBrains Marketplace and install it manually using
  <kbd>Settings/Preferences</kbd> > <kbd>Plugins</kbd> > <kbd>⚙️</kbd> > <kbd>Install plugin from disk...</kbd>

- Manually:

  Download the [latest release](https://github.com/okayfine996/CrabPeek/releases/latest) and install it manually using
  <kbd>Settings/Preferences</kbd> > <kbd>Plugins</kbd> > <kbd>⚙️</kbd> > <kbd>Install plugin from disk...</kbd>


## License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.

---

Plugin based on the [IntelliJ Platform Plugin Template][template].

[template]: https://github.com/JetBrains/intellij-platform-plugin-template
[docs:plugin-description]: https://plugins.jetbrains.com/docs/intellij/plugin-user-experience.html#plugin-description-and-presentation
