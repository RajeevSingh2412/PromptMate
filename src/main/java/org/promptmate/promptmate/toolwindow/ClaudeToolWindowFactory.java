package org.promptmate.promptmate.toolwindow;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import org.jetbrains.annotations.NotNull;

import java.awt.Dimension;

public class ClaudeToolWindowFactory implements ToolWindowFactory {

    @Override
    public void createToolWindowContent(@NotNull Project project, @NotNull ToolWindow toolWindow) {
        ClaudePanel panel = new ClaudePanel(project);
        Content content = ContentFactory.getInstance().createContent(panel, "", false);
        toolWindow.getContentManager().addContent(content);
        // Set a comfortable default width when the tool window is first opened.
        // IntelliJ respects this on the initial render; the user can resize afterwards.
        toolWindow.getComponent().setPreferredSize(
                new Dimension(480, toolWindow.getComponent().getPreferredSize().height));
    }
}
