# Project: PromptMate

## Overview
PromptMate is an IntelliJ IDEA plugin that helps developers manage and maintain project context for AI coding assistants. It automatically detects missing `CLAUDE.md` files in opened projects and prompts the user to create one via an IDE notification.

## Architecture

### Plugin Type
IntelliJ Platform Plugin (Java)

### Package Structure
- `org.promptmate.promptmate` — root package
- `org.promptmate.promptmate.startup` — startup activities run when a project opens

### Key Components
- **`ClaudeStartupActivity`** (`startup/ClaudeStartupActivity.java`): Implements `StartupActivity.DumbAware`. Runs on project open, checks if `CLAUDE.md` exists at the project root, and shows a dismissible notification with a one-click action to generate it from a template.

### Notification System
- Uses `NotificationGroupManager` with a named group `"PromptMate"`.
- The group must be registered in `plugin.xml` under `<extensions defaultExtensionNs="com.intellij">`.

### File Generation
- Template written via `Files.writeString` inside `ApplicationManager.getApplication().runWriteAction(...)`.
- After writing, the VFS is refreshed via `LocalFileSystem.getInstance().refreshAndFindFileByPath(...)` so the file appears immediately in the Project view.

## Development Guidelines
- All write operations to the filesystem must be wrapped in `runWriteAction`.
- UI interactions (notifications, dialogs) must be dispatched via `invokeLater`.
- Startup activities should implement `StartupActivity.DumbAware` to run during indexing.
- Failures in non-critical operations (e.g., file creation) should fail silently without crashing the IDE.
- Follow IntelliJ Platform SDK conventions for extension points and service registration.

## Key Files
| File | Purpose |
|------|---------|
| `src/main/java/org/promptmate/promptmate/startup/ClaudeStartupActivity.java` | Core startup logic: checks for and creates `CLAUDE.md` |
| `src/main/resources/META-INF/plugin.xml` | Plugin descriptor — registers startup activity, notification group, and extension points |
| `pom.xml` / `build.gradle` | Build configuration and IntelliJ Platform SDK dependency |

## Build & Run
- Open in IntelliJ IDEA.
- Use the **Run Plugin** Gradle/Maven task to launch a sandboxed IDE instance with the plugin installed.
- The plugin activates automatically on any project open.