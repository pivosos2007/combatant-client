/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.text;

import java.awt.Font;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class PrivateTextShapingSessionTest {
    private static final OpenTypeShaper FACE = OpenTypeShaper.fromFont(new Font("Dialog", Font.PLAIN, 12));
    private static final OpenTypeShaper OTHER = OpenTypeShaper.fromFont(new Font("Dialog", Font.PLAIN, 12));

    @Test
    void exactTextAndFaceReuseLatestEntryWithoutKeepingEarlierPrefixes() {
        TextCacheScope.runWithoutSharedCaches(() -> {
            var session = TextCacheScope.privateShaping();
            var first = session.acquire(FACE, "office");
            try (var run = FACE.shape(new String("office"))) {
                assertSame(first, session.acquire(FACE, "office"));
                assertTrue(run.advance() > 0);
                int glyph = run.glyphId(0);
                var prefix = session.acquire(FACE, "off");
                assertNotSame(first, prefix);
                assertThrows(IllegalStateException.class, first::borrow);
                assertEquals(glyph, run.glyphId(0));
                var repeated = session.acquire(FACE, "office");
                assertNotSame(first, repeated);
                assertNotSame(repeated, session.acquire(OTHER, "office"));
            }
        });
    }

    @Test
    void nestedOperationHasIndependentStorageAndRestoresOuterEntry() {
        TextCacheScope.runWithoutSharedCaches(() -> {
            var outer = TextCacheScope.privateShaping();
            var entry = outer.acquire(FACE, "same");
            assertThrows(IllegalArgumentException.class, () -> TextCacheScope.runWithoutSharedCaches(() -> {
                var inner = TextCacheScope.privateShaping();
                assertNotSame(outer, inner);
                assertNotSame(entry, inner.acquire(FACE, "same"));
                throw new IllegalArgumentException("test failure");
            }));
            assertSame(outer, TextCacheScope.privateShaping());
            assertSame(entry, outer.acquire(FACE, "same"));
        });
        assertNull(TextCacheScope.privateShaping());
        assertTrue(TextCacheScope.sharedCachesAllowed());
    }

    @Test
    void closingSessionRetiresEntryButDoesNotInvalidateAnExistingLease() {
        var session = new PrivateTextShapingSession();
        var entry = session.acquire(FACE, "held");
        try (var run = entry.borrow()) {
            int glyph = run.glyphId(0);
            session.close();
            assertThrows(IllegalStateException.class, () -> session.acquire(FACE, "held"));
            assertThrows(IllegalStateException.class, entry::borrow);
            assertEquals(glyph, run.glyphId(0));
        } finally {
            session.close();
        }
    }

    @Test
    void emptyTextAndDistinctFontIdentityAreAdmitted() {
        TextCacheScope.runWithoutSharedCaches(() -> {
            var session = TextCacheScope.privateShaping();
            var first = session.acquire(FACE, "");
            try (var empty = FACE.shape("")) {
                assertEquals(0, empty.glyphCount());
                assertSame(first, session.acquire(FACE, ""));
                assertNotSame(first, session.acquire(OTHER, ""));
            }
        });
    }
}
