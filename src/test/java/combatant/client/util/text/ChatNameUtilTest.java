/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.text;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class ChatNameUtilTest {
    @Test
    void filtersExactlyAsciiAndRetainsLengthBoundaries() {
        assertEquals("Ab_09", ChatNameUtil.normalizeNickCandidate("!Aéb_😀09-"));
        assertEquals("", ChatNameUtil.normalizeNickCandidate(null));
        assertFalse(ChatNameUtil.isNickLike(null));
        assertFalse(ChatNameUtil.isNickLike("a!b"));
        assertTrue(ChatNameUtil.isNickLike("a!b_c"));
        assertTrue(ChatNameUtil.isNickLike("x".repeat(32)));
        assertFalse(ChatNameUtil.isNickLike("x".repeat(33)));
    }

    @Test
    void preservesHeuristicOrderingAndDelimiterRules() {
        assertEquals(List.of("Alice", "Bob"),
                ChatNameUtil.extractNicks("§a[VIP] * Alice alice Bob[Tag] : ignored"));
        assertEquals("Alice", ChatNameUtil.extractNick("Alice» Bob: ignored"));
        assertEquals(List.of(), ChatNameUtil.extractNicks("[tag:VIP] Alice > message"));
        assertEquals(List.of("Alice"), ChatNameUtil.extractNicks("Alice [unclosed Bob"));
        assertEquals("", ChatNameUtil.extractNick(null));
    }
}
