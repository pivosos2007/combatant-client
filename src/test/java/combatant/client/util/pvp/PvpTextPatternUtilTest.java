/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.pvp;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class PvpTextPatternUtilTest {
    @BeforeEach
    void clearPatternCache() {
        PvpTextPatternUtil.clearPatternCache();
    }

    @Test
    void validPatternIsCompiledOnceAndReused() {
        Set<String> patterns = PvpTextPatternUtil.linkedSet("^PvP\\s+начат$");
        assertNotNull(PvpTextPatternUtil.match("PvP начат", patterns));
        assertEquals(1, PvpTextPatternUtil.cachedPatternCount());
        assertNotNull(PvpTextPatternUtil.match("pvP НАЧАТ", patterns));
        assertEquals(1, PvpTextPatternUtil.cachedPatternCount());
    }

    @Test
    void invalidPatternIsCachedAsSentinelAndNeverThrowsRepeatedly() {
        List<String> patterns = Arrays.asList("[unclosed", "  ", null);
        assertDoesNotThrow(() -> assertNull(PvpTextPatternUtil.match("anything", patterns)));
        assertEquals(1, PvpTextPatternUtil.cachedPatternCount());
        assertDoesNotThrow(() -> assertNull(PvpTextPatternUtil.match("anything else", patterns)));
        assertEquals(1, PvpTextPatternUtil.cachedPatternCount());

        List<String> mixed = List.of("[unclosed", "PvP\\s+начат");
        assertNotNull(PvpTextPatternUtil.match("PvP начат", mixed));
        assertEquals(2, PvpTextPatternUtil.cachedPatternCount());
    }

    @Test
    void patternCacheIsBounded() {
        for (int i = 0; i < PvpTextPatternUtil.MAX_CACHED_PATTERNS + 44; i++) {
            assertNull(PvpTextPatternUtil.match("no match", List.of("^needle-" + i + "$")));
        }
        assertEquals(PvpTextPatternUtil.MAX_CACHED_PATTERNS, PvpTextPatternUtil.cachedPatternCount());
        assertTrue(PvpTextPatternUtil.cachedPatternCount() <= 256);
    }

    @Test
    void blankNullAndEmptyPatternInputsKeepLegacyBehavior() {
        Set<String> patterns = Set.of("anything");
        assertNull(PvpTextPatternUtil.match(null, patterns));
        assertNull(PvpTextPatternUtil.match("", patterns));
        assertNull(PvpTextPatternUtil.match("   ", patterns));
        assertNull(PvpTextPatternUtil.match("anything", null));
        assertFalse(PvpTextPatternUtil.matchesAny(null, patterns));
        assertTrue(PvpTextPatternUtil.matchesAny("anything", patterns));
        assertEquals(1, PvpTextPatternUtil.cachedPatternCount());
        assertNull(PvpTextPatternUtil.match("anything", new LinkedHashSet<>()));
        assertEquals(1, PvpTextPatternUtil.cachedPatternCount());
    }

    @Test
    void namedAndNumberedGroupsAndLegacyNormalizationArePreserved() {
        Set<String> patterns = PvpTextPatternUtil.linkedSet(
                "бой\\s+(?<opponent>[A-Za-z0-9_]+)\\s+(?<seconds>[0-9]+(?:[.,][0-9]+)?)\\s*сек\\s*(?<health>[0-9]+)");
        PvpTextPatternUtil.Match match = PvpTextPatternUtil.match("§a  бой Steve 12,5 сек 20  §r", patterns);
        assertNotNull(match);
        assertEquals("Steve", match.opponentName());
        assertEquals(12.5f, match.secondsLeft().floatValue(), 0.0001f);
        assertEquals(Integer.valueOf(20), match.opponentHealth());
    }

    @Test
    void unnamedFirstGroupIsUsedAsOpponentFallback() {
        Set<String> patterns = Set.of("бой\\s+([A-Za-z0-9_]+)");
        PvpTextPatternUtil.Match match = PvpTextPatternUtil.match("бой Alex", patterns);
        assertNotNull(match);
        assertEquals("Alex", match.opponentName());
        assertNull(match.secondsLeft());
        assertNull(match.opponentHealth());
    }

    @Test
    void namedCapturesTakePriorityButBlankOrUnmatchedCapturesUseFallbacks() {
        var patterns = List.of("^(Alex):(?<opponent>[^:]*):(?<seconds>\\d+)?,(?<time>\\d+):(?<hp>[^:]*):(?<health>\\d+)$");
        assertEquals(new PvpTextPatternUtil.Match("Steve", 12f, 8),
                PvpTextPatternUtil.match("Alex: Steve :12,42:8:20", patterns));
        assertEquals(new PvpTextPatternUtil.Match("Alex", 42f, 20),
                PvpTextPatternUtil.match("Alex:  :,42:\u2003:20", patterns));
        assertEquals(new PvpTextPatternUtil.Match("Alex", 42f, null),
                PvpTextPatternUtil.match("Alex::,42:oops:20", patterns));
    }

    @Test
    void exitChecksStopAtFirstMatchEvenWithInvalidNumericCaptures() {
        var exit = List.of("[", "exit (?<seconds>\\w+) (?<hp>\\w+)", "unused");
        var result = PvpTabParser.parse("§cexit bad number", List.of("exit"), exit);
        assertEquals(PvpOverlayParser.Result.exited(), result);
        assertTrue(PvpTextPatternUtil.matchesAny("§cexit bad number", exit));
        assertEquals(2, PvpTextPatternUtil.cachedPatternCount());
        assertEquals(new PvpTextPatternUtil.Match("bad", null, null),
                PvpTextPatternUtil.match("exit bad number", exit));
    }

    @Test
    void normalizedOverloadsMatchRawOverloads() {
        Set<String> patterns = PvpTextPatternUtil.linkedSet("бой\\s+(?<opponent>\\w+)");
        String raw = "§c  бой _Steve_  ";
        String normalized = PvpTextPatternUtil.normalize(raw);
        assertEquals("бой _Steve_", normalized);
        assertEquals(PvpTextPatternUtil.match(raw, patterns), PvpTextPatternUtil.matchNormalized(normalized, patterns));
        assertEquals(PvpTextPatternUtil.matchesAny(raw, patterns),
                PvpTextPatternUtil.matchesAnyNormalized(normalized, patterns));
        assertNull(PvpTextPatternUtil.matchNormalized(null, patterns));
        assertNull(PvpTextPatternUtil.matchNormalized("   ", patterns));
        assertNull(PvpTextPatternUtil.matchNormalized("бой Alex", null));
        assertFalse(PvpTextPatternUtil.matchesAnyNormalized("   ", patterns));
    }

    @Test
    void defaultChatParserBehaviorIsUnchanged() {
        PvpChatParser.Result give = PvpChatParser.parse("§aВы бросили PvP вызов игроку Steve_1");
        assertNotNull(give);
        assertEquals(PvpTagSource.GIVEN, give.source());
        assertEquals("Steve_1", give.opponentName());
        assertTrue(give.active());
        assertFalse(give.exit());

        PvpChatParser.Result receive = PvpChatParser.parse("  Вам был брошен PvP вызов игроком Alex  ");
        assertNotNull(receive);
        assertEquals(PvpTagSource.RECEIVED, receive.source());
        assertEquals("Alex", receive.opponentName());
        assertTrue(receive.active());
        assertFalse(receive.exit());

        PvpChatParser.Result active = PvpChatParser.parse("вы вошли в режим pvp");
        assertNotNull(active);
        assertEquals(PvpTagSource.UNKNOWN, active.source());
        assertTrue(active.active());
        assertFalse(active.exit());

        PvpChatParser.Result exit = PvpChatParser.parse("§cPVP окончено");
        assertNotNull(exit);
        assertTrue(exit.exit());
        assertFalse(exit.active());

        assertNull(PvpChatParser.parse(null));
        assertNull(PvpChatParser.parse("   "));
        assertNull(PvpChatParser.parse("§a§c"));
        assertNull(PvpChatParser.parse("совсем другое сообщение"));
    }

    @Test
    void parsersAcceptInvalidPatternsAndReuseCache() {
        List<String> invalid = Arrays.asList("[unclosed", "  ", null);
        assertNull(PvpChatParser.parse("любой текст", invalid, invalid, invalid, invalid));
        assertNull(PvpOverlayParser.parse("любой текст", invalid, invalid));
        assertNull(PvpTabParser.parse("любой текст", invalid, invalid));

        Set<String> active = PvpTextPatternUtil.linkedSet("PVP\\s+активен");
        Set<String> exit = PvpTextPatternUtil.linkedSet("не\\s+в\\s+бою");
        PvpOverlayParser.Result overlay = PvpOverlayParser.parse("§e  PVP активен  ", active, exit);
        assertNotNull(overlay);
        assertTrue(overlay.active());
        assertFalse(overlay.exit());
        assertNull(overlay.secondsLeft());
        assertNull(overlay.opponentName());
        assertNull(overlay.opponentHealth());

        PvpOverlayParser.Result overlayExit = PvpOverlayParser.parse("§cне в бою", active, exit);
        assertNotNull(overlayExit);
        assertTrue(overlayExit.exit());
        assertFalse(overlayExit.active());

        PvpOverlayParser.Result tab = PvpTabParser.parse("§e  PVP активен  ", active, exit);
        assertNotNull(tab);
        assertTrue(tab.active());
        assertFalse(tab.exit());

        PvpOverlayParser.Result tabExit = PvpTabParser.parse("§cне в бою", active, exit);
        assertNotNull(tabExit);
        assertTrue(tabExit.exit());

        assertEquals(3, PvpTextPatternUtil.cachedPatternCount());
    }

    @Test
    void defaultOverlayAndTabParserBehaviorIsUnchanged() {
        PvpOverlayParser.Result overlay = PvpOverlayParser.parse("[PvP] 12.5 сек. Steve (20)");
        assertNotNull(overlay);
        assertTrue(overlay.active());
        assertFalse(overlay.exit());
        assertEquals(12.5f, overlay.secondsLeft().floatValue(), 0.0001f);
        assertEquals("Steve", overlay.opponentName());
        assertEquals(Integer.valueOf(20), overlay.opponentHealth());

        PvpOverlayParser.Result overlayExit = PvpOverlayParser.parse("Вы больше не в бою");
        assertNotNull(overlayExit);
        assertTrue(overlayExit.exit());
        assertFalse(overlayExit.active());

        PvpOverlayParser.Result tab = PvpTabParser.parse(
                "§7[PvP] §f7 сек. Alex (18)",
                PvpOverlayParser.defaultActivePatterns(),
                PvpOverlayParser.defaultExitPatterns());
        assertNotNull(tab);
        assertTrue(tab.active());
        assertFalse(tab.exit());
        assertEquals(7f, tab.secondsLeft().floatValue(), 0.0001f);
        assertEquals("Alex", tab.opponentName());
        assertEquals(Integer.valueOf(18), tab.opponentHealth());

        PvpOverlayParser.Result tabExit = PvpTabParser.parse("§cне в бою",
                PvpOverlayParser.defaultActivePatterns(), PvpOverlayParser.defaultExitPatterns());
        assertNotNull(tabExit);
        assertTrue(tabExit.exit());
        assertNull(PvpTabParser.parse(null, PvpOverlayParser.defaultActivePatterns(), PvpOverlayParser.defaultExitPatterns()));
        assertNull(PvpOverlayParser.parse("§a", PvpOverlayParser.defaultActivePatterns(), PvpOverlayParser.defaultExitPatterns()));
    }
}
