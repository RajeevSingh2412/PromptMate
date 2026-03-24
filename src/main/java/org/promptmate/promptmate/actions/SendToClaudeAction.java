package org.promptmate.promptmate.actions;

import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import com.intellij.ui.content.Content;
import org.jetbrains.annotations.NotNull;
import org.promptmate.promptmate.toolwindow.ClaudePanel;

public class SendToClaudeAction extends AnAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Editor editor = e.getData(CommonDataKeys.EDITOR);
        Project project = e.getProject();
        if (editor == null || project == null) return;

        String selectedText = editor.getSelectionModel().getSelectedText();
        if (selectedText == null || selectedText.isEmpty()) return;

        ToolWindow toolWindow = ToolWindowManager.getInstance(project).getToolWindow("PromptMate");
        if (toolWindow == null) return;

        final String text = selectedText;
        toolWindow.show(() -> {
            Content content = toolWindow.getContentManager().getSelectedContent();
            if (content != null && content.getComponent() instanceof ClaudePanel claudePanel) {
                claudePanel.setInputText(text);
            }
        });
    }

    @Override
    public void update(@NotNull AnActionEvent e) {
        Editor editor = e.getData(CommonDataKeys.EDITOR);
        boolean hasSelection = editor != null && editor.getSelectionModel().hasSelection();
        e.getPresentation().setEnabled(hasSelection);
    }
}
