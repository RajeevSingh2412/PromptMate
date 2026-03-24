package org.promptmate.promptmate.toolwindow;

public class CodeBlock {
    public final int    index;
    public final String language;
    public final String content;
    /** Project-relative path supplied by Claude, e.g. "src/main/java/Foo.java". Null if unknown. */
    public final String filePath;

    public CodeBlock(int index, String language, String content, String filePath) {
        this.index    = index;
        this.language = language;
        this.content  = content;
        this.filePath = filePath;
    }

    /** Short display name shown on the Apply button. */
    public String label() {
        if (filePath != null && !filePath.isBlank()) {
            int slash = Math.max(filePath.lastIndexOf('/'), filePath.lastIndexOf('\\'));
            return slash >= 0 ? filePath.substring(slash + 1) : filePath;
        }
        String lang = language.isBlank() ? "code" : language;
        return "Block " + (index + 1) + " (" + lang + ")";
    }

    /** True when Claude indicated this is a new file (path given but file doesn't exist yet — resolved at apply time). */
    public boolean hasFilePath() {
        return filePath != null && !filePath.isBlank();
    }
}
