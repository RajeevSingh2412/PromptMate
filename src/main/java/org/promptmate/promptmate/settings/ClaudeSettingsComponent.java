package org.promptmate.promptmate.settings;

import com.intellij.ui.components.JBPasswordField;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.FormBuilder;

import javax.swing.*;
import java.awt.*;

public class ClaudeSettingsComponent {

    private final JPanel panel;
    private final JRadioButton apiKeyRadio = new JRadioButton("API Key");
    private final JRadioButton cliPathRadio = new JRadioButton("Claude CLI Path");
    private final JBPasswordField apiKeyField = new JBPasswordField();
    private final JBTextField cliPathField = new JBTextField();
    private final JComboBox<String> modelCombo = new JComboBox<>(new String[]{
            "claude-opus-4-6",
            "claude-sonnet-4-6",
            "claude-haiku-4-5-20251001"
    });

    public ClaudeSettingsComponent() {
        ButtonGroup group = new ButtonGroup();
        group.add(apiKeyRadio);
        group.add(cliPathRadio);
        apiKeyRadio.setSelected(true);

        apiKeyRadio.addActionListener(e -> updateVisibility());
        cliPathRadio.addActionListener(e -> updateVisibility());

        JPanel radioPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        radioPanel.add(apiKeyRadio);
        radioPanel.add(Box.createHorizontalStrut(16));
        radioPanel.add(cliPathRadio);

        panel = FormBuilder.createFormBuilder()
                .addLabeledComponent("Auth Mode:", radioPanel)
                .addLabeledComponent("API Key:", apiKeyField)
                .addLabeledComponent("CLI Path:", cliPathField)
                .addLabeledComponent("Model:", modelCombo)
                .addComponentFillVertically(new JPanel(), 0)
                .getPanel();

        updateVisibility();
    }

    private void updateVisibility() {
        boolean isApiKey = apiKeyRadio.isSelected();
        apiKeyField.setVisible(isApiKey);
        cliPathField.setVisible(!isApiKey);
    }

    public JPanel getPanel() {
        return panel;
    }

    public ClaudeSettings.AuthMode getAuthMode() {
        return apiKeyRadio.isSelected() ? ClaudeSettings.AuthMode.API_KEY : ClaudeSettings.AuthMode.CLI_PATH;
    }

    public void setAuthMode(ClaudeSettings.AuthMode mode) {
        if (mode == ClaudeSettings.AuthMode.API_KEY) {
            apiKeyRadio.setSelected(true);
        } else {
            cliPathRadio.setSelected(true);
        }
        updateVisibility();
    }

    public String getApiKey() {
        return new String(apiKeyField.getPassword());
    }

    public void setApiKey(String key) {
        apiKeyField.setText(key);
    }

    public String getCliPath() {
        return cliPathField.getText();
    }

    public void setCliPath(String path) {
        cliPathField.setText(path);
    }

    public String getModel() {
        return (String) modelCombo.getSelectedItem();
    }

    public void setModel(String model) {
        modelCombo.setSelectedItem(model);
    }
}
