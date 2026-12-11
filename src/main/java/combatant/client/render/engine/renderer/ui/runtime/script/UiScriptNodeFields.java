/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPacket.*;

/** Lane-local ordered field projections; the shape owns its names and canonical field IDs.
 * A frame is valid only between begin and clear and never escapes into a detached node spec.
 */
final class UiScriptNodeFields implements UiScriptObjectConverter.Fields {
    static final class Shape {
        final String[] keys;
        final int[] ids;
        private final Object2IntOpenHashMap<String> ordinals;
        private final int[] shorthand;

        Shape(String[] keys, int[] ids) {
            this.keys = keys;
            this.ids = ids;
            ordinals = new Object2IntOpenHashMap<>(Math.min(keys.length, 256));
            ordinals.defaultReturnValue(-1);
            int[] indices = new int[keys.length];
            int count = 0;
            for (int i = 0; i < keys.length; i++) {
                String key = keys[i];
                // Children have a separate structural representation, not a value slot.
                if ("children".equals(key)) continue;
                ordinals.put(key, i);
                if (UiScriptObjectConverter.isShorthand(key)) indices[count++] = i;
            }
            shorthand = Arrays.copyOf(indices, count);
        }
    }

    private Shape shape;
    private static final byte OBJECT = -1;
    private Object[] values = new Object[0];
    private byte[] tags = new byte[0];
    private long[] bits = new long[0];
    private int numericProjections;

    /** Width of the payload after the tag, or -1 for a variable-sized/nonprimitive value. */
    static int primitiveWidth(int tag) {
        return switch (tag) {
            case NULL, UNDEFINED, FALSE, TRUE -> 0;
            case I8 -> 1;
            case I16 -> 2;
            case I32, F32 -> 4;
            case I64, F64 -> 8;
            default -> -1;
        };
    }

    void begin(Shape shape) {
        if (this.shape != null) throw new IllegalStateException("UI node field frame is active");
        if (values.length < shape.keys.length) {
            int size = shape.keys.length;
            Object[] nextValues = new Object[size];
            byte[] nextTags = new byte[size];
            long[] nextBits = new long[size];
            values = nextValues; tags = nextTags; bits = nextBits;
        }
        Arrays.fill(tags, 0, shape.keys.length, OBJECT);
        numericProjections = 0;
        this.shape = shape;
    }

    void set(int ordinal, Object value) {
        tags[ordinal] = OBJECT;
        values[ordinal] = value;
    }

    /** Copy only raw primitive bits into this lane-local scratch frame, never a borrowed pointer. */
    void setPrimitive(int ordinal, int tag, java.nio.ByteBuffer source, int payload) {
        setPrimitiveBits(ordinal, tag, primitiveBits(tag, source, payload));
    }

    static long primitiveBits(int tag, java.nio.ByteBuffer source, int payload) {
        return switch (primitiveWidth(tag)) {
            case 0 -> 0L;
            case 1 -> source.get(payload);
            case 2 -> source.getShort(payload);
            case 4 -> source.getInt(payload);
            case 8 -> source.getLong(payload);
            default -> throw new IllegalArgumentException("Not a primitive UI value");
        };
    }

    private void setPrimitiveBits(int ordinal, int tag, long raw) {
        tags[ordinal] = (byte) tag;
        bits[ordinal] = raw;
        values[ordinal] = null;
    }

    int numericProjections() { return numericProjections; }

    private Object project(int ordinal) {
        int tag = tags[ordinal];
        if (tag == OBJECT) return values[ordinal];
        // Box at most once per frame, and only if a detached consumer actually asks.
        Object projected = boxPrimitive(tag, bits[ordinal]);
        if (tag >= I8 && tag <= F64) numericProjections++;
        set(ordinal, projected);
        return projected;
    }

    static Object boxPrimitive(int tag, long raw) {
        return switch (tag) {
            case NULL, UNDEFINED -> null;
            case FALSE -> Boolean.FALSE;
            case TRUE -> Boolean.TRUE;
            case I8, I16, I32 -> Integer.valueOf((int) raw);
            case I64 -> Long.valueOf(raw);
            case F32 -> Float.valueOf(Float.intBitsToFloat((int) raw));
            case F64 -> Double.valueOf(Double.longBitsToDouble(raw));
            default -> throw new IllegalStateException("Unknown primitive UI value");
        };
    }

    @Override public Object get(String field) {
        int ordinal = shape.ordinals.getInt(field);
        return ordinal < 0 ? null : project(ordinal);
    }

    @Override public boolean containsKey(String field) {
        return shape.ordinals.containsKey(field);
    }

    @Override public Map<String, Object> shorthandProps(Map<String, Object> explicit) {
        if (shape.shorthand.length == 0) return null;
        var props = new LinkedHashMap<String, Object>(shape.shorthand.length);
        for (int ordinal : shape.shorthand) {
            String key = shape.keys[ordinal];
            // Preserve authored insertion order while avoiding projections of overridden values.
            // The final putAll fills these placeholders without projecting the override twice.
            props.put(key, explicit.containsKey(key) ? null : project(ordinal));
        }
        return props;
    }

    void clear() {
        Arrays.fill(values, 0, shape.keys.length, null);
        shape = null;
    }
}
