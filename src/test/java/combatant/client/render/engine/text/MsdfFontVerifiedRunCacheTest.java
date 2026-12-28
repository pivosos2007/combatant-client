/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.text;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class MsdfFontVerifiedRunCacheTest {
    @Test
    void privateRunsCannotReadReplaceOrPopulateSharedEntries() {
        var cache = new MsdfFont.VerifiedRunCache();
        cache.put("public", 1, true);
        TextCacheScope.runWithoutSharedCaches(() -> {
            assertNull(cache.get("public", 1));
            cache.put("public", 1, false);
            cache.put("private", 1, true);
            assertNull(cache.get("private", 1));
        });
        assertEquals(Boolean.TRUE, cache.get("public", 1));
        assertNull(cache.get("private", 1));
        assertNull(cache.get("public", 2));
        cache.put("public", 2, false);
        assertEquals(Boolean.FALSE, cache.get("public", 2));
        cache.clear();
        assertNull(cache.get("public", 2));
    }
}
