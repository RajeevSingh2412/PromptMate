package org.promptmate.promptmate.toolwindow;

import com.intellij.openapi.project.Project;

import javax.swing.*;
import java.awt.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * A single chat message rendered as a panel with:
 *  - A colored left-border accent (blue=user, green=assistant, gray=system, red=error)
 *  - A JScrollPane content area — compact by default (≈5 lines visible), expandable
 *  - A 3-state toggle for ASSISTANT bubbles: compact ▼ → expanded ▲ → hidden ▶ → compact …
 *  - An actions strip for code-block Apply buttons (assistant only)
 */
public class MessageBubble extends JPanel {

    public enum Role { USER, ASSISTANT, SYSTEM, ERROR }

    private enum DisplayState { COMPACT, EXPANDED, HIDDEN }

    private static final DateTimeFormatter TIME_FMT     = DateTimeFormatter.ofPattern("HH:mm");
    private static final int               COMPACT_H    = 110;   // ~5–6 lines
    private static final int               EXPANDED_H   = 390;   // ~20 lines (scrollable)

    private final JTextArea  contentArea;
    private final JScrollPane contentScroll;
    private final JPanel     actionsPanel;
    private final JButton    collapseBtn;   // null for non-ASSISTANT roles

    private DisplayState displayState = DisplayState.COMPACT;
    private boolean      loading      = false;
    private Timer        spinnerTimer;
    private int          spinnerDots  = 1;

    public MessageBubble(Role role, String sender) {
        super(new BorderLayout(0, 4));

        Color accent = accentColor(role);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 4, 0, 0, accent),
                BorderFactory.createEmptyBorder(6, 10, 6, 8)
        ));
        setBackground(bubbleBg(role));
        setOpaque(true);
        setAlignmentX(LEFT_ALIGNMENT);

        // ---- Header ----
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);

        JPanel senderRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        senderRow.setOpaque(false);

        JLabel senderLabel = new JLabel(sender);
        senderLabel.setFont(senderLabel.getFont().deriveFont(Font.BOLD, 12f));
        senderLabel.setForeground(accent);

        JLabel timeLabel = new JLabel("  " + LocalTime.now().format(TIME_FMT));
        timeLabel.setFont(timeLabel.getFont().deriveFont(Font.PLAIN, 10f));
        timeLabel.setForeground(Color.GRAY);

        senderRow.add(senderLabel);
        senderRow.add(timeLabel);
        header.add(senderRow, BorderLayout.WEST);

        if (role == Role.ASSISTANT) {
            collapseBtn = new JButton("▼");
            collapseBtn.setFont(collapseBtn.getFont().deriveFont(Font.PLAIN, 10f));
            collapseBtn.setMargin(new Insets(1, 5, 1, 5));
            collapseBtn.setFocusPainted(false);
            collapseBtn.setToolTipText("▼ compact  →  ▲ expanded  →  ▶ hidden");
            collapseBtn.addActionListener(e -> cycleDisplayState());
            header.add(collapseBtn, BorderLayout.EAST);
        } else {
            collapseBtn = null;
        }

        add(header, BorderLayout.NORTH);

        // ---- Content area inside a scroll pane ----
        contentArea = new JTextArea();
        contentArea.setEditable(false);
        contentArea.setLineWrap(true);
        contentArea.setWrapStyleWord(true);
        contentArea.setOpaque(false);
        contentArea.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));

        contentScroll = new JScrollPane(contentArea);
        contentScroll.setBorder(BorderFactory.createEmptyBorder());
        contentScroll.setOpaque(false);
        contentScroll.getViewport().setOpaque(false);
        contentScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        contentScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        contentScroll.setPreferredSize(new Dimension(0, COMPACT_H));
        add(contentScroll, BorderLayout.CENTER);

        // ---- Actions strip ----
        actionsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        actionsPanel.setOpaque(false);
        actionsPanel.setVisible(false);
        add(actionsPanel, BorderLayout.SOUTH);
    }

    // -------------------------------------------------------------------------
    // Loading / streaming
    // -------------------------------------------------------------------------

    /**
     * Show animated "Thinking…" placeholder.
     * {@code onStop} is wired to a "■ Stop" button; pass null to omit the button.
     */
    public void showLoading(Runnable onStop) {
        loading = true;
        contentArea.setForeground(Color.GRAY);
        contentArea.setFont(contentArea.getFont().deriveFont(Font.ITALIC));
        contentArea.setText("Thinking.");

        if (onStop != null) {
            JButton stopBtn = new JButton("■ Stop");
            stopBtn.setFont(stopBtn.getFont().deriveFont(Font.PLAIN, 11f));
            stopBtn.setForeground(new Color(0xCC0000));
            stopBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            stopBtn.addActionListener(e -> {
                onStop.run();
                actionsPanel.remove(stopBtn);
                if (actionsPanel.getComponentCount() == 0) actionsPanel.setVisible(false);
                actionsPanel.revalidate();
                actionsPanel.repaint();
            });
            actionsPanel.add(stopBtn);
            actionsPanel.setVisible(true);
        }

        spinnerTimer = new Timer(400, e -> {
            spinnerDots = (spinnerDots % 3) + 1;
            contentArea.setText("Thinking" + ".".repeat(spinnerDots));
        });
        spinnerTimer.start();
        revalidateLayout();
    }

    /**
     * Append a streamed chunk.  On the first call the spinner is cleared; the
     * stop button stays visible so the user can interrupt mid-stream.
     */
    public void appendText(String chunk) {
        if (loading) {
            loading = false;
            if (spinnerTimer != null) { spinnerTimer.stop(); spinnerTimer = null; }
            Color fg = UIManager.getColor("Label.foreground");
            contentArea.setForeground(fg != null ? fg : Color.BLACK);
            contentArea.setFont(contentArea.getFont().deriveFont(Font.PLAIN));
            contentArea.setText("");
        }
        contentArea.append(chunk);
        // Scroll to the bottom of this bubble's viewport while streaming
        contentArea.setCaretPosition(contentArea.getDocument().getLength());
        revalidateLayout();
    }

    /** Called when streaming is complete. Stops the spinner and removes the stop button. */
    public void finishLoading() {
        if (spinnerTimer != null) { spinnerTimer.stop(); spinnerTimer = null; }
        if (loading) {
            loading = false;
            contentArea.setForeground(Color.GRAY);
            contentArea.setFont(contentArea.getFont().deriveFont(Font.ITALIC));
            contentArea.setText("(empty response)");
        }
        // Scroll back to top so the user sees the start of the response
        contentArea.setCaretPosition(0);
        removeStopButton();
        revalidateLayout();
    }

    /** Replace content with an error message. */
    public void showError(String message) {
        if (spinnerTimer != null) { spinnerTimer.stop(); spinnerTimer = null; }
        loading = false;
        removeStopButton();
        contentArea.setForeground(new Color(0xCC0000));
        contentArea.setFont(contentArea.getFont().deriveFont(Font.PLAIN));
        contentArea.setText("\u26A0 " + message);
        revalidateLayout();
    }

    // -------------------------------------------------------------------------
    // Code-block action buttons
    // -------------------------------------------------------------------------

    public void addActions(List<CodeBlock> blocks, Project project) {
        if (blocks.isEmpty()) return;
        removeStopButton();

        JLabel label = new JLabel("Code actions: ");
        label.setFont(label.getFont().deriveFont(Font.ITALIC, 11f));
        label.setForeground(Color.GRAY);
        actionsPanel.add(label);

        String basePath = project.getBasePath();

        for (CodeBlock block : blocks) {
            boolean isDelete   = "\u0000DELETE".equals(block.content);
            boolean fileExists = block.hasFilePath() && basePath != null
                    && new java.io.File(basePath + "/" + block.filePath).exists();

            String badge;
            Color  badgeColor;
            if (isDelete) {
                badge = "\uD83D\uDDD1 Delete: ";
                badgeColor = new Color(0xCC0000);
            } else if (block.hasFilePath() && !fileExists) {
                badge = "\u2795 Create: ";
                badgeColor = new Color(0x4CAF50);
            } else if (block.hasFilePath()) {
                badge = "\u270F Modify: ";
                badgeColor = new Color(0x2196F3);
            } else {
                badge = "\u26A1 Apply ";
                badgeColor = new Color(0x2196F3);
            }

            JButton btn = new JButton(badge + block.label());
            btn.setFont(btn.getFont().deriveFont(Font.PLAIN, 11f));
            btn.setForeground(badgeColor);
            btn.setToolTipText(block.hasFilePath() ? block.filePath : "Apply to active editor");
            btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            btn.addActionListener(e -> new ApplyCodeDialog(project, block).show());
            actionsPanel.add(btn);
        }

        long fileBlocks = blocks.stream().filter(CodeBlock::hasFilePath).count();
        if (fileBlocks > 1) {
            JButton applyAll = new JButton("\u26A1 Apply All (" + fileBlocks + " files)");
            applyAll.setFont(applyAll.getFont().deriveFont(Font.BOLD, 11f));
            applyAll.setForeground(new Color(0xFF6F00));
            applyAll.setToolTipText("Apply all file changes");
            applyAll.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            applyAll.addActionListener(e ->
                    blocks.stream()
                          .filter(CodeBlock::hasFilePath)
                          .forEach(b -> new ApplyCodeDialog(project, b).show())
            );
            actionsPanel.add(applyAll);
        }

        actionsPanel.setVisible(true);
        revalidateLayout();
    }

    // -------------------------------------------------------------------------
    // 3-state display cycle  (ASSISTANT only)
    // -------------------------------------------------------------------------

    private void cycleDisplayState() {
        displayState = switch (displayState) {
            case COMPACT   -> DisplayState.EXPANDED;
            case EXPANDED  -> DisplayState.HIDDEN;
            case HIDDEN    -> DisplayState.COMPACT;
        };
        applyDisplayState();
    }

    private void applyDisplayState() {
        switch (displayState) {
            case COMPACT -> {
                contentScroll.setVisible(true);
                contentScroll.setPreferredSize(new Dimension(0, COMPACT_H));
                if (actionsPanel.getComponentCount() > 0) actionsPanel.setVisible(true);
                if (collapseBtn != null) {
                    collapseBtn.setText("▼");
                    collapseBtn.setToolTipText("Click to expand  |  Click again to hide");
                }
            }
            case EXPANDED -> {
                contentScroll.setVisible(true);
                contentScroll.setPreferredSize(new Dimension(0, EXPANDED_H));
                if (actionsPanel.getComponentCount() > 0) actionsPanel.setVisible(true);
                if (collapseBtn != null) {
                    collapseBtn.setText("▲");
                    collapseBtn.setToolTipText("Click to hide  |  Click again to compact");
                }
            }
            case HIDDEN -> {
                contentScroll.setVisible(false);
                actionsPanel.setVisible(false);
                if (collapseBtn != null) {
                    collapseBtn.setText("▶");
                    collapseBtn.setToolTipText("Click to show compact preview");
                }
            }
        }
        revalidateLayout();
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private void removeStopButton() {
        for (Component c : actionsPanel.getComponents()) {
            if (c instanceof JButton btn && btn.getText().startsWith("■")) {
                actionsPanel.remove(btn);
                break;
            }
        }
        if (actionsPanel.getComponentCount() == 0) actionsPanel.setVisible(false);
        actionsPanel.revalidate();
        actionsPanel.repaint();
    }

    private void revalidateLayout() {
        revalidate();
        repaint();
        Container parent = getParent();
        if (parent != null) {
            parent.revalidate();
            parent.repaint();
        }
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    // -------------------------------------------------------------------------
    // Color helpers
    // -------------------------------------------------------------------------

    private static Color accentColor(Role role) {
        return switch (role) {
            case USER      -> new Color(0x2196F3);
            case ASSISTANT -> new Color(0x4CAF50);
            case SYSTEM    -> new Color(0x888888);
            case ERROR     -> new Color(0xCC0000);
        };
    }

    private static Color bubbleBg(Role role) {
        Color base = UIManager.getColor("Panel.background");
        if (base == null) base = new Color(0xF5F5F5);
        return switch (role) {
            case USER      -> blend(base, new Color(0xE3F2FD), 0.18f);
            case ASSISTANT -> blend(base, new Color(0xE8F5E9), 0.18f);
            case SYSTEM    -> base;
            case ERROR     -> blend(base, new Color(0xFFEBEE), 0.30f);
        };
    }

    private static Color blend(Color a, Color b, float t) {
        int r  = (int) (a.getRed()   + t * (b.getRed()   - a.getRed()));
        int g  = (int) (a.getGreen() + t * (b.getGreen() - a.getGreen()));
        int bv = (int) (a.getBlue()  + t * (b.getBlue()  - a.getBlue()));
        return new Color(clamp(r), clamp(g), clamp(bv));
    }

    private static int clamp(int v) { return Math.min(255, Math.max(0, v)); }
}
