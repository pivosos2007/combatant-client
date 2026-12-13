/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;

import java.util.ArrayDeque;
import java.util.Objects;

final class KeyStrokesState {
    private KeyStrokesState() {}

    static float gridWidth(float key, float gap) {
        return 3f * key + 2f * gap;
    }

    static float mouseHeight(float key) {
        return key * (16f / 22f);
    }

    static float spaceHeight(float key) {
        return key * (14.5f / 22f);
    }

    static float inset(float key, float press) {
        return key * 0.05f * ScalarInterpolation.clampUnitIeee(press);
    }

    /** Retargets from the sampled value; timestamps are monotonic milliseconds. */
    static final class Press {
        private boolean initialized;
        private boolean down;
        private float from;
        private long started;
        private long lastPress = Long.MIN_VALUE;
        private float duration;

        float update(boolean target, long now, float speed) {
            if (!initialized) {
                initialized = true;
                down = target;
                from = target ? 1f : 0f;
                started = now;
                duration = 0f;
            } else if (target != down) {
                from = value(now);
                down = target;
                started = now;
                duration = (target ? 550f : 280f) / Math.max(0.01f, speed);
                if (target) lastPress = now;
            }
            return value(now);
        }

        private float value(long now) {
            float target = down ? 1f : 0f;
            float t = duration <= 0f ? 1f : (now - started) / duration;
            return ScalarInterpolation.lerpClampedNativePrecision(from, target, Easing.OUT_CUBIC.applyClampedIeee(t));
        }

        float pressAge(long now, float speed) {
            return lastPress == Long.MIN_VALUE ? 1f
                    : ScalarInterpolation.clampUnitIeee((now - lastPress) * 0.001f * speed);
        }

        void reset() {
            initialized = false;
            lastPress = Long.MIN_VALUE;
        }
    }

    /** Counts physical press events within a rolling one-second monotonic window for one binding. */
    static final class ClickWindow {
        private static final int CAPACITY = 1024;
        private final ArrayDeque<Long> times = new ArrayDeque<>();
        private String binding;

        void add(String key, long now) {
            select(key, now);
            if (times.size() == CAPACITY) times.removeFirst();
            times.addLast(now);
        }

        int count(String key, long now) {
            select(key, now);
            return times.size();
        }

        private void select(String key, long now) {
            if (!Objects.equals(binding, key)) {
                times.clear();
                binding = key;
            }
            while (!times.isEmpty() && now - times.peekFirst() >= 1000L) times.removeFirst();
        }

        void clear() {
            times.clear();
            binding = null;
        }
    }
}
