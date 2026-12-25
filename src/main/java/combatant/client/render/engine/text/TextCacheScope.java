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
 * Callers must close borrowed glyph leases on the acquiring thread and must not publish
 * sensitive text to other storage. Closing the scope retires its last cache entry; an
 * outstanding borrow can keep that entry alive. This policy neither erases Java strings
 * nor guarantees removal of individual glyph pixels from shared font atlases.
 */
public final class TextCacheScope {
    private static final ScopedValue<PrivateTextShapingSession> PRIVATE = ScopedValue.newInstance();

    private TextCacheScope() { }

    /**
     * Runs a synchronous operation under a fresh private shaping session, including for nested calls.
     * The previous lexical binding is restored and the session retired on normal or exceptional exit.
     * The result is not sanitized; the caller owns its retention policy.
     * @param operation non-null supplier
     * @param <T> result type
     * @return the supplier result
     */
    public static <T> T withoutSharedCaches(Supplier<T> operation) {
        Objects.requireNonNull(operation);
        try (var session = new PrivateTextShapingSession()) {
            return ScopedValue.where(PRIVATE, session).call(operation::get);
        }
    }

    /** Executes the void form of the same scoped policy, retiring the session on exit. */
    public static void runWithoutSharedCaches(Runnable operation) {
        Objects.requireNonNull(operation);
        try (var session = new PrivateTextShapingSession()) {
            ScopedValue.where(PRIVATE, session).run(operation);
        }
    }

    /** Returns the lexical session or null; callers must separately check its thread ownership. */
    static PrivateTextShapingSession privateShaping() {
        return PRIVATE.isBound() ? PRIVATE.get() : null;
    }

    /** Tests lexical admission only, not whether a shared shaping frame is open on this thread. */
    static boolean sharedCachesAllowed() {
        return !PRIVATE.isBound();
    }
}
