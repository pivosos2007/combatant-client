/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static combatant.client.features.command.Commands.argument;
import static combatant.client.features.command.Commands.executes;
import static combatant.client.features.command.Commands.literal;
import static org.junit.jupiter.api.Assertions.*;

final class CommandManagerTest {

    private final List<ClientCommand> registered = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (ClientCommand cmd : registered) {
            CommandManager.unregisterForTest(cmd);
        }
        registered.clear();
    }

    private void registerTemp(ClientCommand cmd) {
        CommandManager.init();
        CommandManager.register(cmd);
        registered.add(cmd);
    }

    @CommandInfo(id = "itertest_echo", descriptionKey = "test")
    private static final class RecordingCommand implements ClientCommand {
        List<String> lastArgs;

        @Override
        public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
            RequiredArgumentBuilder<CommandContext, String> args = argument("args", CommandArguments.greedyString(),
                    (ctx, token) -> List.of("suggestion:1:" + token));
            args = executes(args, ctx -> lastArgs = ctx.args());
            return executes(root, ctx -> lastArgs = List.of()).then(args);
        }
    }

    @CommandInfo(id = "itertest_tree", descriptionKey = "test")
    private static final class TreeCommand implements ClientCommand {
        String value;

        @Override
        public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
            return root.then(literal("show").then(executes(argument("count", CommandArguments.integer()), ctx -> {
                value = "show:" + ctx.integer("count");
            })));
        }
    }

    @CommandInfo(id = "itertest_boom", descriptionKey = "test")
    private static final class ThrowingCommand implements ClientCommand {
        private final boolean throwInAvailable;

        ThrowingCommand(boolean throwInAvailable) {
            this.throwInAvailable = throwInAvailable;
        }

        @Override
        public boolean isAvailable() {
            if (throwInAvailable) throw new IllegalStateException("available failed");
            return true;
        }

        @Override
        public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
            return executes(root, ctx -> {
                throw new IllegalStateException("execute failed");
            }).then(argument("arg", CommandArguments.string(), (ctx, token) -> {
                throw new IllegalStateException("suggest failed");
            }));
        }
    }

    @CommandInfo(id = "itertest_boom_avail", descriptionKey = "test")
    private static final class ThrowingAvailableCommand implements ClientCommand {
        @Override
        public boolean isAvailable() {
            throw new IllegalStateException("available failed");
        }

        @Override
        public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
            return executes(root, ctx -> { });
        }
    }

    @CommandInfo(id = "itertest_icon", aliases = {"iconalias"}, descriptionKey = "test")
    private static final class TurkishLocaleCommand implements ClientCommand {
        boolean executed;

        @Override
        public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
            return executes(root, ctx -> executed = true);
        }
    }

    @Test
    void tokenizerSupportsQuotesEscapesUnclosedQuotesWindowsPathsAndWhitespace() {
        List<CommandManager.Token> quoted = CommandManager.tokenize(
                "waypoint add \"My \\\"Base\\\"\\\\1\" 10 64 20", 0, 41);
        assertEquals(List.of("waypoint", "add", "My \"Base\"\\1", "10", "64", "20"),
                quoted.stream().map(CommandManager.Token::value).toList());
        assertTrue(quoted.get(2).quoted());

        List<CommandManager.Token> winPath = CommandManager.tokenize(
                "schematic load C:\\Users\\foo\\bar.litematic", 0, 42);
        assertEquals(List.of("schematic", "load", "C:\\Users\\foo\\bar.litematic"),
                winPath.stream().map(CommandManager.Token::value).toList());

        List<CommandManager.Token> unclosed = CommandManager.tokenize(
                "cmd \"arg with sp", 0, 16);
        assertEquals(List.of("cmd", "arg with sp"),
                unclosed.stream().map(CommandManager.Token::value).toList());
        assertTrue(unclosed.get(1).quoted());

        RecordingCommand echo = new RecordingCommand();
        registerTemp(echo);
        assertTrue(CommandManager.handle("  @itertest_echo\t\"My Base\" C:\\a\\b  "));
        assertEquals(List.of("My Base", "C:\\a\\b"), echo.lastArgs);
    }

    @Test
    void suggestProducesAccurateRangesForWhitespaceTabsAndQuotedTokens() {
        RecordingCommand cmd = new RecordingCommand();
        registerTemp(cmd);

        List<Suggestion> hSuggestions = CommandManager.suggest("@h", 2);
        assertFalse(hSuggestions.isEmpty());
        assertTrue(hSuggestions.stream().allMatch(s -> s.getRange().equals(StringRange.between(1, 2))));
        assertTrue(hSuggestions.stream().anyMatch(s -> s.getText().equals("help")));

        List<Suggestion> spaceCmd = CommandManager.suggest("@ help", 6);
        assertFalse(spaceCmd.isEmpty());
        assertTrue(spaceCmd.stream().allMatch(s -> s.getRange().equals(StringRange.between(2, 6))));
        assertTrue(spaceCmd.stream().anyMatch(s -> s.getText().equals("help")));

        String tabInput = "@itertest_echo\tki";
        List<Suggestion> tabSug = CommandManager.suggest(tabInput, tabInput.length());
        assertEquals(1, tabSug.size());
        assertEquals(StringRange.between(15, 17), tabSug.getFirst().getRange());
        assertEquals("suggestion:1:ki", tabSug.getFirst().getText());

        String multiSpaceInput = "@itertest_echo  ki";
        List<Suggestion> multiSug = CommandManager.suggest(multiSpaceInput, multiSpaceInput.length());
        assertEquals(1, multiSug.size());
        assertEquals(StringRange.between(16, 18), multiSug.getFirst().getRange());
        assertEquals("suggestion:1:ki", multiSug.getFirst().getText());

        String quotedInput = "@itertest_echo \"arg with sp";
        List<Suggestion> quotedSug = CommandManager.suggest(quotedInput, quotedInput.length());
        assertEquals(1, quotedSug.size());
        assertEquals(StringRange.between(15, quotedInput.length()), quotedSug.getFirst().getRange());
        assertEquals("suggestion:1:arg with sp", quotedSug.getFirst().getText());
    }

    @Test
    void declarativeTreeParsesTypedArgumentsAndGeneratesUsage() {
        TreeCommand cmd = new TreeCommand();
        registerTemp(cmd);

        assertTrue(CommandManager.usage(cmd).contains("@itertest_tree"));
        assertTrue(CommandManager.usage(cmd).contains("show"));

        assertTrue(CommandManager.handle("@itertest_tree show 7"));
        assertEquals("show:7", cmd.value);

        assertTrue(CommandManager.handle("@itertest_tree show"));
        assertEquals("show:7", cmd.value);
        assertTrue(CommandManager.handle("@itertest_tree show nope"));
        assertEquals("show:7", cmd.value);
        assertTrue(CommandManager.handle("@itertest_tree unknown"));

        List<Suggestion> literalSuggestions = CommandManager.suggest("@itertest_tree sh", "@itertest_tree sh".length());
        assertEquals(1, literalSuggestions.size());
        assertEquals("show", literalSuggestions.getFirst().getText());
    }

    @Test
    void throwingCommandExecuteSuggestAndIsAvailableAreIsolated() {
        ThrowingCommand boom = new ThrowingCommand(false);
        ThrowingAvailableCommand boomAvail = new ThrowingAvailableCommand();
        registerTemp(boom);
        registerTemp(boomAvail);

        assertTrue(CommandManager.handle("@itertest_boom"));
        assertTrue(CommandManager.handle("@itertest_boom_avail"));
        assertTrue(CommandManager.suggest("@itertest_boom ", 15).isEmpty());
        assertTrue(CommandManager.suggest("@itertest_boom_avail ", 21).isEmpty());
        assertDoesNotThrow(() -> CommandManager.suggest("@itertest_boom", 14));
    }

    @Test
    void turkishLocaleResolvesAsciiICommandsCleanly() {
        TurkishLocaleCommand iconCmd = new TurkishLocaleCommand();
        registerTemp(iconCmd);

        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertTrue(CommandManager.handle("@ITERTEST_ICON"));
            assertTrue(iconCmd.executed);

            List<Suggestion> suggestions = CommandManager.suggest("@ITERTEST_ICO", 12);
            assertTrue(suggestions.stream().anyMatch(s -> s.getText().equals("itertest_icon")));
        } finally {
            Locale.setDefault(previous);
        }
    }
}
