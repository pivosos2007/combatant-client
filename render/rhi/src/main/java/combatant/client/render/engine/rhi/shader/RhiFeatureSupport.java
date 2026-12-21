/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/**
 * Reports whether a queried operation is supported and, if not, a suggested recovery category.
 * The result describes the query that produced it; it does not reserve resources, execute a
 * fallback, or guarantee that allocation or a later native operation will succeed.
 *
 * @param supported whether the queried operation passed its support checks
 * @param reason diagnostic explanation; null is normalized to an empty string
 * @param fallback suggested consumer action; null selects NONE for support and DISABLE_CONSUMER
 *                 for refusal
 */
public record RhiFeatureSupport(boolean supported,
                                String reason,
                                Fallback fallback) {
    /** Advisory categories; the consumer must decide whether the proposed recovery is acceptable. */
    public enum Fallback {
        /** No recovery category supplied. */
        NONE,
        /** Disable the operation that requires the unsupported feature. */
        DISABLE_CONSUMER,
        /** Retry with smaller dimensions or fewer mip levels. */
        REDUCE_RESOURCE,
        /** Choose another format and query it independently. */
        ALTERNATE_FORMAT,
        /** Omit a nonessential usage or view requirement if the consumer permits it. */
        DROP_OPTIONAL_USAGE,
        /** Recreate the allocation with the missing usage bits, subject to a new support query. */
        RECREATE_WITH_REQUIRED_USAGE
    }

    /**
     * Normalizes missing diagnostics and fallback categories. An explicit NONE is also
     * permitted for an unsupported operation; support must be read from {@code supported}.
     *
     * @throws IllegalArgumentException if support is reported with a non-NONE fallback
     */
    public RhiFeatureSupport {
        reason = reason == null ? "" : reason;
        fallback = fallback == null ? (supported ? Fallback.NONE : Fallback.DISABLE_CONSUMER) : fallback;
        if (supported && fallback != Fallback.NONE) {
            throw new IllegalArgumentException("Supported feature cannot require a fallback");
        }
    }

    /** @return support with no diagnostic text or fallback requirement */
    public static RhiFeatureSupport available() {
        return new RhiFeatureSupport(true, "", Fallback.NONE);
    }

    /**
     * Reports refusal without performing the suggested recovery.
     *
     * @param reason diagnostic text, or null for an empty explanation
     * @param fallback recovery category, or null for DISABLE_CONSUMER
     * @return an unsupported result with the normalized diagnostic and category
     */
    public static RhiFeatureSupport unsupported(String reason, Fallback fallback) {
        return new RhiFeatureSupport(false, reason, fallback);
    }
}
