/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Objects;

/**
 * Bounded render-thread cache of retained UI layers. Entries are matched by key, revision and
 * covered damage; a stale revision resets the slot while keeping its GPU value for reuse.
 */
final class UiRetainedLayerCache<K, V> {
    @FunctionalInterface
    interface KeyMatcher<K> {
        boolean matches(K stored);
    }

    static final class Layer<K, V> {
        private final int slot;
        private K key;
        private long revision;
        private long lastUse;
        private @Nullable NativeDrawScissor damage;
        private @Nullable V value;

        private Layer(int slot) {
            this.slot = slot;
        }

        int slot() {
            return slot;
        }

        K key() {
            return key;
        }

        long revision() {
            return revision;
        }

        @Nullable NativeDrawScissor damage() {
            return damage;
        }

        @Nullable V value() {
            return value;
        }
    }

    private final int maxEntries;
    private final ArrayList<Layer<K, V>> layers;
    private long useCounter;

    UiRetainedLayerCache(int maxEntries) {
        if (maxEntries < 1) throw new IllegalArgumentException("maxEntries must be positive");
        this.maxEntries = maxEntries;
        this.layers = new ArrayList<>(maxEntries);
    }

    @Nullable Layer<K, V> lookup(K key, long revision, @Nullable NativeDrawScissor requiredDamage) {
        if (key == null) return null;
        for (Layer<K, V> layer : layers) {
            if (layer.key != null && layer.revision == revision
                    && layer.key.equals(key) && covers(layer.damage, requiredDamage)) {
                layer.lastUse = ++useCounter;
                return layer;
            }
        }
        return null;
    }

    @Nullable Layer<K, V> lookup(long revision, int damageX, int damageY,
                                 int damageWidth, int damageHeight, KeyMatcher<K> matcher) {
        if (matcher == null) return null;
        for (Layer<K, V> layer : layers) {
            if (layer.key != null && layer.revision == revision
                    && matcher.matches(layer.key)
                    && covers(layer.damage, damageX, damageY, damageWidth, damageHeight)) {
                layer.lastUse = ++useCounter;
                return layer;
            }
        }
        return null;
    }

    Layer<K, V> claim(K key, long revision) {
        Objects.requireNonNull(key, "key");
        for (Layer<K, V> layer : layers) {
            if (key.equals(layer.key)) {
                layer.revision = revision;
                layer.damage = null;
                layer.value = null;
                layer.lastUse = ++useCounter;
                return layer;
            }
        }
        Layer<K, V> target = null;
        for (Layer<K, V> layer : layers) {
            if (layer.key == null) {
                target = layer;
                break;
            }
        }
        if (target == null) {
            if (layers.size() < maxEntries) {
                target = new Layer<>(layers.size());
                layers.add(target);
            } else {
                for (Layer<K, V> layer : layers) {
                    if (target == null || layer.lastUse < target.lastUse) target = layer;
                }
            }
        }
        assert target != null;
        target.key = key;
        target.revision = revision;
        target.damage = null;
        target.value = null;
        target.lastUse = ++useCounter;
        return target;
    }

    void complete(Layer<K, V> layer, @Nullable NativeDrawScissor damage, @Nullable V value) {
        if (layer == null || layer.key == null) return;
        layer.damage = union(layer.damage, damage);
        if (value != null) layer.value = value;
        layer.lastUse = ++useCounter;
    }

    void markDamaged(Layer<K, V> layer, @Nullable NativeDrawScissor damage) {
        if (layer == null || layer.key == null) return;
        layer.damage = union(layer.damage, damage);
        layer.lastUse = ++useCounter;
    }

    void clear() {
        for (Layer<K, V> layer : layers) {
            layer.key = null;
            layer.revision = 0L;
            layer.lastUse = 0L;
            layer.damage = null;
            layer.value = null;
        }
        useCounter = 0L;
    }

    int size() {
        int result = 0;
        for (Layer<K, V> layer : layers) {
            if (layer.key != null) result++;
        }
        return result;
    }

    int capacity() {
        return maxEntries;
    }

    static boolean covers(@Nullable NativeDrawScissor damage, @Nullable NativeDrawScissor required) {
        if (damage == null) return false;
        if (required == null || required.empty()) return true;
        return covers(damage, required.x(), required.y(), required.width(), required.height());
    }

    private static boolean covers(@Nullable NativeDrawScissor damage,
                                  int requiredX, int requiredY, int requiredWidth, int requiredHeight) {
        if (damage == null) return false;
        if (requiredWidth <= 0 || requiredHeight <= 0) return true;
        if (damage.empty()) return false;
        long right = (long) damage.x() + damage.width();
        long bottom = (long) damage.y() + damage.height();
        return damage.x() <= requiredX && damage.y() <= requiredY
                && right >= (long) requiredX + requiredWidth
                && bottom >= (long) requiredY + requiredHeight;
    }

    static @Nullable NativeDrawScissor union(@Nullable NativeDrawScissor first,
                                             @Nullable NativeDrawScissor second) {
        if (first == null) return second;
        if (second == null) return first;
        if (first.empty()) return second;
        if (second.empty()) return first;
        int left = Math.min(first.x(), second.x());
        int top = Math.min(first.y(), second.y());
        long right = Math.max((long) first.x() + first.width(), (long) second.x() + second.width());
        long bottom = Math.max((long) first.y() + first.height(), (long) second.y() + second.height());
        long width = right - left;
        long height = bottom - top;
        if (width > Integer.MAX_VALUE || height > Integer.MAX_VALUE) return null;
        return new NativeDrawScissor(left, top, (int) width, (int) height);
    }
}
