/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.text;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ServerChatTest {
    @Test
    void normalizesOnlyTheCommandBoundaries() {
        assertEquals("", ServerChat.normalizeCommand(null));
        assertEquals("", ServerChat.normalizeCommand(" \t/ /\n/ "));
        assertEquals("say  a/b /", ServerChat.normalizeCommand(" \t/ /say  a/b /\n"));
        assertEquals("say /help", ServerChat.normalizeCommand("say /help"));
        assertEquals("say", ServerChat.normalizeCommand("\u2003/\u3000say\u2003"));
        assertEquals("\u00a0/say\u00a0", ServerChat.normalizeCommand(" \u00a0/say\u00a0 "));
    }

    @Test
    void matchesPreviousNormalizationAcrossBoundaryCombinations() {
        String[] parts = {"", " ", "\t", "/", " / ", "//", "\u2003", "\u00a0", "\ud83d\ude00", "say /help"};
        for (String a : parts) {
            for (String b : parts) {
                for (String c : parts) {
                    String raw = a + b + c;
                    String expected = raw.strip();
                    while (expected.startsWith("/")) expected = expected.substring(1).stripLeading();
                    assertEquals(expected, ServerChat.normalizeCommand(raw), raw);
                }
            }
        }
    }

    @Test
    void longSlashPrefixDoesNotChangeTheBody() {
        assertEquals("say /help", ServerChat.normalizeCommand("/ ".repeat(4096) + "say /help  "));
    }
}
