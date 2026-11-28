/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals.brewviewer;

final class BrewTiming {
    static final long CACHE_TICKS = 600;
    static final long OPEN_TIMEOUT_NANOS = 1_500_000_000L;

    private BrewTiming() {}

    static boolean fresh(long observed, long now) {
        return now >= observed && now - observed <= CACHE_TICKS;
    }

    static boolean withinOpenWindow(long sent, long now) {
        return now - sent >= 0 && now - sent <= OPEN_TIMEOUT_NANOS;
    }

    static boolean valid(int remaining, int total) {
        return remaining >= 0 && total >= remaining;
    }

    static boolean ready(boolean contents, int properties, int remaining, int total) {
        return contents && (properties & 0b1111) == 0b1111 && valid(remaining, total);
    }

    static double remaining(int observed, long age, boolean live, float partialTick) {
        if (observed <= 0 || age < 0) return 0.0;
        double partial = Float.isFinite(partialTick) ? Math.max(0.0, Math.min(1.0, partialTick)) : 0.0;
        double elapsed = live ? 0.0 : age + partial;
        return Math.max(0.0, observed - elapsed);
    }

    static double seconds(double remaining, double tickRate) {
        return Double.isFinite(remaining) && Double.isFinite(tickRate) && tickRate > 0.0
                ? Math.max(0.0, remaining) / tickRate : 0.0;
    }

    static double progress(double remaining, int total) {
        if (!Double.isFinite(remaining) || total <= 0) return 0.0;
        return Math.max(0.0, Math.min(1.0, 1.0 - remaining / total));
    }
}
