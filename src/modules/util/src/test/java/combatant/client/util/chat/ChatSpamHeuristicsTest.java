/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.chat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ChatSpamHeuristicsTest {
    @Test
    void longLowVowelTokensStillRequireEnoughDistinctCodePoints() {
        assertTrue(ChatSpamHeuristics.isLikelyGibberish("bcdfghjklmnpqrstvwxzBCDFGHJKLMNPQRSTVWXZ"));
        assertFalse(ChatSpamHeuristics.isLikelyGibberish("bcdbddbccdbbcdcbdbcddbccbbdcbdcb"));
    }

    @Test
    void distinctnessIsCaseFoldedAndCountsSupplementaryCharactersOnce() {
        assertFalse(ChatSpamHeuristics.isLikelyGibberish("bCdBddBCCdBbCDcbDBcDdbCCbbdCBdcB"));
        // Distinct supplementary letters participate in the same code-point statistics.
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 32; i++) text.appendCodePoint(0x10400 + i);
        assertTrue(ChatSpamHeuristics.isLikelyGibberish(text.toString()));
    }

    @Test
    void ordinaryTextAndEarlierNoiseRulesRemainIndependentOfDistinctness() {
        assertFalse(ChatSpamHeuristics.isLikelyGibberish("Please meet me near the village after sunset."));
        assertTrue(ChatSpamHeuristics.isLikelyGibberish("aaaaaaaaaaaaaaaaaaaa"));
        assertTrue(ChatSpamHeuristics.isLikelyGibberish("abcd abcd abcd abcd abcd"));
    }
}
