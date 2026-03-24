package org.promptmate.promptmate.settings;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

@State(name = "PromptMateSettings", storages = @Storage("promptmate-settings.xml"))
@Service(Service.Level.APP)
public final class ClaudeSettings implements PersistentStateComponent<ClaudeSettings> {

    public enum AuthMode {
        API_KEY, CLI_PATH
    }

    public AuthMode authMode = AuthMode.API_KEY;
    public String apiKey = "";
    public String cliPath = "claude";
    public String model = "claude-opus-4-6";

    public static ClaudeSettings getInstance() {
        return ApplicationManager.getApplication().getService(ClaudeSettings.class);
    }

    @Override
    public @Nullable ClaudeSettings getState() {
        return this;
    }

    @Override
    public void loadState(@NotNull ClaudeSettings state) {
        this.authMode = state.authMode;
        this.apiKey = state.apiKey;
        this.cliPath = state.cliPath;
        this.model = state.model;
    }
}
