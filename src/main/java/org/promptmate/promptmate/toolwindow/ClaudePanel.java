package org.promptmate.promptmate.toolwindow;

import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.options.ShowSettingsUtil;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.components.JBScrollPane;
import org.promptmate.promptmate.service.ClaudeService;
import org.promptmate.promptmate.settings.ClaudeSettingsConfigurable;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ClaudePanel extends JPanel {

    private final Project project;

    // Chat list
    private final JPanel      chatList;    // BoxLayout.Y_AXIS — holds MessageBubble instances
    private final JScrollPane chatScroll;

    // Input
    private final JTextArea        inputArea;
    private final JComboBox<String> contextCombo;
    private final JLabel           charCountLabel;

    // Header controls
    private final JLabel  statusDot;
    private final JLabel  statusLabel;
    private final JButton cancelBtn;

    // Streaming state
    private MessageBubble  currentBubble;
    private final StringBuilder streamingContent = new StringBuilder();

    // Elapsed time
    private Timer elapsedTimer;
    private int   elapsedSeconds = 0;

    // Matches an optional "### File: path" header immediately before a fenced code block.
    // Group 1 = file path (may be null), Group 2 = language, Group 3 = code content.
    private static final Pattern CODE_BLOCK_PATTERN = Pattern.compile(
            "(?:###?\\s+File:\\s*`?([^`\\n]+)`?\\s*\\n)?```(\\w*)\\r?\\n([\\s\\S]*?)```",
            Pattern.MULTILINE);

    // Matches "### Delete: path" lines (no code block).
    private static final Pattern DELETE_PATTERN = Pattern.compile(
            "###?\\s+Delete:\\s*`?([^`\\n]+)`?", Pattern.MULTILINE);

    public ClaudePanel(Project project) {
        super(new BorderLayout());
        this.project = project;

        // ---- NORTH: Header bar ----
        JPanel header = new JPanel(new BorderLayout());

        JLabel title = new JLabel("PromptMate");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 14f));
        header.add(title, BorderLayout.WEST);

        JPanel headerRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        statusDot = new JLabel("\u25CF");
        statusDot.setForeground(Color.GRAY);

        statusLabel = new JLabel("");
        statusLabel.setForeground(Color.GRAY);
        statusLabel.setFont(statusLabel.getFont().deriveFont(Font.ITALIC, 11f));

        cancelBtn = new JButton("\u25A0 Cancel");
        cancelBtn.setForeground(new Color(0xCC0000));
        cancelBtn.setVisible(false);
        cancelBtn.addActionListener(e -> ClaudeService.getInstance().cancel());

        JButton settingsBtn = new JButton("\u2699 Settings");
        settingsBtn.addActionListener(e ->
                ShowSettingsUtil.getInstance().showSettingsDialog(project, ClaudeSettingsConfigurable.class));

        JButton clearBtn = new JButton("Clear");
        clearBtn.addActionListener(e -> {
            clearChat();
            ClaudeService.getInstance().clearHistory();
        });

        headerRight.add(statusDot);
        headerRight.add(statusLabel);
        headerRight.add(cancelBtn);
        headerRight.add(settingsBtn);
        headerRight.add(clearBtn);
        header.add(headerRight, BorderLayout.EAST);
        header.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        add(header, BorderLayout.NORTH);

        // ---- CENTER: Bubble chat list ----
        chatList = new JPanel();
        chatList.setLayout(new BoxLayout(chatList, BoxLayout.Y_AXIS));
        chatList.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        chatList.add(Box.createVerticalGlue());   // pushes bubbles to top

        chatScroll = new JBScrollPane(chatList);
        chatScroll.getVerticalScrollBar().setUnitIncrement(16);
        add(chatScroll, BorderLayout.CENTER);

        // ---- SOUTH: Input zone ----
        JPanel south = new JPanel(new BorderLayout(0, 4));
        south.setBorder(BorderFactory.createEmptyBorder(4, 8, 8, 8));

        // Context selector row
        JPanel contextRow = new JPanel(new BorderLayout(6, 0));
        contextRow.setOpaque(false);
        JLabel contextLabel = new JLabel("Context:");
        contextLabel.setFont(contextLabel.getFont().deriveFont(Font.PLAIN, 11f));
        contextLabel.setForeground(Color.GRAY);
        contextCombo = new JComboBox<>(new String[]{"None", "Selection", "Current File", "Project"});
        contextRow.add(contextLabel, BorderLayout.WEST);
        contextRow.add(contextCombo, BorderLayout.CENTER);
        south.add(contextRow, BorderLayout.NORTH);

        // Input textarea — shows placeholder when empty
        inputArea = new JTextArea(4, 40) {
            private static final String PLACEHOLDER = "Type your message\u2026";
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (getText().isEmpty()) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                                        RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setColor(Color.GRAY);
                    g2.setFont(getFont().deriveFont(Font.ITALIC));
                    Insets ins = getInsets();
                    g2.drawString(PLACEHOLDER, ins.left + 2,
                                  ins.top + g2.getFontMetrics().getAscent());
                    g2.dispose();
                }
            }
        };
        inputArea.setLineWrap(true);
        inputArea.setWrapStyleWord(true);
        inputArea.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    if (e.isShiftDown()) {
                        // Explicitly insert newline — more reliable than relying on default
                        e.consume();
                        inputArea.insert("\n", inputArea.getCaretPosition());
                    } else {
                        e.consume();
                        sendMessage();
                    }
                }
            }
        });

        // Bottom toolbar: clear + char count (left), hint + send (right)
        charCountLabel = new JLabel("0");
        charCountLabel.setFont(charCountLabel.getFont().deriveFont(Font.PLAIN, 10f));
        charCountLabel.setForeground(Color.GRAY);
        inputArea.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { updateCharCount(); }
            @Override public void removeUpdate(DocumentEvent e)  { updateCharCount(); }
            @Override public void changedUpdate(DocumentEvent e) { updateCharCount(); }
            private void updateCharCount() {
                int len = inputArea.getText().length();
                charCountLabel.setText(len == 0 ? "" : len + " chars");
                inputArea.repaint(); // refresh placeholder visibility
            }
        });

        JButton clearInputBtn = new JButton("\u232B");  // ⌫
        clearInputBtn.setFont(clearInputBtn.getFont().deriveFont(Font.PLAIN, 12f));
        clearInputBtn.setToolTipText("Clear input");
        clearInputBtn.setMargin(new Insets(1, 5, 1, 5));
        clearInputBtn.addActionListener(e -> { inputArea.setText(""); inputArea.requestFocusInWindow(); });

        JButton sendBtn = new JButton("Send \u23CE");   // ↵
        sendBtn.addActionListener(e -> sendMessage());

        JLabel hintLabel = new JLabel(
                "<html><small><font color='gray'>Shift+Enter&nbsp;=&nbsp;new line</font></small></html>");

        JPanel leftTools  = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        leftTools.setOpaque(false);
        leftTools.add(clearInputBtn);
        leftTools.add(charCountLabel);

        JPanel rightTools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        rightTools.setOpaque(false);
        rightTools.add(hintLabel);
        rightTools.add(sendBtn);

        JPanel toolbar = new JPanel(new BorderLayout());
        toolbar.setOpaque(false);
        toolbar.add(leftTools,  BorderLayout.WEST);
        toolbar.add(rightTools, BorderLayout.EAST);

        south.add(new JBScrollPane(inputArea), BorderLayout.CENTER);
        south.add(toolbar, BorderLayout.SOUTH);
        add(south, BorderLayout.SOUTH);

        // Encourage IntelliJ to open the tool window at a comfortable width
        setMinimumSize(new Dimension(420, 300));

        // Welcome message
        addBubble(MessageBubble.Role.SYSTEM, "PromptMate",
                "Welcome! Configure your Claude API key or CLI path in Settings \u2192 Tools \u2192 PromptMate, then start chatting.\n\n" +
                "Context modes:\n" +
                "  \u2022 None \u2014 plain chat\n" +
                "  \u2022 Selection \u2014 include selected editor text\n" +
                "  \u2022 Current File \u2014 include the full open file\n" +
                "  \u2022 Project \u2014 include all text files in the project");
    }

    /** Called by SendToClaudeAction to pre-fill the input area. */
    public void setInputText(String text) {
        inputArea.setText(text);
        inputArea.requestFocusInWindow();
    }

    // -------------------------------------------------------------------------
    // Send flow
    // -------------------------------------------------------------------------

    private void sendMessage() {
        String text = inputArea.getText().trim();
        if (text.isEmpty()) return;

        String context    = buildContext();
        String fullPrompt;

        if (context.isEmpty()) {
            fullPrompt = text;
        } else {
            fullPrompt = "You are a coding assistant embedded in IntelliJ IDEA. "
                    + "The file content below is already provided \u2014 do NOT say you cannot access files.\n\n"
                    + "Rules for your response:\n"
                    + "1. Always wrap changed code in a fenced code block.\n"
                    + "2. IMPORTANT: Before EVERY code block, put a file-path header on its own line:\n"
                    + "   ### File: path/to/file.ext\n"
                    + "   Use the path relative to the project root (e.g. src/main/java/com/example/Foo.java).\n"
                    + "3. For NEW files that need to be created, use the same ### File: header.\n"
                    + "4. For files that need to be DELETED, write: ### Delete: path/to/file.ext (no code block needed).\n"
                    + "5. Never combine changes for two different files into one code block.\n\n"
                    + "User request: " + text + "\n\n"
                    + "---\n" + context;
        }

        addBubble(MessageBubble.Role.USER, "You", text);
        inputArea.setText("");
        setActive(true);
        beginStreamingResponse();

        ClaudeService.getInstance().sendMessage(
                fullPrompt,
                this::appendStreamChunk,
                this::finalizeStream,
                this::showStreamError
        );
    }

    // -------------------------------------------------------------------------
    // Bubble management
    // -------------------------------------------------------------------------

    private void addBubble(MessageBubble.Role role, String sender, String text) {
        MessageBubble bubble = new MessageBubble(role, sender);
        if (!text.isEmpty()) bubble.appendText(text);
        insertBubble(bubble);
    }

    private void insertBubble(MessageBubble bubble) {
        // Insert before the vertical glue that keeps bubbles pinned to the top
        int beforeGlue = chatList.getComponentCount() - 1;
        chatList.add(bubble, beforeGlue);
        chatList.add(Box.createRigidArea(new Dimension(0, 8)), beforeGlue + 1);
        chatList.revalidate();
        chatList.repaint();
        scrollToBottom();
    }

    private void scrollToBottom() {
        SwingUtilities.invokeLater(() -> {
            JScrollBar bar = chatScroll.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
        });
    }

    // -------------------------------------------------------------------------
    // Streaming
    // -------------------------------------------------------------------------

    private void beginStreamingResponse() {
        streamingContent.setLength(0);
        MessageBubble bubble = new MessageBubble(MessageBubble.Role.ASSISTANT, "Claude");
        bubble.showLoading(() -> ClaudeService.getInstance().cancel());
        currentBubble = bubble;
        insertBubble(bubble);
    }

    private void appendStreamChunk(String chunk) {
        SwingUtilities.invokeLater(() -> {
            if (currentBubble == null) return;
            currentBubble.appendText(chunk);
            streamingContent.append(chunk);
            scrollToBottom();
        });
    }

    private void finalizeStream() {
        SwingUtilities.invokeLater(() -> {
            if (currentBubble != null) {
                currentBubble.finishLoading();
                List<CodeBlock> blocks = extractCodeBlocks(streamingContent.toString());
                if (!blocks.isEmpty()) {
                    currentBubble.addActions(blocks, project);
                }
                currentBubble = null;
            }
            streamingContent.setLength(0);
            setActive(false);
            scrollToBottom();
        });
    }

    private void showStreamError(String error) {
        SwingUtilities.invokeLater(() -> {
            if (currentBubble != null) {
                currentBubble.showError(error);
                currentBubble = null;
            } else {
                addBubble(MessageBubble.Role.ERROR, "Error", error);
            }
            streamingContent.setLength(0);
            setActive(false);
        });
    }

    // -------------------------------------------------------------------------
    // Code block extraction
    // -------------------------------------------------------------------------

    private List<CodeBlock> extractCodeBlocks(String text) {
        List<CodeBlock> blocks = new ArrayList<>();
        Matcher m = CODE_BLOCK_PATTERN.matcher(text);
        int index = 0;
        while (m.find()) {
            String filePath = m.group(1) != null ? m.group(1).trim() : null;
            String lang     = m.group(2).trim();
            String content  = m.group(3).trim();
            if (!content.isEmpty()) {
                blocks.add(new CodeBlock(index++, lang, content, filePath));
            }
        }
        Matcher del = DELETE_PATTERN.matcher(text);
        while (del.find()) {
            String filePath = del.group(1).trim();
            blocks.add(new CodeBlock(index++, "", "\u0000DELETE", filePath));
        }
        return blocks;
    }

    // -------------------------------------------------------------------------
    // Context building
    // -------------------------------------------------------------------------

    private String buildContext() {
        String mode = (String) contextCombo.getSelectedItem();
        if (mode == null || mode.equals("None")) return "";
        try {
            switch (mode) {
                case "Selection": {
                    var editor = FileEditorManager.getInstance(project).getSelectedTextEditor();
                    if (editor == null) return "";
                    String sel = editor.getSelectionModel().getSelectedText();
                    if (sel == null || sel.isEmpty()) return "";
                    VirtualFile vf   = FileDocumentManager.getInstance().getFile(editor.getDocument());
                    String lang = vf != null && vf.getExtension() != null ? vf.getExtension() : "";
                    String path = vf != null ? vf.getPath() : "selection";
                    return "Selected code from `" + path + "`:\n"
                            + "```" + lang + "\n" + sel + "\n```";
                }
                case "Current File": {
                    var editor = FileEditorManager.getInstance(project).getSelectedTextEditor();
                    if (editor == null) return "";
                    VirtualFile vf = FileDocumentManager.getInstance().getFile(editor.getDocument());
                    String lang    = vf != null && vf.getExtension() != null ? vf.getExtension() : "";
                    String path    = vf != null ? vf.getPath() : "current file";
                    String content = editor.getDocument().getText();
                    return "Full content of `" + path + "`:\n"
                            + "```" + lang + "\n" + content + "\n```";
                }
                case "Project":
                    return collectProjectFiles();
                default:
                    return "";
            }
        } catch (Exception e) {
            return "";
        }
    }

    private String collectProjectFiles() {
        String basePath = project.getBasePath();
        if (basePath == null) return "";
        VirtualFile baseDir = LocalFileSystem.getInstance().findFileByPath(basePath);
        if (baseDir == null) return "";
        StringBuilder sb = new StringBuilder();
        collectFilesRecursive(baseDir, sb, 0);
        String result = sb.toString();
        if (result.length() > 50_000) {
            result = result.substring(0, 50_000) + "\n... [truncated]";
        }
        return result;
    }

    private void collectFilesRecursive(VirtualFile dir, StringBuilder sb, int depth) {
        if (depth > 6) return;
        for (VirtualFile child : dir.getChildren()) {
            String name = child.getName();
            if (name.startsWith(".") || name.equals("build") || name.equals("node_modules")
                    || name.equals("out") || name.equals(".gradle")) {
                continue;
            }
            if (child.isDirectory()) {
                collectFilesRecursive(child, sb, depth + 1);
            } else if (!child.getFileType().isBinary()) {
                sb.append("\n### ").append(child.getPath()).append("\n");
                try { sb.append(new String(child.contentsToByteArray())); }
                catch (Exception ignored) {}
            }
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private void clearChat() {
        chatList.removeAll();
        chatList.add(Box.createVerticalGlue());
        chatList.revalidate();
        chatList.repaint();
        streamingContent.setLength(0);
        currentBubble = null;
        if (elapsedTimer != null) { elapsedTimer.stop(); elapsedTimer = null; }
        addBubble(MessageBubble.Role.SYSTEM, "PromptMate", "Chat cleared.");
    }

    private void setActive(boolean active) {
        statusDot.setForeground(active ? new Color(0x4CAF50) : Color.GRAY);
        cancelBtn.setVisible(active);
        inputArea.setEnabled(!active);

        if (active) {
            elapsedSeconds = 0;
            statusLabel.setText("Processing\u2026  0s");
            elapsedTimer = new Timer(1000, null);
            elapsedTimer.addActionListener(e -> {
                elapsedSeconds++;
                statusLabel.setText("Processing\u2026  " + elapsedSeconds + "s");
            });
            elapsedTimer.start();
        } else {
            if (elapsedTimer != null) { elapsedTimer.stop(); elapsedTimer = null; }
            statusLabel.setText("");
        }
    }
}
