/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import java.util.AbstractList;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPacket.*;

/** Detached immutable value projection. Only variable-sized values occupy reference slots.
 * Primitive bits remain typed until a Map/List consumer asks for an Object. These arrays are
 * owned by the projection, not the native packet/arena, and can survive revision retirement.
 */
final class UiScriptValueVector {
    private static final byte OBJECT = -1;
    private final int size;
    // All-object vectors need neither tags nor words; null/boolean-only vectors need no words.
    private final byte[] tags;
    private final int[] narrowWords;
    private final long[] words;
    private final Object[] references;
    // Homogeneous input arrays retain their original primitive width and Java element type.
    private final Object packedArray;
    private final int packedTag;
    private static final Object[] NO_REFERENCES = new Object[0];

    private UiScriptValueVector(int size, byte[] tags, int[] narrowWords, long[] words, Object[] references) {
        this.size = size;
        this.tags = tags;
        this.narrowWords = narrowWords;
        this.words = words;
        this.references = references;
        packedArray = null;
        packedTag = OBJECT;
    }

    private UiScriptValueVector(Object array, int tag, int size) {
        this.size = size;
        tags = null;
        narrowWords = null;
        words = null;
        references = NO_REFERENCES;
        packedArray = array;
        packedTag = tag;
    }

    static List<Object> copyPrimitiveArray(Object source, int length) {
        UiScriptValueVector vector;
        if (source instanceof byte[] a) vector = new UiScriptValueVector(a.clone(), I8, length);
        else if (source instanceof short[] a) vector = new UiScriptValueVector(a.clone(), I16, length);
        else if (source instanceof int[] a) vector = new UiScriptValueVector(a.clone(), I32, length);
        else if (source instanceof long[] a) vector = new UiScriptValueVector(a.clone(), I64, length);
        else if (source instanceof float[] a) vector = new UiScriptValueVector(a.clone(), F32, length);
        else if (source instanceof double[] a) vector = new UiScriptValueVector(a.clone(), F64, length);
        else if (source instanceof boolean[] a) vector = new UiScriptValueVector(a.clone(), FALSE, length);
        else if (source instanceof char[] a) vector = new UiScriptValueVector(a.clone(), UiScriptDependencies.Cursor.CHARACTER, length);
        else throw new IllegalArgumentException("Expected a primitive UI array");
        return vector.list();
    }

    int size() { return size; }
    int referenceCount() { return references.length; }
    long wordStorageBytes() {
        if (packedArray != null) return (long) size * switch (packedTag) {
            case I8, FALSE -> 1;
            case I16, UiScriptDependencies.Cursor.CHARACTER -> 2;
            case I32, F32 -> 4;
            case I64, F64 -> 8;
            default -> throw new IllegalStateException("Unknown packed UI array tag");
        };
        return words != null ? (long) words.length * Long.BYTES
                : narrowWords == null ? 0 : (long) narrowWords.length * Integer.BYTES;
    }

    private Object get(int index) {
        Objects.checkIndex(index, size);
        if (packedArray != null) {
            long bits = raw(index);
            return switch (packedTag) {
                case I8 -> Byte.valueOf((byte) bits);
                case I16 -> Short.valueOf((short) bits);
                case UiScriptDependencies.Cursor.CHARACTER -> Character.valueOf((char) bits);
                default -> UiScriptNodeFields.boxPrimitive(kind(index), bits);
            };
        }
        if (tags == null) return references[index];
        int tag = tags[index];
        long raw = words != null ? words[index] : narrowWords != null ? narrowWords[index] : 0;
        if (tag == OBJECT) return references[(int) raw];
        return UiScriptNodeFields.boxPrimitive(tag, raw);
    }

    private int kind(int index) {
        if (packedArray != null) {
            return packedTag == FALSE && ((boolean[]) packedArray)[index] ? TRUE : packedTag;
        }
        if (tags == null) return OBJECT;
        return switch (tags[index]) {
            case I8, I16 -> I32;
            case UNDEFINED -> NULL;
            default -> tags[index];
        };
    }

    private long raw(int index) {
        if (packedArray != null) return switch (packedTag) {
            case I8 -> ((byte[]) packedArray)[index];
            case I16 -> ((short[]) packedArray)[index];
            case I32 -> ((int[]) packedArray)[index];
            case I64 -> ((long[]) packedArray)[index];
            case F32 -> Float.floatToRawIntBits(((float[]) packedArray)[index]);
            case F64 -> Double.doubleToRawLongBits(((double[]) packedArray)[index]);
            case FALSE -> 0;
            case UiScriptDependencies.Cursor.CHARACTER -> ((char[]) packedArray)[index];
            default -> throw new IllegalStateException("Unknown packed UI array tag");
        };
        return words != null ? words[index] : narrowWords != null ? narrowWords[index] : 0;
    }

    private Object reference(int index) {
        return references[tags == null ? index : (int) raw(index)];
    }

    private boolean equalAt(int index, UiScriptValueVector other, int otherIndex) {
        int a = kind(index), b = other.kind(otherIndex);
        if (a == OBJECT && b == OBJECT) return Objects.equals(reference(index), other.reference(otherIndex));
        if (a == OBJECT || b == OBJECT) return Objects.equals(get(index), other.get(otherIndex));
        if (a != b) return false;
        long x = raw(index), y = other.raw(otherIndex);
        return switch (a) {
            case NULL, FALSE, TRUE -> true;
            case I32 -> (int) x == (int) y;
            case F32 -> Float.floatToIntBits(Float.intBitsToFloat((int) x))
                    == Float.floatToIntBits(Float.intBitsToFloat((int) y));
            case F64 -> Double.doubleToLongBits(Double.longBitsToDouble(x))
                    == Double.doubleToLongBits(Double.longBitsToDouble(y));
            default -> x == y;
        };
    }

    private int hashAt(int index) {
        long bits = raw(index);
        return switch (kind(index)) {
            case OBJECT -> Objects.hashCode(reference(index));
            case NULL -> 0;
            case FALSE -> Boolean.hashCode(false);
            case TRUE -> Boolean.hashCode(true);
            case I8, I16, I32 -> Integer.hashCode((int) bits);
            case UiScriptDependencies.Cursor.CHARACTER -> Character.hashCode((char) bits);
            case I64 -> Long.hashCode(bits);
            case F32 -> Float.hashCode(Float.intBitsToFloat((int) bits));
            case F64 -> Double.hashCode(Double.longBitsToDouble(bits));
            default -> throw new IllegalStateException("Unknown UI vector tag");
        };
    }

    private void readDependency(int index, UiScriptDependencies.Cursor out) {
        int tag = kind(index);
        if (tag == OBJECT) out.object(reference(index));
        else out.primitive(tag, raw(index));
    }

    private void writePacket(int index, UiScriptPacket packet, int depth) {
        int tag = kind(index);
        if (tag == OBJECT) packet.value(reference(index), depth);
        else packet.primitiveProjection(tag, raw(index), depth);
    }

    List<Object> list() { return new ListView(this); }

    static final class ListView extends AbstractList<Object> implements RandomAccess {
        private final UiScriptValueVector vector;
        private ListView(UiScriptValueVector vector) { this.vector = vector; }
        @Override public int size() { return vector.size; }
        @Override public Object get(int index) { return vector.get(index); }
        void readDependency(int index, UiScriptDependencies.Cursor out) { vector.readDependency(index, out); }
        void writePacket(int index, UiScriptPacket packet, int depth) { vector.writePacket(index, packet, depth); }
        boolean isPackedArray() { return vector.packedArray != null; }

        /** Copies just the requested range without retaining the backing vector or boxing its primitive cells. */
        List<Object> detachedRange(int from, int to) {
            Objects.checkFromToIndex(from, to, size());
            int count = to - from;
            if (vector.packedArray != null) {
                Object source = vector.packedArray;
                Object copy;
                if (source instanceof byte[] a) copy = Arrays.copyOfRange(a, from, to);
                else if (source instanceof short[] a) copy = Arrays.copyOfRange(a, from, to);
                else if (source instanceof int[] a) copy = Arrays.copyOfRange(a, from, to);
                else if (source instanceof long[] a) copy = Arrays.copyOfRange(a, from, to);
                else if (source instanceof float[] a) copy = Arrays.copyOfRange(a, from, to);
                else if (source instanceof double[] a) copy = Arrays.copyOfRange(a, from, to);
                else if (source instanceof boolean[] a) copy = Arrays.copyOfRange(a, from, to);
                else if (source instanceof char[] a) copy = Arrays.copyOfRange(a, from, to);
                else throw new IllegalStateException("Unknown packed UI array");
                return new UiScriptValueVector(copy, vector.packedTag, count).list();
            }
            Builder out = new Builder(count);
            for (int i = from; i < to; i++) {
                int tag = vector.tags == null ? OBJECT : vector.tags[i];
                if (tag == OBJECT) out.object(vector.reference(i));
                else out.primitive(tag, vector.raw(i));
            }
            return out.finish().list();
        }
        @Override public boolean equals(Object other) {
            if (other == this) return true;
            if (!(other instanceof ListView list)) return super.equals(other);
            if (size() != list.size()) return false;
            for (int i = 0; i < size(); i++) if (!vector.equalAt(i, list.vector, i)) return false;
            return true;
        }
        @Override public int hashCode() {
            int hash = 1;
            for (int i = 0; i < size(); i++) hash = 31 * hash + vector.hashAt(i);
            return hash;
        }
        @Override public List<Object> subList(int from, int to) {
            return Collections.unmodifiableList(super.subList(from, to));
        }
        @Override public List<Object> reversed() { return Collections.unmodifiableList(super.reversed()); }
        @Override public Object set(int index, Object value) { throw immutable(); }
        @Override public boolean add(Object value) { throw immutable(); }
        @Override public void add(int index, Object value) { throw immutable(); }
        @Override public void addFirst(Object value) { throw immutable(); }
        @Override public void addLast(Object value) { throw immutable(); }
        @Override public Object removeFirst() { throw immutable(); }
        @Override public Object removeLast() { throw immutable(); }
        @Override public Object remove(int index) { throw immutable(); }
        @Override public boolean remove(Object value) { throw immutable(); }
        @Override public boolean addAll(Collection<?> values) { throw immutable(); }
        @Override public boolean addAll(int index, Collection<?> values) { throw immutable(); }
        @Override public boolean removeAll(Collection<?> values) { throw immutable(); }
        @Override public boolean retainAll(Collection<?> values) { throw immutable(); }
        @Override public boolean removeIf(java.util.function.Predicate<? super Object> filter) { throw immutable(); }
        @Override public void replaceAll(java.util.function.UnaryOperator<Object> operator) { throw immutable(); }
        @Override public void sort(java.util.Comparator<? super Object> comparator) { throw immutable(); }
        @Override public void clear() { throw immutable(); }
        private static UnsupportedOperationException immutable() { return new UnsupportedOperationException("Immutable UI list"); }
    }

    /** Single-use decode builder. Ownership transfers only after every element is validated. */
    static final class Builder {
        private final int size;
        private int position, referenceCount;
        private byte[] tags;
        private int[] narrowWords;
        private long[] words;
        private Object[] references = NO_REFERENCES;
        private boolean finished;

        Builder(int size) {
            if (size < 0 || size > MAX_VALUES) throw new IllegalArgumentException("UI vector size");
            this.size = size;
        }

        private void checkAppend() {
            if (finished || position >= size) throw new IllegalStateException("UI vector is full or sealed");
        }

        private void setWord(int index, long bits, boolean wide) {
            if (wide && words == null) {
                long[] promoted = new long[size];
                if (narrowWords != null) {
                    for (int i = 0; i < position; i++) promoted[i] = narrowWords[i];
                }
                words = promoted;
                narrowWords = null;
            }
            if (words != null) words[index] = bits;
            else {
                if (narrowWords == null) narrowWords = new int[size];
                narrowWords[index] = (int) bits;
            }
        }

        void primitive(int tag, long bits) {
            checkAppend();
            int width = UiScriptNodeFields.primitiveWidth(tag);
            if (width < 0) throw new IllegalArgumentException("UI vector primitive tag");
            if (tags == null) {
                tags = new byte[size];
                // The prefix, if any, contains only variable-sized values in insertion order.
                Arrays.fill(tags, 0, position, OBJECT);
                if (position != 0) {
                    for (int i = 0; i < position; i++) setWord(i, i, false);
                }
            }
            if (width != 0) {
                setWord(position, bits, width == Long.BYTES);
            }
            tags[position++] = (byte) tag;
        }

        void object(Object value) {
            checkAppend();
            // Nonprimitive wire tags always decode to non-null detached objects.
            Objects.requireNonNull(value);
            if (references.length == referenceCount) {
                int capacity = Math.min(size, Math.max(4, referenceCount * 2));
                references = Arrays.copyOf(references, capacity);
            }
            if (tags != null) {
                tags[position] = OBJECT;
                setWord(position, referenceCount, false);
            }
            references[referenceCount++] = value;
            position++;
        }

        UiScriptValueVector finish() {
            if (finished || position != size) throw new IllegalStateException("Incomplete or sealed UI vector");
            finished = true;
            Object[] exact = references.length == referenceCount ? references : Arrays.copyOf(references, referenceCount);
            return new UiScriptValueVector(size, tags, narrowWords, words, exact);
        }
    }

    /** Ordered record with a primitive ordinal index for wide records. Lookup is collision-safe
     * and bounded by binary search; enumeration always follows authored wire order.
     * The decoder transfers its private keys array exactly once.
     */
    static final class Record extends AbstractMap<String, Object> implements UiScriptOrderedRecord {
        private static final int LINEAR_LIMIT = 8;
        private final String[] keys;
        private final int[] sorted;
        private final UiScriptValueVector vector;

        Record(String[] keys, UiScriptValueVector vector) {
            if (keys.length != vector.size) throw new IllegalArgumentException("UI record size");
            this.keys = keys;
            this.vector = vector;
            if (keys.length <= LINEAR_LIMIT) {
                sorted = null;
                for (int i = 0; i < keys.length; i++) {
                    for (int j = 0; j < i; j++) if (keys[i].equals(keys[j])) duplicate();
                }
            } else {
                // Sort temporary names, not the authored keys. No boxed ordinals or hash nodes.
                String[] names = keys.clone();
                Arrays.sort(names);
                for (int i = 1; i < names.length; i++) if (names[i].equals(names[i - 1])) duplicate();
                sorted = new int[keys.length];
                for (int i = 0; i < keys.length; i++) sorted[Arrays.binarySearch(names, keys[i])] = i;
            }
        }

        private static void duplicate() { throw new IllegalArgumentException("duplicate record key"); }

        private int find(Object key) {
            if (!(key instanceof String name)) return -1;
            if (sorted == null) {
                for (int i = 0; i < keys.length; i++) if (name.equals(keys[i])) return i;
                return -1;
            }
            int low = 0, high = sorted.length - 1;
            while (low <= high) {
                int mid = (low + high) >>> 1, ordinal = sorted[mid];
                int cmp = name.compareTo(keys[ordinal]);
                if (cmp == 0) return ordinal;
                if (cmp < 0) high = mid - 1;
                else low = mid + 1;
            }
            return -1;
        }

        @Override public String keyAt(int ordinal) { return keys[ordinal]; }
        @Override public void writePacket(int ordinal, UiScriptPacket packet, int depth) { vector.writePacket(ordinal, packet, depth); }
        @Override public void readDependency(int ordinal, UiScriptDependencies.Cursor out) { vector.readDependency(ordinal, out); }
        @Override public boolean readDependency(String key, UiScriptDependencies.Cursor out) {
            int ordinal = find(key);
            if (ordinal < 0) return false;
            readDependency(ordinal, out);
            return true;
        }

        @Override public int size() { return keys.length; }
        @Override public boolean containsKey(Object key) { return find(key) >= 0; }
        @Override public Object get(Object key) {
            int i = find(key);
            return i < 0 ? null : vector.get(i);
        }

        @Override public boolean equals(Object other) {
            if (other == this) return true;
            if (!(other instanceof Record record)) return super.equals(other);
            if (size() != record.size()) return false;
            for (int i = 0; i < keys.length; i++) {
                int ordinal = record.find(keys[i]);
                if (ordinal < 0 || !vector.equalAt(i, record.vector, ordinal)) return false;
            }
            return true;
        }

        @Override public int hashCode() {
            int hash = 0;
            for (int i = 0; i < keys.length; i++) hash += keys[i].hashCode() ^ vector.hashAt(i);
            return hash;
        }

        /** A consumer that needs a mutable/final map can transfer entries without transient Entry objects. */
        void copyInto(Map<String, Object> target) {
            for (int i = 0; i < keys.length; i++) target.put(keys[i], vector.get(i));
        }

        @Override public Set<String> keySet() {
            return Collections.unmodifiableSet(new AbstractSet<>() {
                @Override public int size() { return keys.length; }
                @Override public boolean contains(Object key) { return containsKey(key); }
                @Override public Iterator<String> iterator() { return Arrays.asList(keys).iterator(); }
            });
        }

        @Override public Set<Entry<String, Object>> entrySet() {
            return Collections.unmodifiableSet(new AbstractSet<>() {
                @Override public int size() { return keys.length; }
                @Override public boolean contains(Object value) {
                    if (!(value instanceof Entry<?, ?> entry)) return false;
                    int i = find(entry.getKey());
                    return i >= 0 && Objects.equals(vector.get(i), entry.getValue());
                }
                @Override public Iterator<Entry<String, Object>> iterator() {
                    return new Iterator<>() {
                        private int ordinal;
                        @Override public boolean hasNext() { return ordinal < keys.length; }
                        @Override public Entry<String, Object> next() {
                            if (!hasNext()) throw new NoSuchElementException();
                            int i = ordinal++;
                            return new SimpleImmutableEntry<>(keys[i], vector.get(i));
                        }
                    };
                }
            });
        }

        @Override public Collection<Object> values() { return Collections.unmodifiableCollection(super.values()); }

        // Preserve the strict unmodifiable-map contract, including no-op/default mutators.
        private static UnsupportedOperationException immutable() { return new UnsupportedOperationException("Immutable UI record"); }
        @Override public Object put(String key, Object value) { throw immutable(); }
        @Override public Object remove(Object key) { throw immutable(); }
        @Override public void putAll(Map<? extends String, ?> map) { throw immutable(); }
        @Override public void clear() { throw immutable(); }
        @Override public Object putIfAbsent(String key, Object value) { throw immutable(); }
        @Override public boolean remove(Object key, Object value) { throw immutable(); }
        @Override public boolean replace(String key, Object oldValue, Object newValue) { throw immutable(); }
        @Override public Object replace(String key, Object value) { throw immutable(); }
        @Override public void replaceAll(BiFunction<? super String, ? super Object, ?> fn) { throw immutable(); }
        @Override public Object computeIfAbsent(String key, Function<? super String, ?> fn) { throw immutable(); }
        @Override public Object computeIfPresent(String key, BiFunction<? super String, ? super Object, ?> fn) { throw immutable(); }
        @Override public Object compute(String key, BiFunction<? super String, ? super Object, ?> fn) { throw immutable(); }
        @Override public Object merge(String key, Object value, BiFunction<? super Object, ? super Object, ?> fn) { throw immutable(); }
    }
}
