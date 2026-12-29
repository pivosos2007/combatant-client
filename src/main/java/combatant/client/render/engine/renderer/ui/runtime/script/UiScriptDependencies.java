/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import java.lang.reflect.Array;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.RandomAccess;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.math.BigInteger;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPacket.*;

/**
 * Dependencies observed while evaluating render(ctx) in the V8 worker.
 * The worker returns a compact list of paths; comparison runs on the owner
 * thread against the last detached input, without copying all props per frame.
 *
 * A null dependency list means that tracking was unavailable or saturated;
 * correctness then requires comparing the full input graph. An empty list
 * means the output is independent of the render context.
 */
// TODO: Track component environment, props and binding dependencies so script invalidation is limited to affected templates/subtrees.
public final class UiScriptDependencies {
    private static final Object MISSING = new Object();
    private static final int MAX_PATHS = 2048;
    private static final int MAX_DEPTH = 64;

    private UiScriptDependencies() {}

    public record Dependency(String kind, List<String> path) {}

    record Inputs(long frame, double time, double delta, float width, float height, Map<String, ?> props,
                  Map<String, Object> surfaceMaterials) {
        Inputs(long frame, double time, double delta, float width, float height, Map<String, ?> props) {
            this(frame, time, delta, width, height, props, null);
        }

        static Inputs from(UiScriptRenderContext ctx) {
            return new Inputs(ctx.frame(), ctx.time(), ctx.delta(), ctx.width(), ctx.height(), ctx.props().values(), ctx.surfaceMaterials());
        }
    }

    static List<Dependency> parse(Object source) {
        if (source == null) return null;
        if (!(source instanceof Collection<?> raw) || raw.size() > MAX_PATHS) return null;
        ArrayList<Dependency> result = new ArrayList<>(raw.size());
        for (Object record : raw) {
            if (!(record instanceof List<?> pair) || pair.size() != 2 || !(pair.get(0) instanceof String kind)
                    || !(pair.get(1) instanceof List<?> path) || path.size() > MAX_DEPTH
                    || !(kind.equals("value") || kind.equals("keys") || kind.equals("has"))) return null;
            List<String> segments = checkedPath(path);
            if (segments == null) return null;
            result.add(new Dependency(kind, segments));
        }
        return result.isEmpty() ? List.of() : new TrackedDependencies(List.copyOf(result));
    }

    /** Schema-local projection of the accepted dependency paths. A read of an entire
     * record or untracked context conservatively subscribes to all fields, including
     * missing fields. Non-props dependencies still require context comparison.
     */
    static final class FieldReadSet {
        final UiScriptDataStore.Schema schema;
        final int[] fields;
        final List<Dependency> context;

        private FieldReadSet(UiScriptDataStore.Schema schema, int[] fields, List<Dependency> context) {
            this.schema = schema;
            this.fields = fields;
            this.context = context;
        }

        boolean unchanged(UiScriptDataStore.Snapshot before, UiScriptDataStore.Snapshot after) {
            if (before.schema() != schema || !before.sameSource(after)) return false;
            if (before == after) return true;
            for (int field : fields) {
                if (before.fieldRevision(field) != after.fieldRevision(field)) return false;
            }
            return true;
        }
    }

    private static final class TrackedDependencies extends AbstractList<Dependency> implements RandomAccess {
        private final List<Dependency> paths;
        private volatile FieldReadSet compiled;
        private volatile List<Dependency> nonProps;

        private TrackedDependencies(List<Dependency> paths) { this.paths = paths; }
        @Override public Dependency get(int index) { return paths.get(index); }
        @Override public int size() { return paths.size(); }

        List<Dependency> nonProps() {
            List<Dependency> cached = nonProps;
            if (cached != null) return cached;
            ArrayList<Dependency> selected = new ArrayList<>();
            for (Dependency dependency : paths) {
                List<String> path = dependency.path();
                if (path.isEmpty() || !"props".equals(path.get(0))) selected.add(dependency);
            }
            cached = selected.isEmpty() ? List.of() : List.copyOf(selected);
            nonProps = cached;
            return cached;
        }

        FieldReadSet fields(UiScriptDataStore.Schema schema) {
            FieldReadSet previous = compiled;
            if (previous != null && previous.schema == schema) return previous;
            FieldReadSet next = compileFields(schema, paths);
            compiled = next;
            return next;
        }
    }

    static FieldReadSet fieldReadSet(UiScriptDataStore.Schema schema, List<Dependency> dependencies) {
        return dependencies instanceof TrackedDependencies tracked
                ? tracked.fields(schema) : compileFields(schema, dependencies);
    }

    private static FieldReadSet compileFields(UiScriptDataStore.Schema schema, List<Dependency> dependencies) {
        boolean all = dependencies == null;
        boolean[] selected = new boolean[schema.size()];
        int count = 0;
        ArrayList<Dependency> context = new ArrayList<>();
        if (dependencies != null) {
            for (Dependency dependency : dependencies) {
                List<String> path = dependency.path();
                if (path.isEmpty()) {
                    all = true;
                    context.add(dependency);
                } else if (!"props".equals(path.get(0))) {
                    context.add(dependency);
                } else if (path.size() == 1) {
                    all = true;
                } else if (!all) {
                    int field = schema.fieldId(path.get(1));
                    if (field >= 0 && !selected[field]) {
                        selected[field] = true;
                        count++;
                    }
                }
            }
        }
        int[] fields = new int[all ? schema.size() : count];
        for (int field = 0, ordinal = 0; field < schema.size(); field++) {
            if (all || selected[field]) fields[ordinal++] = field;
        }
        return new FieldReadSet(schema, fields, List.copyOf(context));
    }

    private static List<String> checkedPath(List<?> path) {
        if (path instanceof UiScriptValueVector.ListView) {
            for (int i = 0; i < path.size(); i++) if (!(path.get(i) instanceof String)) return null;
            // Validated immutable detached paths can be retained without another list/array copy.
            @SuppressWarnings("unchecked") List<String> checked = (List<String>) path;
            return checked;
        }
        ArrayList<String> copy = new ArrayList<>(path.size());
        for (Object segment : path) {
            if (!(segment instanceof String text)) return null;
            copy.add(text);
        }
        return List.copyOf(copy);
    }

    /** Same explicitly supplied input on a failed evaluation (ignores the JS clock). */
    static boolean samePayload(Inputs previous, Inputs current) {
        return previous != null && current != null
                && Float.floatToIntBits(previous.width()) == Float.floatToIntBits(current.width())
                && Float.floatToIntBits(previous.height()) == Float.floatToIntBits(current.height())
                && equalValues(previous.props(), current.props(), 0)
                && equalValues(previous.surfaceMaterials(), current.surfaceMaterials(), 0);
    }

    static boolean equivalent(List<Dependency> deps, Inputs previous, Inputs current) {
        return equivalent(deps, previous, current, false);
    }

    /** Comparison for a host whose unchanged immutable props map identity guarantees the same
     * props graph; props-rooted dependencies are skipped and all other inputs are still checked. */
    static boolean equivalentIgnoringProps(List<Dependency> deps, Inputs previous, Inputs current) {
        return equivalent(deps, previous, current, true);
    }

    private static boolean equivalent(List<Dependency> deps, Inputs previous, Inputs current,
                                      boolean stableProps) {
        if (previous == null || current == null) return false;
        if (deps == null) {
            return previous.frame == current.frame
                    && Double.doubleToLongBits(previous.time) == Double.doubleToLongBits(current.time)
                    && Double.doubleToLongBits(previous.delta) == Double.doubleToLongBits(current.delta)
                    && Float.floatToIntBits(previous.width) == Float.floatToIntBits(current.width)
                    && Float.floatToIntBits(previous.height) == Float.floatToIntBits(current.height)
                    && (stableProps || equalValues(previous.props, current.props, 0))
                    && equalValues(previous.surfaceMaterials, current.surfaceMaterials, 0);
        }
        if (deps.isEmpty()) return true;
        if (deps instanceof TrackedDependencies tracked) {
            if (stableProps) deps = tracked.nonProps();
            if (previous.props instanceof UiScriptDataStore.Snapshot before
                    && current.props instanceof UiScriptDataStore.Snapshot after
                    && before.sameSource(after)) {
                FieldReadSet readSet = tracked.fields(before.schema());
                if (readSet.unchanged(before, after)) deps = readSet.context;
            }
        }
        if (deps.isEmpty()) return true;
        Cursor a = null, b = null;
        for (Dependency dep : deps) {
            if (stableProps && !dep.path().isEmpty() && "props".equals(dep.path().get(0))) continue;
            if (previous.props instanceof UiScriptDataStore.Snapshot before
                    && current.props instanceof UiScriptDataStore.Snapshot after
                    && before.unchangedDependency(after, dep.kind, dep.path)) continue;
            if (a == null) { Cursor[] scratch = scratchCursors(); a = scratch[0]; b = scratch[1]; }
            read(previous, dep.path, a);
            read(current, dep.path, b);
            boolean same = switch (dep.kind) {
                case "has" -> a.present() == b.present();
                case "keys" -> a.same(b, 0, true);
                default -> a.same(b, 0, false);
            };
            if (!same) return false;
        }
        return true;
    }

    // Reused for all paths in an evaluation; primitive leaf reads never pass through Object.
    static final class Cursor {
        static final int OBJECT = -1, CHARACTER = -2;
        private int kind = OBJECT;
        private long bits;
        private Object reference;

        void object(Object value) { kind = OBJECT; reference = value; bits = 0; }
        void primitive(int kind, long bits) { this.kind = kind; this.bits = bits; reference = null; }
        boolean present() { return kind != OBJECT || reference != MISSING; }

        boolean same(Cursor other, int depth, boolean keysOnly) {
            if (kind == OBJECT && other.kind == OBJECT) {
                return keysOnly ? sameKeys(reference, other.reference) : equalValues(reference, other.reference, depth);
            }
            if (!keysOnly && depth >= MAX_DEPTH) return false;
            if (kind == OBJECT) return other.sameObject(reference, keysOnly);
            if (other.kind == OBJECT) return sameObject(other.reference, keysOnly);
            if (keysOnly || !numeric(kind) || !numeric(other.kind)) {
                if (kind != other.kind) return false;
                return switch (kind) {
                    case F32 -> Float.floatToIntBits(Float.intBitsToFloat((int) bits))
                            == Float.floatToIntBits(Float.intBitsToFloat((int) other.bits));
                    case F64 -> Double.doubleToLongBits(Double.longBitsToDouble(bits))
                            == Double.doubleToLongBits(Double.longBitsToDouble(other.bits));
                    default -> bits == other.bits;
                };
            }
            boolean big = kind == I64 && !safeInteger(bits);
            boolean otherBig = other.kind == I64 && !safeInteger(other.bits);
            if (big || otherBig) return big && otherBig && bits == other.bits;
            return numberBits(kind, bits) == numberBits(other.kind, other.bits);
        }

        private boolean sameObject(Object value, boolean keysOnly) {
            if (numeric(kind)) {
                if (!(value instanceof Number n)) return false;
                if (keysOnly) {
                    return switch (kind) {
                        case I8 -> n instanceof Byte && n.byteValue() == bits;
                        case I16 -> n instanceof Short && n.shortValue() == bits;
                        case I32 -> n instanceof Integer && n.intValue() == bits;
                        case I64 -> n instanceof Long && n.longValue() == bits;
                        case F32 -> n instanceof Float && Float.floatToIntBits(n.floatValue())
                                == Float.floatToIntBits(Float.intBitsToFloat((int) bits));
                        case F64 -> n instanceof Double && Double.doubleToLongBits(n.doubleValue()) == numberBits(kind, bits);
                        default -> false;
                    };
                }
                boolean big = kind == I64 && !safeInteger(bits), otherBig = isScriptBigInt(n);
                if (big || otherBig) return big && otherBig && exactLongEquals(n, bits);
                return numberBits(kind, bits) == Double.doubleToLongBits(n.doubleValue());
            }
            return switch (kind) {
                case NULL -> value == null;
                case FALSE -> Boolean.FALSE.equals(value);
                case TRUE -> Boolean.TRUE.equals(value);
                case CHARACTER -> value instanceof Character c && c.charValue() == bits;
                default -> false;
            };
        }
    }

    private static final ThreadLocal<Cursor[]> SCRATCH_CURSORS =
            ThreadLocal.withInitial(() -> new Cursor[]{new Cursor(), new Cursor()});
    private static Cursor[] scratchCursors() { return SCRATCH_CURSORS.get(); }

    private static boolean numeric(int kind) { return kind >= I8 && kind <= F64; }

    private static long numberBits(int kind, long bits) {
        return Double.doubleToLongBits(switch (kind) {
            case F32 -> Float.intBitsToFloat((int) bits);
            case F64 -> Double.longBitsToDouble(bits);
            default -> (double) bits;
        });
    }

    private static void read(Inputs source, List<String> path, Cursor out) {
        if (path.isEmpty()) { out.object(source); return; }
        switch (path.get(0)) {
            case "frame" -> out.primitive(I64, source.frame);
            case "time" -> out.primitive(F64, Double.doubleToRawLongBits(source.time));
            case "delta" -> out.primitive(F64, Double.doubleToRawLongBits(source.delta));
            case "width" -> out.primitive(F32, Float.floatToRawIntBits(source.width));
            case "height" -> out.primitive(F32, Float.floatToRawIntBits(source.height));
            case "props" -> out.object(source.props);
            case "surfaceMaterials" -> out.object(source.surfaceMaterials != null ? source.surfaceMaterials : MISSING);
            default -> out.object(MISSING);
        }
        for (int i = 1; i < path.size() && out.present(); i++) {
            String part = path.get(i);
            Object current = out.reference;
            if (out.kind != Cursor.OBJECT) { out.object(MISSING); break; }
            if (current instanceof UiScriptOrderedRecord record) {
                if (!record.readDependency(part, out)) out.object(MISSING);
            } else if (current instanceof Map<?, ?> map) {
                Object value = map.get(part);
                out.object(value != null || map.containsKey(part) ? value : MISSING);
            } else if (current instanceof List<?> list) {
                if (part.equals("length")) out.primitive(I32, list.size());
                else {
                    int index = arrayIndex(part, list.size());
                    if (index < 0) out.object(MISSING);
                    else readList(list, index, out);
                }
            } else if (current != null && current.getClass().isArray()) {
                int length = Array.getLength(current);
                if (part.equals("length")) out.primitive(I32, length);
                else {
                    int index = arrayIndex(part, length);
                    if (index < 0) out.object(MISSING);
                    else readArray(current, index, out);
                }
            } else if (current instanceof String text && part.equals("length")) {
                out.primitive(I32, text.length());
            } else out.object(MISSING);
        }
    }

    private static void readList(List<?> list, int index, Cursor out) {
        if (list instanceof UiScriptValueVector.ListView view) view.readDependency(index, out);
        else out.object(list.get(index));
    }

    private static void readArray(Object array, int index, Cursor out) {
        if (array instanceof int[] a) out.primitive(I32, a[index]);
        else if (array instanceof long[] a) out.primitive(I64, a[index]);
        else if (array instanceof float[] a) out.primitive(F32, Float.floatToRawIntBits(a[index]));
        else if (array instanceof double[] a) out.primitive(F64, Double.doubleToRawLongBits(a[index]));
        else if (array instanceof byte[] a) out.primitive(I8, a[index]);
        else if (array instanceof short[] a) out.primitive(I16, a[index]);
        else if (array instanceof boolean[] a) out.primitive(a[index] ? TRUE : FALSE, 0);
        else if (array instanceof char[] a) out.primitive(Cursor.CHARACTER, a[index]);
        else out.object(((Object[]) array)[index]);
    }

    private static int arrayIndex(String raw, int length) {
        if (raw.isEmpty() || raw.length() > 10 || raw.length() > 1 && raw.charAt(0) == '0') return -1;
        long index = 0;
        for (int i = 0; i < raw.length(); i++) {
            int digit = raw.charAt(i) - '0';
            if (digit < 0 || digit > 9) return -1;
            index = index * 10 + digit;
            if (index >= length) return -1;
        }
        return (int) index;
    }

    private static boolean sameKeys(Object a, Object b) {
        if (a == MISSING || b == MISSING) return a == b;
        if (a instanceof Map<?, ?> x && b instanceof Map<?, ?> y) return sameMapKeys(x, y);
        if (a instanceof List<?> x && b instanceof List<?> y) return x.size() == y.size();
        if (a != null && b != null && a.getClass().isArray() && b.getClass().isArray()) {
            return Array.getLength(a) == Array.getLength(b);
        }
        return Objects.equals(a, b);
    }

    // Enumeration order is observable by Object.keys/ownKeys and by escaped records.
    // Comparing authored order is conservative for JS integer-index keys.
    private static boolean sameMapKeys(Map<?, ?> a, Map<?, ?> b) {
        if (a == b) return true;
        if (a.size() != b.size()) return false;
        if (a instanceof UiScriptOrderedRecord x && b instanceof UiScriptOrderedRecord y) {
            for (int i = 0; i < x.size(); i++) if (!x.keyAt(i).equals(y.keyAt(i))) return false;
            return true;
        }
        Iterator<?> x = a.keySet().iterator(), y = b.keySet().iterator();
        while (x.hasNext()) if (!Objects.equals(x.next(), y.next())) return false;
        return true;
    }

    private static boolean equalValues(Object a, Object b, int depth) {
        if (a == MISSING || b == MISSING) return a == b;
        if (a == b) return true;
        if (a == null || b == null || depth >= MAX_DEPTH) return false;
        if (a instanceof Number x && b instanceof Number y) {
            if (plainNumber(x) && plainNumber(y)) {
                return Double.doubleToLongBits(x.doubleValue()) == Double.doubleToLongBits(y.doubleValue());
            }
            boolean xBig = isScriptBigInt(x), yBig = isScriptBigInt(y);
            if (xBig || yBig) return xBig && yBig && exactIntegersEqual(x, y);
            return Double.doubleToLongBits(x.doubleValue()) == Double.doubleToLongBits(y.doubleValue());
        }
        if (a instanceof Map<?, ?> left && b instanceof Map<?, ?> right) {
            if (left instanceof UiScriptSnapshot.SnapshotMap snapLeft && right instanceof UiScriptSnapshot.SnapshotMap snapRight) {
                return snapLeft.equals(snapRight);
            }
            if (left instanceof UiScriptSnapshot.SnapshotMap snapshot && !(right instanceof UiScriptOrderedRecord)) {
                return snapshotEqualsMap(snapshot, right, depth);
            }
            if (right instanceof UiScriptSnapshot.SnapshotMap snapshot && !(left instanceof UiScriptOrderedRecord)) {
                return snapshotEqualsMap(snapshot, left, depth);
            }
            if (!sameMapKeys(left, right)) return false;
            if (left instanceof UiScriptOrderedRecord || right instanceof UiScriptOrderedRecord) {
                Cursor[] scratch = scratchCursors();
                Cursor x = scratch[0], y = scratch[1];
                if (left instanceof UiScriptOrderedRecord record) {
                    for (int i = 0; i < record.size(); i++) {
                        record.readDependency(i, x);
                        readMap(right, record.keyAt(i), y);
                        if (!x.same(y, depth + 1, false)) return false;
                    }
                } else {
                    var record = (UiScriptOrderedRecord) right;
                    for (int i = 0; i < record.size(); i++) {
                        readMap(left, record.keyAt(i), x);
                        record.readDependency(i, y);
                        if (!x.same(y, depth + 1, false)) return false;
                    }
                }
                return true;
            }
            for (Map.Entry<?, ?> entry : left.entrySet()) {
                if (!equalValues(entry.getValue(), right.get(entry.getKey()), depth + 1)) return false;
            }
            return true;
        }
        if (a instanceof UiScriptSnapshot.SnapshotList snapLeft && b instanceof UiScriptSnapshot.SnapshotList snapRight) {
            return snapLeft.equals(snapRight);
        }
        if (a instanceof List<?> leftList && b instanceof List<?> rightList) {
            int size = leftList.size();
            if (size != rightList.size()) return false;
            for (int i = 0; i < size; i++) {
                if (!equalValues(leftList.get(i), rightList.get(i), depth + 1)) return false;
            }
            return true;
        }
        if (a instanceof List<?> list) return equalSequence(list, b, depth);
        if (a.getClass().isArray()) return equalSequence(a, b, depth);
        if (a instanceof Collection<?> collection) return equalSequence(collection, b, depth);
        // Unknown mutable Java objects are never considered stable across
        // snapshots. The caller must explicitly convert these on the owner thread.
        if (!(a instanceof String || a instanceof Boolean || a instanceof Character || a instanceof Enum<?>)) {
            return false;
        }
        return Objects.equals(a, b);
    }

    private static boolean snapshotEqualsMap(UiScriptSnapshot.SnapshotMap snapshot, Map<?, ?> other, int depth) {
        if (snapshot == other) return true;
        int size = snapshot.keys.length;
        if (other.size() != size) return false;
        if (other instanceof UiScriptSnapshot.SnapshotMap map) {
            return snapshot.equals(map);
        }
        for (int i = 0; i < size; i++) {
            String key = snapshot.keys[i];
            Object theirs = other.get(key);
            if (theirs == null) {
                if (!other.containsKey(key)) return false;
                if (snapshot.values[i] == null) continue;
                return false;
            }
            Object mine = snapshot.values[i];
            if (mine == null || mine != theirs && !equalValues(mine, theirs, depth + 1)) return false;
        }
        return true;
    }

    private static boolean plainNumber(Number value) {
        Class<?> type = value.getClass();
        return type == Integer.class || type == Float.class || type == Double.class
                || type == Short.class || type == Byte.class
                || type == Long.class && UiScriptPacket.safeInteger(value.longValue());
    }

    private static boolean isScriptBigInt(Number value) {
        if (value instanceof java.math.BigInteger) return true;
        return (value instanceof Long || value instanceof java.util.concurrent.atomic.AtomicLong
                || value instanceof java.util.concurrent.atomic.LongAdder || value instanceof java.util.concurrent.atomic.LongAccumulator)
                && !UiScriptPacket.safeInteger(value.longValue());
    }

    private static boolean exactLongEquals(Number value, long expected) {
        if (value instanceof BigInteger integer) return integer.bitLength() <= 63 && integer.longValue() == expected;
        return value.longValue() == expected;
    }

    private static boolean exactIntegersEqual(Number a, Number b) {
        if (a instanceof BigInteger x && b instanceof BigInteger y) return x.equals(y);
        if (a instanceof BigInteger) return exactLongEquals(a, b.longValue());
        return exactLongEquals(b, a.longValue());
    }

    private static void readMap(Map<?, ?> map, String key, Cursor out) {
        if (map instanceof UiScriptOrderedRecord record) {
            if (!record.readDependency(key, out)) out.object(MISSING);
        } else out.object(map.get(key));
    }

    private static int sequenceSize(Object value) {
        if (value instanceof Collection<?> collection) return collection.size();
        return value != null && value.getClass().isArray() ? Array.getLength(value) : -1;
    }

    private static Iterator<?> sequenceIterator(Object value) {
        return value instanceof Collection<?> collection && !(value instanceof List<?> && value instanceof RandomAccess)
                ? collection.iterator() : null;
    }

    private static void readSequence(Object value, Iterator<?> iterator, int index, Cursor out) {
        if (iterator != null) out.object(iterator.next());
        else if (value instanceof List<?> list) readList(list, index, out);
        else readArray(value, index, out);
    }

    private static boolean equalSequence(Object left, Object right, int depth) {
        int size = sequenceSize(left);
        if (size < 0 || size != sequenceSize(right)) return false;
        if (depth + 1 < MAX_DEPTH) {
            if (left instanceof int[] a && right instanceof int[] b) return Arrays.equals(a, b);
            if (left instanceof long[] a && right instanceof long[] b) return Arrays.equals(a, b);
            if (left instanceof float[] a && right instanceof float[] b) return Arrays.equals(a, b);
            if (left instanceof double[] a && right instanceof double[] b) return Arrays.equals(a, b);
            if (left instanceof byte[] a && right instanceof byte[] b) return Arrays.equals(a, b);
            if (left instanceof short[] a && right instanceof short[] b) return Arrays.equals(a, b);
            if (left instanceof boolean[] a && right instanceof boolean[] b) return Arrays.equals(a, b);
            if (left instanceof char[] a && right instanceof char[] b) return Arrays.equals(a, b);
        }
        Iterator<?> a = sequenceIterator(left), b = sequenceIterator(right);
        Cursor[] scratch = scratchCursors();
        Cursor x = scratch[0], y = scratch[1];
        for (int i = 0; i < size; i++) {
            readSequence(left, a, i, x);
            readSequence(right, b, i, y);
            if (!x.same(y, depth + 1, false)) return false;
        }
        return true;
    }
}
