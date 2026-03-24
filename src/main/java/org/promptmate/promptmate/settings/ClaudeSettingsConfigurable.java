package org.promptmate.promptmate.settings;

import com.intellij.openapi.options.Configurable;
import org.jetbrains.annotations.Nls;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;

public class ClaudeSettingsConfigurable implements Configurable {

    private ClaudeSettingsComponent component;

    @Nls(capitalization = Nls.Capitalization.Title)
    @Override
    public String getDisplayName() {
        return "PromptMate";
    }

    @Nullable
    @Override
    public JComponent createComponent() {
        component = new ClaudeSettingsComponent();
        return component.getPanel();
    }

    @Override
    public boolean isModified() {
        ClaudeSettings settings = ClaudeSettings.getInstance();
        String currentModel = component.getModel();
        return component.getAuthMode() != settings.authMode
                || !component.getApiKey().equals(settings.apiKey)
                || !component.getCliPath().equals(settings.cliPath)
                || (currentModel != null && !currentModel.equals(settings.model));
    }

    @Override
    public void apply() {
        ClaudeSettings settings = ClaudeSettings.getInstance();
        settings.authMode = component.getAuthMode();
        settings.apiKey = component.getApiKey();
        settings.cliPath = component.getCliPath();
        String model = component.getModel();
        if (model != null) settings.model = model;
    }

    @Override
    public void reset() {
        ClaudeSettings settings = ClaudeSettings.getInstance();
        component.setAuthMode(settings.authMode);
        component.setApiKey(settings.apiKey);
        component.setCliPath(settings.cliPath);
        component.setModel(settings.model);
    }

    @Override
    public void disposeUIResources() {
        component = null;
    }
}
