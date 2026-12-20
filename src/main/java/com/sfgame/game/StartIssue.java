package com.sfgame.game;

import javax.annotation.Nullable;

/** One start-validation problem with an optional chat-fill quick-fix command. */
public record StartIssue(String message, @Nullable String suggestedCommand) {
    public StartIssue {
        message = message == null ? "" : message;
        if (suggestedCommand != null && suggestedCommand.isBlank()) suggestedCommand = null;
    }

    public static StartIssue of(String message) {
        return new StartIssue(message, null);
    }

    public static StartIssue suggestion(String message, @Nullable String command) {
        return new StartIssue(message, command);
    }

    public boolean hasSuggestion() {
        return suggestedCommand != null && !suggestedCommand.isBlank();
    }
}
