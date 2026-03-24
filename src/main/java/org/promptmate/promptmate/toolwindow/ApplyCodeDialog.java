package org.promptmate.promptmate.toolwindow;

import com.intellij.diff.DiffManager;
import com.intellij.diff.DiffRequestFactory;
import com.intellij.diff.merge.MergeRequest;
import com.intellij.diff.merge.MergeResult;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.Editor;
import com.intellij.openapi.fileChooser.FileChooserFactory;
import com.intellij.openapi.fileChooser.FileSaverDescriptor;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.VirtualFileWrapper;
import com.intellij.ui.components.JBScrollPane;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Dispatches a code block to the right file:
 *
 *  - If the block has a ### File: path header → resolve that file in the project
 *      • exists   → open IntelliJ's 3-panel merge view for that file
 *      • new file → ask permission, create it, open it
 *      • delete   → ask permission, delete it
 *  - No path → fall back to the currently active editor
 *  - No editor at all → save-to-file / copy-to-clipboard dialog
 */
public class ApplyCodeDialog extends DialogWrapper {

    private final Project   project;
    private final CodeBlock block;

    public ApplyCodeDialog(Project project, CodeBlock block) {
        super(project, true);
        this.project = project;
        this.block   = block;
        setTitle("Apply Changes \u2014 PromptMate");
        setOKButtonText("Save to File\u2026");
        init();
    }

    // -------------------------------------------------------------------------
    // Main dispatch
    // -------------------------------------------------------------------------

    @Override
    public void show() {
        // Delete directive
        if ("\u0000DELETE".equals(block.content)) {
            handleDelete();
            return;
        }

        if (block.hasFilePath()) {
            handleFilePathBlock();
        } else {
            // No path given — target the active editor
            Editor      editor = activeEditor();
            VirtualFile vf     = editor != null
                    ? FileDocumentManager.getInstance().getFile(editor.getDocument()) : null;
            if (vf != null && vf.isWritable()) {
                showMergeView(vf);
            } else {
                super.show(); // fallback: save / copy dialog
            }
        }
    }

    // -------------------------------------------------------------------------
    // Routing by file path
    // -------------------------------------------------------------------------

    private void handleFilePathBlock() {
        String      rel      = block.filePath.trim();
        VirtualFile existing = resolveInProject(rel);

        if (existing != null) {
            // File already exists — show 3-panel merge
            showMergeView(existing);
        } else {
            // New file — confirm before creating
            int choice = JOptionPane.showConfirmDialog(
                    null,
                    "<html>Claude wants to create a new file:<br><b>" + rel + "</b><br><br>Create it?</html>",
                    "PromptMate \u2014 Create File",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.QUESTION_MESSAGE
            );
            if (choice == JOptionPane.YES_OPTION) {
                createNewFile(rel);
            }
        }
    }

    private void handleDelete() {
        String      rel  = block.filePath != null ? block.filePath.trim() : "";
        VirtualFile file = resolveInProject(rel);
        if (file == null) {
            JOptionPane.showMessageDialog(null,
                    "File not found: " + rel, "PromptMate", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int choice = JOptionPane.showConfirmDialog(
                null,
                "<html>Claude wants to delete:<br><b>" + rel + "</b><br><br>Delete it?</html>",
                "PromptMate \u2014 Delete File",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );
        if (choice == JOptionPane.YES_OPTION) {
            WriteCommandAction.runWriteCommandAction(project, "Delete File", null, (Runnable) () -> {
                try {
                    file.delete(this);
                } catch (IOException ex) {
                    JOptionPane.showMessageDialog(null,
                            "Delete failed: " + ex.getMessage(), "PromptMate", JOptionPane.ERROR_MESSAGE);
                }
            });
        }
    }

    // -------------------------------------------------------------------------
    // 3-panel merge view
    // -------------------------------------------------------------------------

    private void showMergeView(VirtualFile vf) {
        // Ensure the file is visible in the editor
        FileEditorManager.getInstance(project).openFile(vf, true);

        Document doc = FileDocumentManager.getInstance().getDocument(vf);
        if (doc == null) { copyAndWarn("Could not open document: " + vf.getPath()); return; }

        // Flush in-memory edits to VFS before opening merge
        FileDocumentManager.getInstance().saveDocument(doc);

        String original = doc.getText();
        byte[] proposed = block.content.getBytes(StandardCharsets.UTF_8);
        byte[] baseline = original.getBytes(StandardCharsets.UTF_8);

        // contents: [left = Claude's proposal, center = base, right = result (starts as original)]
        try {
            MergeRequest request = DiffRequestFactory.getInstance().createMergeRequest(
                    project,
                    vf,
                    List.of(proposed, baseline, baseline),
                    "PromptMate \u2014 " + vf.getPresentableName(),
                    List.of("Claude\u2019s Proposal", "Base (original)", "Result"),
                    (MergeResult result) -> { /* VFS updated automatically on RESOLVED */ }
            );
            DiffManager.getInstance().showMerge(project, request);
        } catch (Exception e) {
            copyAndWarn("Could not open diff view: " + e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // New file creation
    // -------------------------------------------------------------------------

    private void createNewFile(String relativePath) {
        String basePath = project.getBasePath();
        if (basePath == null) return;

        Path fullPath = Path.of(basePath, relativePath);
        WriteCommandAction.runWriteCommandAction(project, "Create File", null, (Runnable) () -> {
            try {
                Files.createDirectories(fullPath.getParent());
                Files.writeString(fullPath, block.content, StandardCharsets.UTF_8);

                VirtualFile vf = LocalFileSystem.getInstance()
                        .refreshAndFindFileByPath(fullPath.toString());
                if (vf != null) {
                    FileEditorManager.getInstance(project).openFile(vf, true);
                }
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(null,
                        "Could not create file: " + ex.getMessage(),
                        "PromptMate", JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    // -------------------------------------------------------------------------
    // Fallback dialog (no writable file-backed editor)
    // -------------------------------------------------------------------------

    @Nullable
    @Override
    protected JComponent createCenterPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setPreferredSize(new Dimension(600, 380));
        panel.add(new JLabel(
                "<html>\u26A0&nbsp; No writable file is open.<br>" +
                "Save the code to a new file or copy it to the clipboard.</html>"),
                BorderLayout.NORTH);

        JTextArea code = new JTextArea(block.content);
        code.setEditable(false);
        code.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        code.setTabSize(4);
        String title = block.language.isBlank() ? "Proposed code" : block.language;
        JBScrollPane scroll = new JBScrollPane(code);
        scroll.setBorder(BorderFactory.createTitledBorder(title));
        panel.add(scroll, BorderLayout.CENTER);
        return panel;
    }

    @Override
    protected Action[] createActions() {
        Action copy = new AbstractAction("Copy to Clipboard") {
            @Override public void actionPerformed(ActionEvent e) {
                toClipboard(); close(CANCEL_EXIT_CODE);
            }
        };
        return new Action[]{ getCancelAction(), copy, getOKAction() };
    }

    @Override
    protected void doOKAction() {
        saveToFile();
        super.doOKAction();
    }

    private void saveToFile() {
        String ext = block.language.isBlank() ? "txt" : block.language;
        FileSaverDescriptor desc =
                new FileSaverDescriptor("Save Code As", "Choose location", ext);
        var saver = FileChooserFactory.getInstance().createSaveFileDialog(desc, project);
        VirtualFile base = project.getBaseDir();
        VirtualFileWrapper wrapper = saver.save(base, "snippet." + ext);
        if (wrapper == null) return;
        VirtualFile vf = wrapper.getVirtualFile(true);
        if (vf == null) return;
        WriteCommandAction.runWriteCommandAction(project, "Save Code", null, (Runnable) () -> {
            try { vf.setBinaryContent(block.content.getBytes(StandardCharsets.UTF_8)); }
            catch (IOException ignored) {}
        });
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    @Nullable
    private VirtualFile resolveInProject(String relativePath) {
        String basePath = project.getBasePath();
        if (basePath == null) return null;
        // Try exact relative path first
        VirtualFile vf = LocalFileSystem.getInstance()
                .findFileByPath(basePath + "/" + relativePath);
        if (vf != null && vf.exists()) return vf;
        // Also try treating it as absolute (Claude sometimes returns absolute paths)
        vf = LocalFileSystem.getInstance().findFileByPath(relativePath);
        return (vf != null && vf.exists()) ? vf : null;
    }

    @Nullable
    private Editor activeEditor() {
        return FileEditorManager.getInstance(project).getSelectedTextEditor();
    }

    private void toClipboard() {
        Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(block.content), null);
    }

    private void copyAndWarn(String message) {
        toClipboard();
        JOptionPane.showMessageDialog(null,
                message + "\nCode copied to clipboard.", "PromptMate", JOptionPane.WARNING_MESSAGE);
    }
}
