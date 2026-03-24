package org.promptmate.promptmate.startup;

import com.intellij.notification.Notification;
import com.intellij.notification.NotificationAction;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.startup.StartupActivity;
import com.intellij.openapi.vfs.LocalFileSystem;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class ClaudeStartupActivity implements StartupActivity.DumbAware {

    @Override
    public void runActivity(@NotNull Project project) {
        String basePath = project.getBasePath();
        if (basePath == null) return;

        File claudeMd = new File(basePath, "CLAUDE.md");
        if (claudeMd.exists()) return;

        ApplicationManager.getApplication().invokeLater(() -> {
            Notification notification = NotificationGroupManager.getInstance()
                    .getNotificationGroup("PromptMate")
                    .createNotification(
                            "PromptMate",
                            "No CLAUDE.md found in this project. Would you like to create one?",
                            NotificationType.INFORMATION
                    );

            notification.addAction(new NotificationAction("Create CLAUDE.md") {
                @Override
                public void actionPerformed(@NotNull AnActionEvent e, @NotNull Notification n) {
                    createClaudeMd(project, basePath);
                    n.expire();
                }
            });

            notification.notify(project);
        });
    }

    private void createClaudeMd(Project project, String basePath) {
        String template = "# Project: " + project.getName() + "\n\n"
                + "## Overview\n<!-- Describe your project here -->\n\n"
                + "## Architecture\n<!-- Key architectural decisions and patterns -->\n\n"
                + "## Development Guidelines\n<!-- Coding standards, naming conventions -->\n\n"
                + "## Key Files\n<!-- Important files and their purposes -->\n";

        ApplicationManager.getApplication().runWriteAction(() -> {
            try {
                Path path = Path.of(basePath, "CLAUDE.md");
                Files.writeString(path, template, StandardCharsets.UTF_8);
                LocalFileSystem.getInstance().refreshAndFindFileByPath(path.toString());
            } catch (IOException ex) {
                // Silently fail — non-critical
            }
        });
    }
}
