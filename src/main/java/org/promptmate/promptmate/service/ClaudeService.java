package org.promptmate.promptmate.service;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.Service;
import org.promptmate.promptmate.settings.ClaudeSettings;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Service(Service.Level.APP)
public final class ClaudeService {

    private static final int API_TIMEOUT_SECONDS = 60;
    private static final int CLI_TIMEOUT_SECONDS = 120;

    private final List<Message> history = new ArrayList<>();

    private volatile Thread  currentThread;
    private volatile Process currentProcess;
    private volatile boolean cancelled;

    public static ClaudeService getInstance() {
        return ApplicationManager.getApplication().getService(ClaudeService.class);
    }

    /** Interrupt an in-flight request. The onError callback will fire automatically. */
    public void cancel() {
        cancelled = true;
        Thread t = currentThread;
        if (t != null) t.interrupt();
        Process p = currentProcess;
        if (p != null) p.destroyForcibly();
    }

    public void sendMessage(String prompt,
                            Consumer<String> onChunk,
                            Runnable onComplete,
                            Consumer<String> onError) {
        cancelled = false;
        ApplicationManager.getApplication().executeOnPooledThread(() -> {
            currentThread = Thread.currentThread();
            ClaudeSettings settings = ClaudeSettings.getInstance();
            try {
                if (settings.authMode == ClaudeSettings.AuthMode.API_KEY) {
                    sendViaApi(prompt, settings, onChunk);
                } else {
                    sendViaCli(prompt, settings, onChunk);
                }
                if (!cancelled) {
                    onComplete.run();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                onError.accept("Cancelled.");
            } catch (Exception e) {
                if (cancelled) {
                    onError.accept("Cancelled.");
                } else {
                    String msg = e.getMessage();
                    onError.accept(msg != null ? msg : e.getClass().getSimpleName());
                }
            } finally {
                currentThread  = null;
                currentProcess = null;
            }
        });
    }

    private void sendViaApi(String prompt, ClaudeSettings settings, Consumer<String> onChunk) throws Exception {
        if (settings.apiKey == null || settings.apiKey.isBlank()) {
            throw new RuntimeException("API key is not configured. Go to Settings → Tools → PromptMate.");
        }

        history.add(new Message("user", prompt));

        StringBuilder messagesJson = new StringBuilder("[");
        for (int i = 0; i < history.size(); i++) {
            Message msg = history.get(i);
            if (i > 0) messagesJson.append(",");
            messagesJson.append("{\"role\":\"").append(jsonEscape(msg.getRole()))
                    .append("\",\"content\":\"").append(jsonEscape(msg.getContent())).append("\"}");
        }
        messagesJson.append("]");

        String body = "{\"model\":\"" + jsonEscape(settings.model) + "\","
                + "\"max_tokens\":4096,"
                + "\"messages\":" + messagesJson + "}";

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://api.anthropic.com/v1/messages"))
                .timeout(Duration.ofSeconds(API_TIMEOUT_SECONDS))
                .header("x-api-key", settings.apiKey)
                .header("anthropic-version", "2023-06-01")
                .header("content-type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        String responseBody = response.body();

        if (response.statusCode() != 200) {
            history.remove(history.size() - 1);
            throw new RuntimeException("API error " + response.statusCode() + ": " + responseBody);
        }

        String text = extractTextFromResponse(responseBody);
        history.add(new Message("assistant", text));
        onChunk.accept(text);
    }

    private String extractTextFromResponse(String json) {
        int textIdx = json.indexOf("\"text\":");
        if (textIdx == -1) throw new RuntimeException("Unexpected response format: " + json);
        int valueStart = json.indexOf("\"", textIdx + 7) + 1;
        int valueEnd = valueStart;
        while (valueEnd < json.length()) {
            char c = json.charAt(valueEnd);
            if (c == '\\') {
                valueEnd += 2;
            } else if (c == '"') {
                break;
            } else {
                valueEnd++;
            }
        }
        String raw = json.substring(valueStart, valueEnd);
        return raw.replace("\\n", "\n")
                .replace("\\t", "\t")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\");
    }

    /**
     * Resolves a command name to an absolute path by asking the login shell.
     * This is needed because macOS GUI apps don't inherit the full shell PATH.
     */
    private String resolveCliPath(String command) {
        if (command.startsWith("/")) return command; // already absolute
        try {
            String shell = System.getenv("SHELL");
            if (shell == null || shell.isBlank()) shell = "/bin/sh";
            ProcessBuilder pb = new ProcessBuilder(shell, "--login", "-c", "which " + command);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            String result = new BufferedReader(new InputStreamReader(p.getInputStream()))
                    .lines().collect(Collectors.joining()).trim();
            p.waitFor(5, TimeUnit.SECONDS);
            if (!result.isEmpty() && result.startsWith("/")) return result;
        } catch (Exception ignored) {}
        return command; // fall back to the original value
    }

    private void sendViaCli(String prompt, ClaudeSettings settings, Consumer<String> onChunk) throws Exception {
        if (settings.cliPath == null || settings.cliPath.isBlank()) {
            throw new RuntimeException("CLI path is not configured. Go to Settings → Tools → PromptMate.");
        }

        // macOS GUI apps get a stripped PATH — resolve to absolute path via login shell
        String resolvedPath = resolveCliPath(settings.cliPath);

        ProcessBuilder pb = new ProcessBuilder(resolvedPath, "-p", prompt);
        pb.redirectErrorStream(true);
        // Close stdin so the CLI never waits for interactive input
        pb.redirectInput(ProcessBuilder.Redirect.PIPE);

        // Augment PATH with common install locations as a fallback
        String home = System.getProperty("user.home");
        Map<String, String> env = pb.environment();
        env.put("PATH", env.getOrDefault("PATH", "")
                + ":/usr/local/bin"
                + ":/opt/homebrew/bin"
                + ":/opt/homebrew/sbin"
                + ":" + home + "/.npm-global/bin"
                + ":" + home + "/.local/bin"
                + ":" + home + "/bin");

        currentProcess = pb.start();
        currentProcess.getOutputStream().close(); // signal EOF on stdin immediately

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(currentProcess.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (cancelled) break;
                onChunk.accept(line + "\n");
            }
        }

        boolean finished = currentProcess.waitFor(CLI_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        if (!finished) {
            currentProcess.destroyForcibly();
            throw new RuntimeException("CLI timed out after " + CLI_TIMEOUT_SECONDS + " seconds.");
        }

        int exitCode = currentProcess.exitValue();
        if (!cancelled && exitCode != 0) {
            throw new RuntimeException("CLI exited with code " + exitCode
                    + ". Check Settings → Tools → PromptMate for the correct CLI path.");
        }
    }

    public void clearHistory() {
        history.clear();
    }

    private String jsonEscape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}
