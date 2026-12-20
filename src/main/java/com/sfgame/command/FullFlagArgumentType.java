package com.sfgame.command;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.network.chat.Component;

import java.util.concurrent.CompletableFuture;

/**
 * Optional {@code full} flag for add-box commands. It intentionally provides no
 * tab completion, while rejecting any other word so Brigadier can fall through
 * to sibling arguments such as the point id.
 */
public final class FullFlagArgumentType implements ArgumentType<String> {
    public static final FullFlagArgumentType INSTANCE = new FullFlagArgumentType();
    private static final SimpleCommandExceptionType INVALID = new SimpleCommandExceptionType(
            Component.literal("Expected full"));

    public FullFlagArgumentType() {
    }

    @Override
    public String parse(StringReader reader) throws CommandSyntaxException {
        String word = reader.readUnquotedString();
        if (!"full".equals(word)) throw INVALID.createWithContext(reader);
        return word;
    }

    @Override
    public <S> CompletableFuture<Suggestions> listSuggestions(CommandContext<S> context, SuggestionsBuilder builder) {
        return builder.buildFuture();
    }
}
