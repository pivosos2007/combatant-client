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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A detached Java/JS value graph safe to hand to a V8 worker. */
final class UiScriptSnapshot {
    private UiScriptSnapshot() {
    }

    static Map<String, Object> capture(Map<String, ?> props) {
        if (props == null || props.isEmpty()) return Map.of();
        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) copy(props, new Capture(), 0);
        return result;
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
        if (value instanceof ItemStack stack) return itemStackSnapshot(stack);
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
        if (capture.visiting.put(value, Boolean.TRUE) != null) {
            throw new IllegalArgumentException("Cyclic JS props cannot be snapshotted.");
        }
        try {
            if (value instanceof Map<?, ?> raw) {
                if (raw.size() > UiScriptPacket.MAX_VALUES - capture.values) throw new IllegalArgumentException("UI snapshot record too large");
                Map<String, Object> out = new LinkedHashMap<>(raw.size());
                for (Map.Entry<?, ?> entry : raw.entrySet()) {
                    if (entry.getKey() != null) {
                        String key = String.valueOf(entry.getKey());
                        if (out.containsKey(key)) throw new IllegalArgumentException("Duplicate UI snapshot record key: " + key);
                        out.put(key, copy(entry.getValue(), capture, depth + 1));
                    }
                }
                return Collections.unmodifiableMap(out);
            }
            if (value instanceof Iterable<?> source) {
                List<Object> out = new ArrayList<>();
                for (Object item : source) out.add(copy(item, capture, depth + 1));
                return Collections.unmodifiableList(out);
            }
            if (value.getClass().isArray()) {
                int length = Array.getLength(value);
                if (length > UiScriptPacket.MAX_VALUES - capture.values) throw new IllegalArgumentException("UI snapshot array too large");
                List<Object> out = new ArrayList<>(length);
                for (int i = 0; i < length; i++) out.add(copy(Array.get(value, i), capture, depth + 1));
                return Collections.unmodifiableList(out);
            }
            // Never expose a mutable Minecraft or UI object to an off-thread engine.
            throw new IllegalArgumentException("Unsupported async JS prop type: " + value.getClass().getName());
        } finally {
            capture.visiting.remove(value);
        }
    }

    private static Map<String, Object> itemStackSnapshot(ItemStack stack) {
        if (stack.isEmpty()) return Map.of("empty", true);
        Map<String, Object> data = new LinkedHashMap<>(7);
        data.put("item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        data.put("count", stack.getCount());
        data.put("damage", stack.getDamageValue());
        data.put("maxDamage", stack.getMaxDamage());
        data.put("componentsHash", stack.getComponents().hashCode());
        data.put("empty", false);
        return Collections.unmodifiableMap(data);
    }
}
