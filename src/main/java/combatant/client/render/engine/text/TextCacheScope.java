/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.text;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * Lexical admission policy for sensitive text processing. During the operation,
 * Combatant's shared shaping, glyph ID and fallback width caches are bypassed.
 * Only the latest exact shaped run is retained within each operation on its owner thread.
 * Callers must close borrowed glyph leases and must not publish sensitive text to other storage.
 */
public final class TextCacheScope {
    private static final ScopedValue<PrivateTextShapingSession> PRIVATE = ScopedValue.newInstance();

    private TextCacheScope() { }

    public static <T> T withoutSharedCaches(Supplier<T> operation) {
        Objects.requireNonNull(operation);
        try (var session = new PrivateTextShapingSession()) {
            return ScopedValue.where(PRIVATE, session).call(operation::get);
        }
    }

    public static void runWithoutSharedCaches(Runnable operation) {
        Objects.requireNonNull(operation);
        try (var session = new PrivateTextShapingSession()) {
            ScopedValue.where(PRIVATE, session).run(operation);
        }
    }

    static PrivateTextShapingSession privateShaping() {
        return PRIVATE.isBound() ? PRIVATE.get() : null;
    }

    static boolean sharedCachesAllowed() {
        return !PRIVATE.isBound();
    }
}
