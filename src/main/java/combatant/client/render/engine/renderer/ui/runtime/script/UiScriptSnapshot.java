/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A detached Java/JS value graph safe to hand to a V8 worker. */
final class UiScriptSnapshot {
    private UiScriptSnapshot() {
    }

    static Map<String, Object> capture(Map<String, ?> props) {
        if (props instanceof UiScriptDataStore.Snapshot snapshot) return snapshot;
        if (props == null || props.isEmpty()) return Map.of();
        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) copy(props, new Capture(), 0);
        return result;
    }

    static Object captureField(Object value) {
        return copy(value, new Capture(), 1);
    }

    private static final class Capture {
        final IdentityHashMap<Object, Boolean> visiting = new IdentityHashMap<>();
        int values;
    }

    private static Object copy(Object value, Capture capture, int depth) {
        if (depth > UiScriptPacket.MAX_DEPTH || ++capture.values > UiScriptPacket.MAX_VALUES) {
            throw new IllegalArgumentException("UI snapshot value limit exceeded");
        }
        if (value instanceof java.math.BigDecimal) {
            throw new IllegalArgumentException("BigDecimal has no lossless JavaScript numeric representation; provide a string or explicit number");
        }
        // Native Minecraft items cannot cross into the worker/V8 isolate. Capture
        // only plain, immutable JS-visible metadata on the caller (render) thread.
        // The real ItemStack is supplied to ui.item through the existing live
        // render-thread prop patches, preserving components, models and glint.
        if (value instanceof ItemStack stack) {
            Map<String, Object> metadata = itemStackSnapshot(stack);
            countLeafChildren(metadata.size(), capture, depth);
            return metadata;
        }
        if (value == null || value instanceof String || value instanceof Boolean
                || value instanceof Character || value instanceof Enum<?>
                || value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long
                || value instanceof Float || value instanceof Double
                || value instanceof java.math.BigInteger) {
            return value;
        }
        // Mutable integral counters must be detached without losing high bits.
        if (value instanceof java.util.concurrent.atomic.AtomicInteger n) return n.get();
        if (value instanceof java.util.concurrent.atomic.AtomicLong n) return n.get();
        if (value instanceof java.util.concurrent.atomic.LongAdder n) return n.sum();
        if (value instanceof java.util.concurrent.atomic.LongAccumulator n) return n.get();
        if (value instanceof Number number) return number.doubleValue();
        if (value instanceof UiScriptValueVector.ListView view && view.isPackedArray()) {
            countLeafChildren(view.size(), capture, depth);
            return view;
        }
        if (value.getClass().isArray() && value.getClass().getComponentType().isPrimitive()) {
            int length = Array.getLength(value);
            countLeafChildren(length, capture, depth);
            return UiScriptValueVector.copyPrimitiveArray(value, length);
        }
        if (capture.visiting.put(value, Boolean.TRUE) != null) {
            throw new IllegalArgumentException("Cyclic JS props cannot be snapshotted.");
        }
        try {
            if (value instanceof Map<?, ?> raw) {
                if (raw.size() > UiScriptPacket.MAX_VALUES - capture.values) throw new IllegalArgumentException("UI snapshot record too large");
                String[] mapKeys = new String[raw.size()];
                Object[] mapValues = new Object[raw.size()];
                int count = 0;
                for (Map.Entry<?, ?> entry : raw.entrySet()) {
                    if (entry.getKey() != null) {
                        boolean stringKey = entry.getKey() instanceof String;
                        String key = stringKey ? (String) entry.getKey() : String.valueOf(entry.getKey());
                        Object copied = copy(entry.getValue(), capture, depth + 1);
                        if (!stringKey) {
                            for (int i = 0; i < count; i++) {
                                if (mapKeys[i].equals(key))
                                    throw new IllegalArgumentException("Duplicate UI snapshot record key: " + key);
                            }
                        }
                        mapKeys[count] = key;
                        mapValues[count] = copied;
                        count++;
                    }
                }
                return count == raw.size() ? new SnapshotMap(mapKeys, mapValues)
                        : new SnapshotMap(java.util.Arrays.copyOf(mapKeys, count), java.util.Arrays.copyOf(mapValues, count));
            }
            if (value instanceof Iterable<?> source) {
                ArrayList<Object> out = new ArrayList<>();
                for (Object item : source) out.add(copy(item, capture, depth + 1));
                return new SnapshotList(out.toArray());
            }
            if (value instanceof Object[] array) {
                int length = array.length;
                if (length > UiScriptPacket.MAX_VALUES - capture.values) throw new IllegalArgumentException("UI snapshot array too large");
                Object[] out = new Object[length];
                for (int i = 0; i < length; i++) out[i] = copy(array[i], capture, depth + 1);
                return new SnapshotList(out);
            }
            // Never expose a mutable Minecraft or UI object to an off-thread engine.
            throw new IllegalArgumentException("Unsupported async JS prop type: " + value.getClass().getName());
        } finally {
            capture.visiting.remove(value);
        }
    }

    private static void countLeafChildren(int length, Capture capture, int depth) {
        if (length > UiScriptPacket.MAX_VALUES - capture.values
                || length != 0 && depth >= UiScriptPacket.MAX_DEPTH) {
            throw new IllegalArgumentException("UI snapshot child value limit exceeded");
        }
        capture.values += length;
    }

    private static Map<String, Object> itemStackSnapshot(ItemStack stack) {
        if (stack.isEmpty()) return Map.of("empty", true);
        String[] keys = {"item", "count", "damage", "maxDamage", "componentsHash", "empty"};
        Object[] values = {
                BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                stack.getCount(),
                stack.getDamageValue(),
                stack.getMaxDamage(),
                stack.getComponents().hashCode(),
                Boolean.FALSE
        };
        return new SnapshotMap(keys, values);
    }

    static long fuzzyHash(Object value) {
        if (value instanceof SnapshotMap map) return map.fuzzyHash;
        if (value instanceof SnapshotList list) return list.fuzzyHash;
        if (value == null) return 0x9e3779b97f4a7c15L;
        return mix64(value.hashCode());
    }

    static long fuzzyHash2(Object value) {
        if (value instanceof SnapshotMap map) return map.fuzzyHash2;
        if (value instanceof SnapshotList list) return list.fuzzyHash2;
        if (value == null) return 0xc2b2ae3d27d4eb4fL;
        return mix64b(value.hashCode());
    }

    static long mix64(long value) {
        long x = value * 0x9e3779b97f4a7c15L;
        x ^= x >>> 30;
        x *= 0xbf58476d1ce4e5b9L;
        x ^= x >>> 27;
        return x;
    }

    static long mix64b(long value) {
        long x = (value ^ 0x2545F4914F6CDD1DL) * 0x94D049BB133111EBL;
        x ^= x >>> 31;
        x *= 0xD6E8FEB86659FD93L;
        x ^= x >>> 32;
        return x;
    }

    /**
     * Insertion-ordered immutable snapshot map with dual structural hashes so retained value
     * comparisons resolve unchanged and changed subtrees in constant time.
     */
    static final class SnapshotMap extends java.util.AbstractMap<String, Object> {
        final String[] keys;
        final Object[] values;
        final int[] hashes;
        final int[] table;
        final int mask;
        final long fuzzyHash;
        final long fuzzyHash2;
        final int standardHash;

        SnapshotMap(String[] keys, Object[] values) {
            this.keys = keys;
            this.values = values;
            int size = keys.length;
            this.hashes = new int[size];
            int fit = Math.max(4, Integer.highestOneBit(Math.max(1, size * 2 - 1)) << 1);
            this.table = new int[fit];
            this.mask = fit - 1;
            long fuzzy = size * 0x9e3779b97f4a7c15L;
            long fuzzy2 = size * 0xc2b2ae3d27d4eb4fL;
            int hash = 0;
            for (int i = 0; i < size; i++) {
                int keyHash = keys[i].hashCode();
                hashes[i] = keyHash;
                int slot = spread(keyHash) & mask;
                while (table[slot] != 0) slot = (slot + 1) & mask;
                table[slot] = i + 1;
                Object value = values[i];
                hash += keyHash ^ (value == null ? 0 : value.hashCode());
                long keyFuzzy = mix64(keyHash & 0xffffffffL);
                long keyFuzzy2 = mix64b(keyHash & 0xffffffffL);
                fuzzy ^= keyFuzzy ^ fuzzyHash(value);
                fuzzy2 ^= keyFuzzy2 ^ fuzzyHash2(value);
            }
            this.fuzzyHash = mix64(fuzzy);
            this.fuzzyHash2 = mix64b(fuzzy2);
            this.standardHash = hash;
        }

        private static int spread(int h) {
            return h ^ (h >>> 16);
        }

        @Override public int size() { return keys.length; }

        @Override public boolean isEmpty() { return keys.length == 0; }

        int indexOf(Object key) {
            if (!(key instanceof String text)) return -1;
            int hash = text.hashCode();
            int slot = spread(hash) & mask;
            while (true) {
                int entry = table[slot];
                if (entry == 0) return -1;
                int index = entry - 1;
                if (hashes[index] == hash) {
                    String candidate = keys[index];
                    if (candidate == text || candidate.equals(text)) return index;
                }
                slot = (slot + 1) & mask;
            }
        }

        @Override public boolean containsKey(Object key) { return indexOf(key) >= 0; }

        @Override public Object get(Object key) {
            int index = indexOf(key);
            return index >= 0 ? values[index] : null;
        }

        Object valueAt(int index) { return values[index]; }
        String keyAt(int index) { return keys[index]; }

        @Override public int hashCode() { return standardHash; }

        @Override public boolean equals(Object other) {
            if (other == this) return true;
            if (other instanceof SnapshotMap map) {
                return keys.length == map.keys.length
                        && fuzzyHash == map.fuzzyHash && fuzzyHash2 == map.fuzzyHash2;
            }
            if (!(other instanceof Map<?, ?> map) || map.size() != keys.length) return false;
            for (int i = 0; i < keys.length; i++) {
                Object mine = values[i];
                if (mine == null) {
                    if (map.get(keys[i]) != null || !map.containsKey(keys[i])) return false;
                } else if (!mine.equals(map.get(keys[i]))) return false;
            }
            return true;
        }

        @Override public Set<Entry<String, Object>> entrySet() {
            return new java.util.AbstractSet<>() {
                @Override public int size() { return keys.length; }
                @Override public Iterator<Entry<String, Object>> iterator() {
                    return new Iterator<>() {
                        int index;
                        @Override public boolean hasNext() { return index < keys.length; }
                        @Override public Entry<String, Object> next() {
                            if (index >= keys.length) throw new java.util.NoSuchElementException();
                            int i = index++;
                            return new java.util.AbstractMap.SimpleImmutableEntry<>(keys[i], values[i]);
                        }
                    };
                }
            };
        }
    }

    /** Immutable snapshot list with cached standard and dual structural hashes. */
    static final class SnapshotList extends java.util.AbstractList<Object> implements java.util.RandomAccess {
        final Object[] items;
        final long fuzzyHash;
        final long fuzzyHash2;
        final int standardHash;

        SnapshotList(Object[] items) {
            this.items = items;
            long fuzzy = 0x517cc1b727220a95L ^ items.length;
            long fuzzy2 = 0x94d049bb133111ebL ^ (items.length * 0xc2b2ae3d27d4eb4fL);
            int hash = 1;
            for (Object item : items) {
                fuzzy = mix64(fuzzy ^ fuzzyHash(item));
                fuzzy2 = mix64b(fuzzy2 ^ fuzzyHash2(item));
                hash = 31 * hash + (item == null ? 0 : item.hashCode());
            }
            this.fuzzyHash = fuzzy;
            this.fuzzyHash2 = fuzzy2;
            this.standardHash = hash;
        }

        @Override public Object get(int index) { return items[index]; }
        @Override public int size() { return items.length; }
        @Override public int hashCode() { return standardHash; }

        @Override public boolean equals(Object other) {
            if (other == this) return true;
            if (other instanceof SnapshotList list) {
                return items.length == list.items.length
                        && fuzzyHash == list.fuzzyHash && fuzzyHash2 == list.fuzzyHash2;
            }
            if (!(other instanceof List<?> list) || list.size() != items.length) return false;
            for (int i = 0; i < items.length; i++) {
                Object mine = items[i];
                Object theirs = list.get(i);
                if (mine == null ? theirs != null : !mine.equals(theirs)) return false;
            }
            return true;
        }
    }
}
