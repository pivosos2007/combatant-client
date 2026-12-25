/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import java.math.BigInteger;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPacket.*;

/** Owner-thread data source with atomic, immutable revision publication. Snapshots can cross lanes;
 * neither a snapshot nor an update contains borrowed Minecraft or native resources.
 * Field IDs are zero-based and stable for the lifetime of a schema.
 */
public final class UiScriptDataStore implements AutoCloseable {
    private static final int PAGE_SHIFT = 5, PAGE_SIZE = 1 << PAGE_SHIFT, PAGE_MASK = PAGE_SIZE - 1;
    private static final int MAX_FIELDS = 4096;
    private static final byte MISSING = -3, REFERENCE = -1;
    private static final int CHARACTER = UiScriptDependencies.Cursor.CHARACTER;
    private static final Object[] NO_REFERENCES = new Object[0];
    private static final int[] NO_INTS = new int[0];

    public enum Kind { BOOLEAN, BYTE, SHORT, CHAR, INT, LONG, FLOAT, DOUBLE, VALUE }
    public record Field(String name, Kind kind) {
        public Field { Objects.requireNonNull(name); Objects.requireNonNull(kind); }
    }

    public static final class Schema {
        private final String[] names;
        private final Kind[] kinds;
        private final int[] sorted, referenceOrdinal, referenceCounts, keyBytes;

        public Schema(Field... fields) {
            Objects.requireNonNull(fields);
            if (fields.length > MAX_FIELDS) throw new IllegalArgumentException("UI source has too many fields");
            names = new String[fields.length]; kinds = new Kind[fields.length];
            referenceOrdinal = new int[fields.length];
            keyBytes = new int[fields.length];
            Arrays.fill(referenceOrdinal, -1);
            referenceCounts = new int[(fields.length + PAGE_MASK) >>> PAGE_SHIFT];
            for (int i = 0; i < fields.length; i++) {
                Field field = Objects.requireNonNull(fields[i]);
                names[i] = field.name(); kinds[i] = field.kind();
                if (field.name().length() > (MAX_BYTES - Integer.BYTES) / Character.BYTES) {
                    throw new IllegalArgumentException("UI source field name too large");
                }
                keyBytes[i] = Integer.BYTES + Character.BYTES * field.name().length();
                if (field.kind() == Kind.VALUE) referenceOrdinal[i] = referenceCounts[i >>> PAGE_SHIFT]++;
            }
            String[] ordered = names.clone();
            Arrays.sort(ordered);
            for (int i = 1; i < ordered.length; i++) {
                if (ordered[i].equals(ordered[i - 1])) throw new IllegalArgumentException("Duplicate UI source field: " + ordered[i]);
            }
            sorted = new int[names.length];
            for (int i = 0; i < names.length; i++) sorted[Arrays.binarySearch(ordered, names[i])] = i;
        }

        public int size() { return names.length; }
        public String name(int field) { return names[field]; }
        public Kind kind(int field) { return kinds[field]; }
        public int fieldId(String name) {
            if (name == null) return -1;
            int low = 0, high = sorted.length - 1;
            while (low <= high) {
                int mid = (low + high) >>> 1, field = sorted[mid];
                int cmp = name.compareTo(names[field]);
                if (cmp == 0) return field;
                if (cmp < 0) high = mid - 1;
                else low = mid + 1;
            }
            return -1;
        }
    }

    private static final class Page {
        final byte[] tags;
        final long[] bits, revisions;
        final Object[] references;
        final int[] counts, encoded;

        Page(int size, int referenceCount) {
            tags = new byte[size]; Arrays.fill(tags, MISSING);
            bits = new long[size]; revisions = new long[size];
            references = referenceCount == 0 ? NO_REFERENCES : new Object[referenceCount];
            counts = referenceCount == 0 ? NO_INTS : new int[referenceCount];
            encoded = referenceCount == 0 ? NO_INTS : new int[referenceCount];
        }

        Page(Page source) {
            tags = source.tags.clone(); bits = source.bits.clone(); revisions = source.revisions.clone();
            references = source.references.length == 0 ? NO_REFERENCES : source.references.clone();
            counts = source.counts.length == 0 ? NO_INTS : source.counts.clone();
            encoded = source.encoded.length == 0 ? NO_INTS : source.encoded.clone();
        }

        long wireBytes(int offset, int reference, int keyBytes) {
            int tag = tags[offset];
            return tag == MISSING ? 0 : (long) keyBytes + (tag == REFERENCE ? encoded[reference] : primitiveBytes(tag));
        }

        int logicalCount(int offset, int reference) {
            return switch (tags[offset]) {
                case MISSING -> 0;
                case REFERENCE -> counts[reference];
                default -> 1;
            };
        }
    }

    private final Thread owner = Thread.currentThread();
    private final Object identity = new Object();
    private final Schema schema;
    private final BooleanSupplier publicationAllowed;
    private final Consumer<Snapshot> publication;
    private final UiScriptPacket measurement = new UiScriptPacket();
    private volatile Snapshot current;
    private Update active;
    private boolean closed;

    public UiScriptDataStore(Schema schema) {
        this(schema, null, null);
    }

    UiScriptDataStore(Schema schema, BooleanSupplier publicationAllowed, Consumer<Snapshot> publication) {
        this.schema = Objects.requireNonNull(schema);
        this.publicationAllowed = publicationAllowed;
        this.publication = publication;
        Page[] pages = new Page[schema.referenceCounts.length];
        for (int i = 0; i < pages.length; i++) {
            pages[i] = new Page(Math.min(PAGE_SIZE, schema.size() - (i << PAGE_SHIFT)), schema.referenceCounts[i]);
        }
        current = new Snapshot(identity, schema, pages, NO_INTS, NO_INTS, 0, 1, EMPTY_CONTEXT_BYTES);
    }

    /** The same snapshot object is returned until a nonempty transaction commits. */
    public Snapshot snapshot() { return current; }

    public Update begin(long expectedRevision) {
        checkOwner();
        if (closed) throw new IllegalStateException("UI source is retired");
        if (active != null) throw new IllegalStateException("UI source update is already active");
        Snapshot base = current;
        if (base.revision != expectedRevision) throw new IllegalStateException("Stale UI source revision");
        active = new Update(base);
        return active;
    }

    /** Retires the producer and discards an unfinished transaction. Published snapshots remain valid. */
    @Override public void close() {
        checkOwner();
        if (closed) return;
        closed = true;
        if (active != null) active.close();
    }

    private void checkOwner() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("UI source update outside its owner thread");
    }

    public final class Update implements AutoCloseable {
        private Snapshot base;
        private Page[] pages;
        private long stagedValues, stagedBytes;

        private Update(Snapshot base) {
            this.base = base; pages = base.pages;
            stagedValues = base.logicalValues; stagedBytes = base.packetBytes;
        }

        private void checkActive() {
            checkOwner();
            if (active != this) throw new IllegalStateException("UI source update is closed");
        }

        private void checkKind(int field, Kind kind) {
            checkActive();
            if (schema.kind(field) != kind) throw new IllegalArgumentException("Wrong UI source field type: " + schema.name(field));
        }

        public void setBoolean(int field, boolean value) { checkKind(field, Kind.BOOLEAN); primitive(field, value ? TRUE : FALSE, 0); }
        public void setByte(int field, byte value) { checkKind(field, Kind.BYTE); primitive(field, I8, value); }
        public void setShort(int field, short value) { checkKind(field, Kind.SHORT); primitive(field, I16, value); }
        public void setChar(int field, char value) { checkKind(field, Kind.CHAR); primitive(field, CHARACTER, value); }
        public void setInt(int field, int value) { checkKind(field, Kind.INT); primitive(field, I32, value); }
        public void setLong(int field, long value) { checkKind(field, Kind.LONG); primitive(field, I64, value); }
        public void setFloat(int field, float value) { checkKind(field, Kind.FLOAT); primitive(field, F32, Float.floatToRawIntBits(value)); }
        public void setDouble(int field, double value) { checkKind(field, Kind.DOUBLE); primitive(field, F64, Double.doubleToRawLongBits(value)); }
        public void setNull(int field) { checkActive(); primitive(field, NULL, 0); }
        public void setUndefined(int field) { checkActive(); primitive(field, UNDEFINED, 0); }
        public void remove(int field) { checkActive(); primitive(field, MISSING, 0); }

        private void primitive(int field, int tag, long bits) { put(field, tag, bits, null, 0, 0); }

        /** Detaches complex values once at the producer boundary, never on a render read. */
        public void setValue(int field, Object value) {
            checkKind(field, Kind.VALUE);
            if (projectScalar(field, value)) return;
            Object detached = value instanceof String || value instanceof BigInteger || value instanceof Enum<?>
                    ? value : UiScriptSnapshot.captureField(value);
            if (projectScalar(field, detached)) return;
            int page = field >>> PAGE_SHIFT, offset = field & PAGE_MASK, ref = schema.referenceOrdinal[field];
            Page previous = pages[page];
            if (previous.tags[offset] == REFERENCE && sameReference(previous.references[ref], detached)) return;
            long measured = measurement.measureDetachedField(detached);
            put(field, REFERENCE, 0, detached, (int) (measured >>> 32), (int) measured);
        }

        /** Reuses an existing immutable typed source record without reboxing its fields or
         * recapturing a generic Map. The packet measurement enforces the aggregate wire budget. */
        void setProjectedSnapshot(int field, Snapshot value) {
            checkKind(field, Kind.VALUE);
            Objects.requireNonNull(value);
            int page = field >>> PAGE_SHIFT, offset = field & PAGE_MASK, ref = schema.referenceOrdinal[field];
            Page previous = pages[page];
            if (previous.tags[offset] == REFERENCE && previous.references[ref] == value) return;
            long measured = measurement.measureDetachedField(value);
            put(field, REFERENCE, 0, value, (int) (measured >>> 32), (int) measured);
        }

        /** Copies a field from an immutable snapshot with the same schema; no generic scalar read or recapture. */
        void copyProjectedField(Snapshot source, int field) {
            checkActive();
            if (source.schema != schema) throw new IllegalArgumentException("Projection schema mismatch");
            Page from = source.page(field);
            int offset = field & PAGE_MASK, ref = schema.referenceOrdinal[field];
            int tag = from.tags[offset];
            if (tag == REFERENCE) put(field, tag, from.bits[offset], from.references[ref], from.counts[ref], from.encoded[ref]);
            else primitive(field, tag, from.bits[offset]);
        }

        /** Restricts one detached ordered collection field to a compact independent window. */
        void copyProjectedWindow(Snapshot source, int field, int from, int to) {
            checkKind(field, Kind.VALUE);
            if (source.schema != schema) throw new IllegalArgumentException("Projection schema mismatch");
            List<?> list = source.orderedCollection(field);
            Objects.checkFromToIndex(from, to, list.size());
            if (to - from > combatant.client.render.engine.renderer.ui.runtime.core.UiVirtualViewport.MAX_WINDOW_ITEMS) {
                throw new IllegalArgumentException("Projection window exceeds item limit");
            }
            Object window = list instanceof UiScriptValueVector.ListView packed ? packed.detachedRange(from, to)
                    : Collections.unmodifiableList(new java.util.ArrayList<>(list.subList(from, to)));
            long measured = measurement.measureDetachedField(window);
            put(field, REFERENCE, 0, window, (int) (measured >>> 32), (int) measured);
        }

        private boolean projectScalar(int field, Object value) {
            if (value == null) primitive(field, NULL, 0);
            else if (value == Undefined.VALUE) primitive(field, UNDEFINED, 0);
            else if (value instanceof Boolean b) primitive(field, b ? TRUE : FALSE, 0);
            else if (value instanceof Byte b) primitive(field, I8, b);
            else if (value instanceof Short s) primitive(field, I16, s);
            else if (value instanceof Character c) primitive(field, CHARACTER, c);
            else if (value instanceof Integer i) primitive(field, I32, i);
            else if (value instanceof Long l) primitive(field, I64, l);
            else if (value instanceof Float f) primitive(field, F32, Float.floatToRawIntBits(f));
            else if (value instanceof Double d) primitive(field, F64, Double.doubleToRawLongBits(d));
            else return false;
            return true;
        }

        private void put(int field, int tag, long raw, Object value, int count, int encoded) {
            Objects.checkIndex(field, schema.size());
            int pageId = field >>> PAGE_SHIFT, offset = field & PAGE_MASK, ref = schema.referenceOrdinal[field];
            Page page = pages[pageId];
            if (page.tags[offset] == tag && page.bits[offset] == raw
                    && (tag != REFERENCE || sameReference(page.references[ref], value))) return;
            int keyBytes = schema.keyBytes[field];
            int nextCount = tag == MISSING ? 0 : tag == REFERENCE ? count : 1;
            long nextBytes = tag == MISSING ? 0 : (long) keyBytes + (tag == REFERENCE ? encoded : primitiveBytes(tag));
            long values = stagedValues - page.logicalCount(offset, ref) + nextCount;
            long bytes = stagedBytes - page.wireBytes(offset, ref, keyBytes) + nextBytes;
            // Permit intermediate over-budget replacements while bounding the unpublished graph.
            if (values > 2L * MAX_VALUES || bytes > 2L * MAX_BYTES) {
                throw new IllegalArgumentException("UI source staging limit exceeded");
            }
            if (page == base.pages[pageId]) {
                if (pages == base.pages) pages = pages.clone();
                pages[pageId] = page = new Page(page);
            }
            page.tags[offset] = (byte) tag; page.bits[offset] = raw;
            if (ref >= 0) {
                page.references[ref] = tag == REFERENCE ? value : null;
                page.counts[ref] = tag == REFERENCE ? count : 0;
                page.encoded[ref] = tag == REFERENCE ? encoded : 0;
            }
            stagedValues = values; stagedBytes = bytes;
        }

        /** Publishes only after validating the aggregate value budget. A rejected commit leaves
         * the previous revision, field stamps and detached snapshots intact. The complete request
         * byte limit is checked from cached field sizes without rescanning unchanged values.
         */
        public Snapshot commit() {
            checkActive();
            try {
                if (publicationAllowed != null && !publicationAllowed.getAsBoolean()) {
                    throw new IllegalStateException("UI source inactive at publication");
                }
                if (pages == base.pages) return base;
                long next = Math.incrementExact(base.revision);
                int changed = 0, present = base.size();
                boolean shapeChanged = false;
                for (int p = 0; p < pages.length; p++) {
                    Page before = base.pages[p], after = pages[p];
                    if (before == after) continue;
                    boolean pageChanged = false;
                    for (int i = 0; i < after.tags.length; i++) {
                        int field = (p << PAGE_SHIFT) + i, ref = schema.referenceOrdinal[field];
                        if (sameField(before, after, i, ref)) continue;
                        changed++; pageChanged = true;
                        after.revisions[i] = next;
                        if ((before.tags[i] == MISSING) != (after.tags[i] == MISSING)) {
                            shapeChanged = true;
                            present += after.tags[i] == MISSING ? -1 : 1;
                        }
                    }
                    if (!pageChanged) pages[p] = before;
                }
                if (changed == 0) return base;
                if (stagedValues > MAX_VALUES || stagedValues < 1) throw new IllegalArgumentException("UI source value limit exceeded");
                if (stagedBytes > MAX_BYTES || stagedBytes < EMPTY_CONTEXT_BYTES) throw new IllegalArgumentException("UI source packet byte limit exceeded");
                int[] changes = new int[changed];
                int[] presentIds = shapeChanged ? new int[present] : base.presentIds;
                int ci = 0, pi = 0;
                for (int p = 0; p < pages.length; p++) {
                    Page page = pages[p];
                    if (!shapeChanged && page == base.pages[p]) continue;
                    for (int i = 0; i < page.tags.length; i++) {
                        int field = (p << PAGE_SHIFT) + i;
                        if (page.revisions[i] == next) changes[ci++] = field;
                        if (shapeChanged && page.tags[i] != MISSING) presentIds[pi++] = field;
                    }
                }
                Snapshot result = new Snapshot(identity, schema, pages, presentIds, changes, next, (int) stagedValues, (int) stagedBytes);
                current = result;
                if (publication != null) publication.accept(result);
                return result;
            } finally { close(); }
        }

        @Override public void close() {
            checkOwner();
            if (active != this) return;
            active = null; base = null; pages = null;
        }
    }

    private static int primitiveBytes(int tag) {
        return switch (tag) {
            case NULL, UNDEFINED, FALSE, TRUE -> 1;
            case I8 -> 2;
            case I16 -> 3;
            case I32, F32 -> 5;
            case I64, F64 -> 9;
            case CHARACTER -> 1 + Integer.BYTES + Character.BYTES;
            default -> throw new IllegalStateException("Unknown UI source primitive tag");
        };
    }

    private static boolean sameField(Page a, Page b, int i, int ref) {
        return a.tags[i] == b.tags[i] && a.bits[i] == b.bits[i]
                && (a.tags[i] != REFERENCE || sameReference(a.references[ref], b.references[ref]));
    }

    // Container equality can hide ordering or raw numeric differences. Producers publish a new
    // detached container when explicitly replaced; immutable scalar equality is exact here.
    private static boolean sameReference(Object a, Object b) {
        if (a == b) return true;
        if (a instanceof Float x && b instanceof Float y) return Float.floatToRawIntBits(x) == Float.floatToRawIntBits(y);
        if (a instanceof Double x && b instanceof Double y) return Double.doubleToRawLongBits(x) == Double.doubleToRawLongBits(y);
        return (a instanceof String || a instanceof BigInteger || a instanceof Byte || a instanceof Short
                || a instanceof Integer || a instanceof Long || a instanceof Boolean || a instanceof Character
                || a instanceof Enum<?>) && a.equals(b);
    }

    /** Read-only record in schema order. Last-change revisions are source-local, including removals.
     * Numeric slot reads and packet writes avoid boxed values; generic Map reads project on demand.
     */
    public static final class Snapshot extends AbstractMap<String, Object> implements UiScriptOrderedRecord {
        private final Object identity;
        private final Schema schema;
        private final Page[] pages;
        private final int[] presentIds, changes;
        private final long revision;
        private final int logicalValues, packetBytes;

        private Snapshot(Object identity, Schema schema, Page[] pages, int[] presentIds, int[] changes,
                         long revision, int logicalValues, int packetBytes) {
            this.identity = identity; this.schema = schema; this.pages = pages;
            this.presentIds = presentIds; this.changes = changes;
            this.revision = revision; this.logicalValues = logicalValues; this.packetBytes = packetBytes;
        }

        public Schema schema() { return schema; }
        public long revision() { return revision; }
        public int changedCount() { return changes.length; }
        public int changedFieldAt(int ordinal) { return changes[ordinal]; }
        public long fieldRevision(int field) { return page(field).revisions[field & PAGE_MASK]; }
        public boolean isPresent(int field) { return tag(field) != MISSING; }
        public boolean isNull(int field) { return tag(field) == NULL; }
        public boolean isUndefined(int field) { return tag(field) == UNDEFINED; }
        public byte getByte(int field) { return (byte) require(field, I8); }
        public short getShort(int field) { return (short) require(field, I16); }
        public char getChar(int field) { return (char) require(field, CHARACTER); }
        public int getInt(int field) { return (int) require(field, I32); }
        public long getLong(int field) { return require(field, I64); }
        public float getFloat(int field) { return Float.intBitsToFloat((int) require(field, F32)); }
        public double getDouble(int field) { return Double.longBitsToDouble(require(field, F64)); }
        public boolean getBoolean(int field) {
            int tag = tag(field);
            if (tag != TRUE && tag != FALSE) throw new IllegalStateException("UI source field has no boolean value");
            return tag == TRUE;
        }

        List<?> orderedCollection(int field) {
            if (tag(field) != REFERENCE || !(reference(field) instanceof List<?> list)) {
                throw new IllegalArgumentException("Virtual collection field must be a detached ordered list");
            }
            return list;
        }

        private Page page(int field) { return pages[Objects.checkIndex(field, schema.size()) >>> PAGE_SHIFT]; }
        private int tag(int field) { return page(field).tags[field & PAGE_MASK]; }
        private long raw(int field) { return page(field).bits[field & PAGE_MASK]; }
        private long require(int field, int expected) {
            if (tag(field) != expected) throw new IllegalStateException("UI source field has no value of the requested type");
            return raw(field);
        }
        private Object reference(int field) { return page(field).references[schema.referenceOrdinal[field]]; }
        private Object value(int field) {
            return switch (tag(field)) {
                case MISSING, NULL -> null;
                case UNDEFINED -> Undefined.VALUE;
                case REFERENCE -> reference(field);
                case I8 -> Byte.valueOf((byte) raw(field));
                case I16 -> Short.valueOf((short) raw(field));
                case CHARACTER -> Character.valueOf((char) raw(field));
                default -> UiScriptNodeFields.boxPrimitive(tag(field), raw(field));
            };
        }

        @Override public int size() { return presentIds.length; }
        @Override public String keyAt(int ordinal) { return schema.name(presentIds[ordinal]); }
        @Override public boolean containsKey(Object key) {
            int field = key instanceof String name ? schema.fieldId(name) : -1;
            return field >= 0 && isPresent(field);
        }
        @Override public Object get(Object key) {
            int field = key instanceof String name ? schema.fieldId(name) : -1;
            return field >= 0 ? value(field) : null;
        }
        @Override public void writePacket(int ordinal, UiScriptPacket packet, int depth) {
            int field = presentIds[ordinal], tag = tag(field);
            if (tag == REFERENCE) packet.value(reference(field), depth);
            else packet.primitiveProjection(tag, raw(field), depth);
        }
        @Override public void readDependency(int ordinal, UiScriptDependencies.Cursor out) {
            readField(presentIds[ordinal], out);
        }
        @Override public boolean readDependency(String key, UiScriptDependencies.Cursor out) {
            int field = schema.fieldId(key);
            if (field < 0 || !isPresent(field)) return false;
            readField(field, out);
            return true;
        }
        private void readField(int field, UiScriptDependencies.Cursor out) {
            int tag = tag(field);
            if (tag == REFERENCE) out.object(reference(field));
            else if (tag == UNDEFINED) out.object(Undefined.VALUE);
            else out.primitive(tag, raw(field));
        }

        boolean unchangedDependency(Snapshot other, String kind, List<String> path) {
            if (identity != other.identity || path.isEmpty() || !"props".equals(path.get(0))) return false;
            if (path.size() == 1) return this == other || "keys".equals(kind) && presentIds == other.presentIds;
            int field = schema.fieldId(path.get(1));
            return field < 0 || fieldRevision(field) == other.fieldRevision(field);
        }

        boolean sameSource(Snapshot previous) { return identity == previous.identity; }

        boolean sameWireShape(Snapshot previous) {
            return identity == previous.identity && presentIds == previous.presentIds && revision >= previous.revision;
        }

        /** Requires the same wire shape. The output contains ascending record ordinals. */
        int collectDelta(Snapshot previous, int[] ordinals) {
            if (revision == previous.revision) return 0;
            if (revision - previous.revision == 1) {
                for (int i = 0; i < changes.length; i++) {
                    ordinals[i] = Arrays.binarySearch(presentIds, changes[i]);
                }
                return changes.length;
            }
            int count = 0;
            for (int i = 0; i < presentIds.length; i++) {
                int field = presentIds[i];
                if (pages[field >>> PAGE_SHIFT] != previous.pages[field >>> PAGE_SHIFT]
                        && fieldRevision(field) != previous.fieldRevision(field)) ordinals[count++] = i;
            }
            return count;
        }

        int wireValueBytes(int ordinal) {
            int field = presentIds[ordinal];
            int tag = tag(field);
            return tag == REFERENCE ? page(field).encoded[schema.referenceOrdinal[field]] : primitiveBytes(tag);
        }

        // Package-visible instrumentation for storage regression tests.
        int sharedPages(Snapshot previous) {
            if (identity != previous.identity) return 0;
            int shared = 0;
            for (int i = 0; i < pages.length; i++) if (pages[i] == previous.pages[i]) shared++;
            return shared;
        }
        int logicalValues() { return logicalValues; }
        int packetBytes() { return packetBytes; }

        @Override public Set<Entry<String, Object>> entrySet() {
            return Collections.unmodifiableSet(new AbstractSet<>() {
                @Override public int size() { return presentIds.length; }
                @Override public Iterator<Entry<String, Object>> iterator() {
                    return new Iterator<>() {
                        private int ordinal;
                        @Override public boolean hasNext() { return ordinal < presentIds.length; }
                        @Override public Entry<String, Object> next() {
                            if (!hasNext()) throw new NoSuchElementException();
                            int field = presentIds[ordinal++];
                            return new SimpleImmutableEntry<>(schema.name(field), value(field));
                        }
                    };
                }
            });
        }
        @Override public Set<String> keySet() { return Collections.unmodifiableSet(super.keySet()); }
        @Override public java.util.Collection<Object> values() { return Collections.unmodifiableCollection(super.values()); }
        @Override public Object put(String key, Object value) { throw immutable(); }
        @Override public Object remove(Object key) { throw immutable(); }
        @Override public void putAll(Map<? extends String, ?> map) { throw immutable(); }
        @Override public void clear() { throw immutable(); }
        @Override public Object putIfAbsent(String key, Object value) { throw immutable(); }
        @Override public boolean remove(Object key, Object value) { throw immutable(); }
        @Override public boolean replace(String key, Object oldValue, Object newValue) { throw immutable(); }
        @Override public Object replace(String key, Object value) { throw immutable(); }
        @Override public void replaceAll(java.util.function.BiFunction<? super String, ? super Object, ?> fn) { throw immutable(); }
        @Override public Object computeIfAbsent(String key, java.util.function.Function<? super String, ?> fn) { throw immutable(); }
        @Override public Object computeIfPresent(String key, java.util.function.BiFunction<? super String, ? super Object, ?> fn) { throw immutable(); }
        @Override public Object compute(String key, java.util.function.BiFunction<? super String, ? super Object, ?> fn) { throw immutable(); }
        @Override public Object merge(String key, Object value, java.util.function.BiFunction<? super Object, ? super Object, ?> fn) { throw immutable(); }
        private static UnsupportedOperationException immutable() { return new UnsupportedOperationException("Immutable UI source snapshot"); }
    }
}
