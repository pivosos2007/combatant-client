/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeValidation;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPacket.*;

/** Protocol 1, schema 8: scoped templates, scalar deltas and exact retained subtree wire replay.
 * Child arrays can encode runs of consecutive stable handles without depending on old ordinals.
 * Subtree references are resolved only against the previous acknowledged native bank.
 */
final class UiScriptResultPacket {
    static final int RESULT_SCHEMA = 8;
    static final int DEFINE_NODE = 14, INSTANTIATE_NODE = 15, REUSE_SLOT = 16, REUSE_SUBTREE = 17,
            REUSE_CHILD_RUN = 18;
    static final int SUBTREE_BUDGET = 256 * 1024, MAX_SUBTREE_BYTES = 16 * 1024;
    static final int SLOT_BUDGET = 256 * 1024, MAX_CACHED_SLOT_BYTES = 4096;
    private static final int SLOT_HEADER = 16;
    static final int MAX_NODE_HANDLES = 8192, NODE_HANDLE_BUDGET = 512 * 1024;
    private static final int HANDLE_COST = 32;
    // At most floor(SLOT_BUDGET / (SLOT_HEADER + 2)) entries; keep load below 1/2.
    private static final int MAX_SLOT_INDEX = 32768;

    private static final class NodeScope {
        final int parent; // 0 is virtual root; -1 is an unretained subtree.
        int ordinal, lastHandle;
        HashSet<String> keys;
        NodeScope(int parent) { this.parent = parent; }
    }
    // Transport field codes, not a second authoring schema. Other authored names are literal.
    private static final String[] FIELD_NAMES = {"type", "key", "class", "className", "style", "props", "events", "meta", "children"};
    static final int TEMPLATE_BUDGET = 256 * 1024;
    static final int MAX_TEMPLATES = 4096;

    /** Owned by one Prepared generation; no references into the V8 result buffer survive read(). */
    static final class Templates implements AutoCloseable {
        private final ArrayList<String[]> definitions = new ArrayList<>();
        private SlotStore committedSlots = new SlotStore(), stagingSlots = new SlotStore();
        private SubtreeStore committedSubtrees = new SubtreeStore(), stagingSubtrees = new SubtreeStore();
        private NodeGraph committedGraph = new NodeGraph(), stagingGraph = new NodeGraph();
        private int highHandle;
        private long revision;
        private int bytes;
        long revision() { return revision; }
        int size() { return definitions.size(); }
        int slotBytes() { return committedSlots.used; }
        int handleCount() { return committedGraph.count; }
        int firstRetainedChild(int parent) { return committedGraph.firstChild(parent); }
        int nextRetainedSibling(int handle) { return committedGraph.field(handle, NodeGraph.NEXT); }
        int retainedParent(int handle) { return committedGraph.field(handle, NodeGraph.PARENT); }
        int retainedOrdinal(int handle) { return committedGraph.field(handle, NodeGraph.ORDINAL); }
        int retainedTemplate(int handle) { return committedGraph.field(handle, NodeGraph.TEMPLATE); }
        long graphCapacityBytes() { return committedGraph.capacityBytes() + stagingGraph.capacityBytes(); }
        int subtreeBytes() { return committedSubtrees.used; }
        void clear() {
            definitions.clear(); revision = 0; bytes = 0; highHandle = 0;
            committedGraph.close(); stagingGraph.close();
            committedSlots.close(); stagingSlots.close();
            committedSubtrees.close(); stagingSubtrees.close();
        }
        @Override public void close() { clear(); }
    }

    /** Dense native topology with a sparse handle index. Keys are UTF-16 code units in a
     * separate bounded arena. Record offsets remain stable across growth; the index is rebuilt.
     * Only retained authored nodes appear here, never ephemeral nodes or text literals.
     * Sibling links therefore enumerate retained children; ordinal preserves authored position.
     * This is the single Java authority for handle identity and subtree span ownership.
     */
    private static final class NodeGraph implements AutoCloseable {
        static final int HANDLE = 0, PARENT = 4, ORDINAL = 8, TEMPLATE = 12,
                KEY_OFFSET = 16, KEY_LENGTH = 20, FIRST_CHILD = 24, NEXT = 28,
                SUBTREE_OFFSET = 32, SUBTREE_LENGTH = 36, STRIDE = 40;
        private Arena arena, keyArena;
        private MemorySegment indexSegment;
        private ByteBuffer records, index, keys;
        private int capacity, count, keyUsed, rootFirst;

        private static int bucket(ByteBuffer table, ByteBuffer nodes, int handle) {
            int hash = handle * 0x9e3779b9;
            int mask = table.capacity() / Integer.BYTES - 1;
            int slot = (hash ^ (hash >>> 16)) & mask;
            for (int probes = 0; probes <= mask; probes++, slot = (slot + 1) & mask) {
                int entry = table.getInt(slot * Integer.BYTES) - 1;
                if (entry < 0 || nodes.getInt(entry + HANDLE) == handle) return slot * Integer.BYTES;
            }
            throw new IllegalStateException("UI node graph index is full");
        }

        int find(int handle) {
            if (handle <= 0 || count == 0) return -1;
            return index.getInt(bucket(index, records, handle)) - 1;
        }

        private int require(int handle) {
            int offset = find(handle);
            if (offset < 0) throw new IllegalStateException("Missing retained UI node");
            return offset;
        }

        int field(int handle, int field) { return records.getInt(require(handle) + field); }
        int firstChild(int parent) { return parent == 0 ? rootFirst : field(parent, FIRST_CHILD); }

        private void ensureRecords() {
            if (count < capacity) return;
            int nextCapacity = capacity == 0 ? 64 : capacity * 2;
            if (nextCapacity > MAX_NODE_HANDLES) throw new IllegalStateException("UI node graph limit");
            Arena replacement = Arena.ofConfined();
            ByteBuffer nextRecords, nextIndex;
            MemorySegment nextSegment;
            try {
                nextRecords = replacement.allocate((long) nextCapacity * STRIDE, 8)
                        .asByteBuffer().order(ByteOrder.LITTLE_ENDIAN);
                nextSegment = replacement.allocate((long) nextCapacity * 2 * Integer.BYTES, Integer.BYTES);
                nextIndex = nextSegment.asByteBuffer().order(ByteOrder.LITTLE_ENDIAN);
                if (count != 0) nextRecords.put(0, records, 0, count * STRIDE);
                for (int offset = 0; offset < count * STRIDE; offset += STRIDE) {
                    nextIndex.putInt(bucket(nextIndex, nextRecords, nextRecords.getInt(offset + HANDLE)), offset + 1);
                }
            } catch (RuntimeException | Error failure) {
                replacement.close();
                throw failure;
            }
            if (arena != null) arena.close();
            arena = replacement; records = nextRecords; index = nextIndex;
            indexSegment = nextSegment; capacity = nextCapacity;
        }

        void reserve(int handle, int template, int ordinal, NodeScope scope) {
            ensureRecords();
            int offset = count * STRIDE;
            // Every field is initialized, including links/spans from the previous use of this bank.
            for (int field = 0; field < STRIDE; field += Integer.BYTES) records.putInt(offset + field, 0);
            records.putInt(offset + HANDLE, handle).putInt(offset + PARENT, scope.parent)
                    .putInt(offset + ORDINAL, ordinal).putInt(offset + TEMPLATE, template);
            index.putInt(bucket(index, records, handle), offset + 1);
            count++;
            if (scope.lastHandle != 0) records.putInt(require(scope.lastHandle) + NEXT, handle);
            else if (scope.parent == 0) rootFirst = handle;
            else records.putInt(require(scope.parent) + FIRST_CHILD, handle);
            scope.lastHandle = handle;
        }

        private void ensureKeys(int required) {
            if (keys != null && keys.capacity() >= required) return;
            int nextCapacity = keys == null ? 4096 : keys.capacity();
            while (nextCapacity < required) nextCapacity *= 2;
            if (nextCapacity > NODE_HANDLE_BUDGET) throw new IllegalStateException("UI node graph key limit");
            Arena replacement = Arena.ofConfined();
            ByteBuffer next;
            try {
                next = replacement.allocate(nextCapacity, 8).asByteBuffer().order(ByteOrder.LITTLE_ENDIAN);
                if (keyUsed != 0) next.put(0, keys, 0, keyUsed);
            } catch (RuntimeException | Error failure) {
                replacement.close();
                throw failure;
            }
            if (keyArena != null) keyArena.close();
            keyArena = replacement; keys = next;
        }

        void setKey(int handle, String key) {
            if (key == null) return;
            int offset = require(handle);
            int length = key.length();
            int bytes = Math.multiplyExact(length, Character.BYTES);
            if (bytes > NODE_HANDLE_BUDGET - keyUsed) throw new IllegalStateException("UI node graph key budget");
            ensureKeys(keyUsed + bytes);
            for (int i = 0; i < length; i++) keys.putChar(keyUsed + i * Character.BYTES, key.charAt(i));
            records.putInt(offset + KEY_OFFSET, keyUsed).putInt(offset + KEY_LENGTH, length);
            keyUsed += bytes;
        }

        boolean matches(int offset, int parent, int ordinal, String key) {
            if (records.getInt(offset + PARENT) != parent) return false;
            int length = records.getInt(offset + KEY_LENGTH);
            if (key == null) return length == 0 && records.getInt(offset + ORDINAL) == ordinal;
            if (length != key.length()) return false;
            int start = records.getInt(offset + KEY_OFFSET);
            for (int i = 0; i < length; i++) if (keys.getChar(start + i * Character.BYTES) != key.charAt(i)) return false;
            return true;
        }

        void setSubtree(int handle, int offset, int length) {
            int record = require(handle);
            if (records.getInt(record + SUBTREE_LENGTH) != 0) throw new IllegalStateException("Duplicate retained UI subtree");
            records.putInt(record + SUBTREE_OFFSET, offset).putInt(record + SUBTREE_LENGTH, length);
        }

        void reset() {
            if (count != 0) indexSegment.fill((byte) 0);
            count = keyUsed = rootFirst = 0;
        }

        long capacityBytes() {
            return (long) capacity * (STRIDE + 2 * Integer.BYTES) + (keys == null ? 0 : keys.capacity());
        }

        @Override public void close() {
            if (arena != null) arena.close();
            if (keyArena != null) keyArena.close();
            arena = keyArena = null; indexSegment = null; records = index = keys = null;
            capacity = count = keyUsed = rootFirst = 0;
        }
    }

    /** Packed records: node handle, template ID, field index, byte length, scalar wire bytes.
     * Two independently owned banks allow publication only after complete validation. No boxed values
     * or views into transient packet storage are retained. The arena is confined to the engine lane.
     */
    private static final class SlotStore implements AutoCloseable {
        private Arena arena;
        private ByteBuffer buffer;
        private int used, entries;
        private Arena indexArena;
        private MemorySegment indexSegment;
        private ByteBuffer index;
        private int indexCapacity;

        private static int hash(int handle, int field) {
            int h = (handle * 0x9e3779b9) ^ (field * 0x85ebca6b);
            return h ^ (h >>> 16);
        }

        private static int bucket(ByteBuffer table, int capacity, ByteBuffer records, int handle, int field) {
            int slot = hash(handle, field) & (capacity - 1);
            for (int probes = 0; probes < capacity; probes++, slot = (slot + 1) & (capacity - 1)) {
                int entry = table.getInt(slot * Integer.BYTES) - 1;
                if (entry < 0 || (records.getInt(entry) == handle && records.getInt(entry + 8) == field)) return slot;
            }
            throw new IllegalStateException("UI slot index is full");
        }

        int find(int handle, int field) {
            if (entries == 0) return -1;
            return index.getInt(bucket(index, indexCapacity, buffer, handle, field) * Integer.BYTES) - 1;
        }

        private void ensureIndex() {
            if (indexCapacity >= (entries + 1) * 2) return;
            int capacity = indexCapacity == 0 ? 256 : indexCapacity * 2;
            if (capacity > MAX_SLOT_INDEX) throw new IllegalStateException("UI slot index limit");
            Arena replacement = Arena.ofConfined();
            MemorySegment segment;
            ByteBuffer table;
            try {
                segment = replacement.allocate((long) capacity * Integer.BYTES, Integer.BYTES);
                table = segment.asByteBuffer().order(ByteOrder.LITTLE_ENDIAN);
                for (int offset = 0; offset < used; offset += SLOT_HEADER + buffer.getInt(offset + 12)) {
                    int slot = bucket(table, capacity, buffer, buffer.getInt(offset), buffer.getInt(offset + 8));
                    table.putInt(slot * Integer.BYTES, offset + 1);
                }
            } catch (RuntimeException | Error failure) {
                replacement.close();
                throw failure;
            }
            if (indexArena != null) indexArena.close();
            indexArena = replacement; indexSegment = segment; index = table; indexCapacity = capacity;
        }

        void reset() {
            if (entries != 0) indexSegment.fill((byte) 0);
            used = entries = 0;
        }

        private void ensure(int required) {
            if (buffer != null && required <= buffer.capacity()) return;
            int capacity = buffer == null ? 4096 : buffer.capacity();
            while (capacity < required) capacity *= 2;
            Arena replacement = Arena.ofConfined();
            ByteBuffer next;
            try {
                next = replacement.allocate(capacity, 8).asByteBuffer().order(ByteOrder.LITTLE_ENDIAN);
                if (used != 0) next.put(0, buffer, 0, used);
            } catch (RuntimeException | Error failure) {
                replacement.close();
                throw failure;
            }
            if (arena != null) arena.close();
            arena = replacement;
            buffer = next;
        }

        boolean append(int handle, int template, int field, ByteBuffer source, int offset, int length) {
            if (handle <= 0 || template <= 0 || length <= 1 || length > MAX_CACHED_SLOT_BYTES
                    || length + SLOT_HEADER > SLOT_BUDGET - used) return false;
            int end = used + SLOT_HEADER + length;
            ensure(end);
            ensureIndex();
            int slot = bucket(index, indexCapacity, buffer, handle, field) * Integer.BYTES;
            if (index.getInt(slot) != 0) throw new IllegalStateException("Duplicate retained UI slot");
            buffer.putInt(used, handle).putInt(used + 4, template).putInt(used + 8, field)
                    .putInt(used + 12, length);
            buffer.put(used + SLOT_HEADER, source, offset, length);
            index.putInt(slot, used + 1);
            entries++;
            used = end;
            return true;
        }

        @Override public void close() {
            if (arena != null) arena.close();
            arena = null; buffer = null; used = entries = 0;
            if (indexArena != null) indexArena.close();
            indexArena = null; indexSegment = null; index = null; indexCapacity = 0;
        }
    }

    /** Raw node op streams, including descendant references to entries in this same bank.
     * Only definition-free streams are retained: replay must not redeclare templates.
     * Bytes are owned by the instance, never by the reusable transport buffer.
     */
    private static final class SubtreeStore implements AutoCloseable {
        private Arena arena;
        private ByteBuffer buffer;
        private int used;

        void reset() { used = 0; }

        int append(ByteBuffer source, int offset, int length) {
            if (length <= 5 || length > MAX_SUBTREE_BYTES
                    || length > SUBTREE_BUDGET - used) return -1;
            int required = used + length;
            if (buffer == null || required > buffer.capacity()) {
                int capacity = buffer == null ? 4096 : buffer.capacity();
                while (capacity < required) capacity *= 2;
                Arena replacement = Arena.ofConfined();
                ByteBuffer next;
                try {
                    next = replacement.allocate(capacity, 8).asByteBuffer().order(ByteOrder.LITTLE_ENDIAN);
                    if (used != 0) next.put(0, buffer, 0, used);
                } catch (RuntimeException | Error failure) {
                    replacement.close();
                    throw failure;
                }
                if (arena != null) arena.close();
                arena = replacement; buffer = next;
            }
            buffer.put(used, source, offset, length);
            int start = used;
            used = required;
            return start;
        }

        @Override public void close() {
            reset();
            if (arena != null) arena.close();
            arena = null; buffer = null;
        }
    }

    // New definitions are staged until the entire result (including dependencies) validates.
    private final ArrayList<String[]> pending = new ArrayList<>();
    private Templates templates;
    private int baseCount, templateBytes, highHandle, handleBytes;
    private boolean resetTemplates;
    private final UiScriptObjectConverter converter = new UiScriptObjectConverter();
    // One scratch record per active depth; the converter copies all fields that escape into a spec.
    private final List<Map<String, Object>> scratch = new ArrayList<>();
    private ByteBuffer source;
    private int position, total, values, definitionOps;

    static final class DecodeFailure extends IllegalArgumentException {
        DecodeFailure(String message) { super(message); }
        DecodeFailure(String message, Throwable cause) { super(message, cause); }
    }

    UiScriptRenderResult read(ByteBuffer buffer, long generation, long instance, long acknowledged,
                              long revision, Templates state, boolean tracked) {
        if (source != null) throw new DecodeFailure("UI result reader is busy");
        if (buffer == null || !buffer.isDirect() || buffer.limit() < HEADER_BYTES || buffer.limit() > MAX_BYTES) {
            throw new DecodeFailure("Invalid native UI result storage");
        }
        source = buffer.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN);
        try {
            total = source.getInt(8);
            long base = source.getLong(32);
            if (source.getInt(0) != MAGIC || source.getShort(4) != VERSION || source.getShort(6) != RESULT_SCHEMA
                    || total < HEADER_BYTES || total > source.limit() || source.getInt(12) != (tracked ? 2 : 1)
                    || generation <= 0 || instance <= 0 || acknowledged < 0 || revision <= acknowledged
                    || state == null || state.revision != acknowledged
                    || source.getLong(16) != generation || source.getLong(24) != instance
                    || (base != 0 && base != acknowledged) || source.getLong(40) != revision
                    || source.getInt(48) != HEADER_BYTES || source.getInt(52) != total - HEADER_BYTES
                    || source.getLong(56) != 0) throw invalid("header or request identity");
            templates = state;
            resetTemplates = base == 0;
            baseCount = resetTemplates ? 0 : state.definitions.size();
            templateBytes = resetTemplates ? 0 : state.bytes;
            position = HEADER_BYTES;
            values = handleBytes = definitionOps = 0;
            highHandle = resetTemplates ? 0 : state.highHandle;
            state.stagingSlots.reset();
            state.stagingSubtrees.reset();
            state.stagingGraph.reset();
            NodeScope scope = new NodeScope(0);
            int tag = tag(0);
            UiNodeSpec root;
            if (tag == DEFINE_NODE || tag == INSTANTIATE_NODE) root = node(tag, 0, scope);
            else if (tag == REUSE_SUBTREE) root = reuseSubtree(0, scope);
            else if (tag == ARRAY) {
                var children = new ArrayList<UiNodeSpec>();
                childArray(0, children, "root", scope);
                root = converter.fragment(children);
            } else throw invalid("root must be a node or fragment");
            var dependencies = tracked ? UiScriptDependencies.parse(value(tag(0), 0)) : null;
            if (position != total) throw invalid("trailing payload bytes");
            UiScriptRenderResult result = tracked ? UiScriptRenderResult.tracked(root, dependencies) : UiScriptRenderResult.ok(root);
            // Reserve capacity before dropping a last-good dictionary, then publish as one lane-owned commit.
            state.definitions.ensureCapacity(baseCount + pending.size());
            if (resetTemplates) state.definitions.clear();
            for (int i = 0; i < pending.size(); i++) state.definitions.add(pending.get(i));
            state.bytes = templateBytes;
            SlotStore previous = state.committedSlots;
            state.committedSlots = state.stagingSlots;
            state.stagingSlots = previous;
            state.stagingSlots.reset();
            SubtreeStore previousSubtrees = state.committedSubtrees;
            state.committedSubtrees = state.stagingSubtrees;
            state.stagingSubtrees = previousSubtrees;
            state.stagingSubtrees.reset();
            NodeGraph previousGraph = state.committedGraph;
            state.committedGraph = state.stagingGraph;
            state.stagingGraph = previousGraph;
            state.stagingGraph.reset();
            state.highHandle = highHandle;
            state.revision = revision;
            return result;
        } catch (DecodeFailure failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw new DecodeFailure("Invalid UI result: " + failure.getMessage(), failure);
        } finally {
            source = null;
            if (templates != null) {
                templates.stagingSlots.reset();
                templates.stagingSubtrees.reset();
                templates.stagingGraph.reset();
            }
            templates = null;
            pending.clear();
            baseCount = templateBytes = highHandle = handleBytes = 0;
            resetTemplates = false;
            position = total = values = definitionOps = 0;
        }
    }

    private String[] nodeTemplate(int op, int id) {
        int known = baseCount + pending.size();
        if (op == INSTANTIATE_NODE) {
            if (id <= 0 || id > known) throw invalid("unknown template id");
            return id <= baseCount ? templates.definitions.get(id - 1) : pending.get(id - baseCount - 1);
        }
        definitionOps++;
        // ID zero is a transient shape, used when retaining another definition would exceed budget.
        if (id < 0 || (id != 0 && (id != known + 1 || id > MAX_TEMPLATES))) throw invalid("template definition id");
        int count = count(1);
        long cost = 16L + 8L * count;
        if (id != 0 && cost > TEMPLATE_BUDGET - templateBytes) throw invalid("template retention budget");
        String[] keys = new String[count];
        var unique = new HashSet<String>(Math.min(count, 256));
        for (int i = 0; i < count; i++) {
            int code = Byte.toUnsignedInt(source.get(take(1)));
            if (code > FIELD_NAMES.length) throw invalid("unknown node field code");
            String key = code == 0 ? string() : FIELD_NAMES[code - 1];
            if (!unique.add(key)) throw invalid("duplicate node field");
            keys[i] = key;
            cost += 2L * key.length();
            if (id != 0 && cost > TEMPLATE_BUDGET - templateBytes) throw invalid("template retention budget");
        }
        if (id != 0) {
            pending.add(keys);
            templateBytes += (int) cost;
        }
        return keys;
    }

    private void beginHandle(int handle, int templateId, int ordinal, NodeScope scope) {
        if (handle == 0) return;
        if (handle < 0 || scope.parent < 0 || templates.stagingGraph.count >= MAX_NODE_HANDLES
                || templates.stagingGraph.find(handle) >= 0) throw invalid("node handle bounds or duplicate");
        if (handle > highHandle) {
            if (handle != highHandle + 1) throw invalid("nonsequential new node handle");
            highHandle = handle;
        } else if (resetTemplates || templates.committedGraph.find(handle) < 0) {
            throw invalid("unknown or retired node handle");
        }
        // Reserve before descending; a descendant must not claim its ancestor's handle.
        templates.stagingGraph.reserve(handle, templateId, ordinal, scope);
    }

    private void validateHandle(int handle, NodeScope scope, int ordinal, Object rawKey) {
        if (handle == 0) return;
        String key = rawKey instanceof String text && !text.isEmpty() ? text : null;
        if (key != null) {
            if (scope.keys == null) scope.keys = new HashSet<>();
            if (!scope.keys.add(key)) throw invalid("duplicate retained sibling key");
        }
        long cost = HANDLE_COST + (key == null ? 0L : 2L * key.length());
        if (cost > NODE_HANDLE_BUDGET - handleBytes) throw invalid("node handle budget");
        handleBytes += (int) cost;
        NodeGraph previous = templates.committedGraph;
        int old = resetTemplates ? -1 : previous.find(handle);
        if (old >= 0 && !previous.matches(old, scope.parent, ordinal, key)) throw invalid("node handle identity mismatch");
        templates.stagingGraph.setKey(handle, key);
    }

    private UiNodeSpec node(int op, int depth, NodeScope scope) {
        int start = position - 1, definitionsBefore = definitionOps;
        int ordinal = ++scope.ordinal;
        int templateId = source.getInt(take(4));
        int handle = source.getInt(take(4));
        beginHandle(handle, templateId, ordinal, scope);
        String[] keys = nodeTemplate(op, templateId);
        int count = keys.length;
        if (count > total - position || count > MAX_VALUES - values) throw invalid("slot count");
        while (scratch.size() <= depth) scratch.add(null);
        Map<String, Object> fields = scratch.get(depth);
        if (fields == null) {
            fields = new LinkedHashMap<>(Math.min(count, 64));
            scratch.set(depth, fields);
        }
        List<UiNodeSpec> children = List.of();
        try {
            for (int i = 0; i < count; i++) {
                String key = keys[i];
                if ("children".equals(key)) {
                    int tag = tag(depth + 1);
                    if (UiRuntimeValidation.enabled() && tag != ARRAY && tag != DEFINE_NODE && tag != INSTANTIATE_NODE && tag != REUSE_SUBTREE && tag != NULL
                            && tag != UNDEFINED && tag != FALSE && tag != TRUE) {
                        throw invalid("children must be a node, iterable, boolean or null");
                    }
                    if (tag != NULL && tag != UNDEFINED && tag != FALSE && tag != TRUE) {
                        children = new ArrayList<>();
                        child(tag, depth + 1, children, "children", new NodeScope(handle == 0 ? -1 : handle));
                    }
                } else {
                    fields.put(key, slot(handle, templateId, i, depth + 1));
                }
            }
            validateHandle(handle, scope, ordinal, fields.get("key"));
            UiNodeSpec spec = converter.nodeFields(fields, children);
            if (handle > 0 && op == INSTANTIATE_NODE && definitionsBefore == definitionOps) {
                int length = position - start;
                int offset = templates.stagingSubtrees.append(source, start, length);
                if (offset >= 0) templates.stagingGraph.setSubtree(handle, offset, length);
            }
            return spec;
        } finally {
            fields.clear();
            // Avoid permanently retaining a very large hash table after an unusual node.
            if (count > 256) scratch.set(depth, null);
        }
    }

    private UiNodeSpec reuseSubtree(int depth, NodeScope scope) {
        return reuseSubtree(source.getInt(take(4)), depth, scope);
    }

    private UiNodeSpec reuseSubtree(int handle, int depth, NodeScope scope) {
        if (resetTemplates || handle <= 0) throw invalid("subtree reuse without acknowledged handle");
        SubtreeStore old = templates.committedSubtrees;
        NodeGraph graph = templates.committedGraph;
        int record = graph.find(handle);
        if (record < 0) throw invalid("unknown retained subtree");
        if (scope.parent < 0 || graph.records.getInt(record + NodeGraph.PARENT) != scope.parent) {
            throw invalid("retained subtree parent mismatch");
        }
        int length = graph.records.getInt(record + NodeGraph.SUBTREE_LENGTH);
        int offset = graph.records.getInt(record + NodeGraph.SUBTREE_OFFSET);
        if (length <= 0 || offset < 0 || offset > old.used - length) throw invalid("unknown retained subtree");
        ByteBuffer packet = source;
        int packetPosition = position, packetTotal = total;
        try {
            source = old.buffer;
            position = offset;
            total = offset + length;
            if (Byte.toUnsignedInt(source.get(take(1))) != INSTANTIATE_NODE
                    || total - position < 8 || source.getInt(position + 4) != handle) {
                throw invalid("retained subtree identity");
            }
            // The marker already consumed the root value. Descendants consume their normal
            // logical values/depth, and use the same parent/slot validation as fresh nodes.
            UiNodeSpec spec = node(INSTANTIATE_NODE, depth, scope);
            if (position != total || templates.stagingGraph.field(handle, NodeGraph.SUBTREE_LENGTH) == 0) {
                throw invalid("retained subtree bounds or budget");
            }
            return spec;
        } finally {
            source = packet;
            position = packetPosition;
            total = packetTotal;
        }
    }

    private static boolean cacheableScalar(int tag) {
        return switch (tag) {
            case I8, I16, I32, I64, F32, F64, STRING, BIGINT -> true;
            default -> false;
        };
    }

    private Object slot(int handle, int templateId, int field, int depth) {
        int start = position;
        int wireTag = tag(depth);
        SlotStore next = templates.stagingSlots;
        if (wireTag != REUSE_SLOT) {
            Object decoded = value(wireTag, depth);
            if (cacheableScalar(wireTag)) next.append(handle, templateId, field, source, start, position - start);
            return decoded;
        }
        if (resetTemplates || templateId == 0 || handle == 0) throw invalid("slot reuse without acknowledged node/template");
        SlotStore old = templates.committedSlots;
        int entry = old.find(handle, field);
        if (entry < 0 || old.buffer.getInt(entry + 4) != templateId) {
            throw invalid("unknown retained slot");
        }
        int length = old.buffer.getInt(entry + 12);
        int offset = entry + SLOT_HEADER;
        // Re-decode only a previously validated scalar. The current packet's bounds and value count
        // are restored even on failure. A reused scalar consumes exactly one logical value.
        ByteBuffer packet = source;
        int packetPosition = position, packetTotal = total;
        try {
            source = old.buffer;
            position = offset;
            total = offset + length;
            int cachedTag = Byte.toUnsignedInt(source.get(take(1)));
            if (!cacheableScalar(cachedTag)) throw invalid("retained slot type");
            Object decoded = value(cachedTag, depth);
            if (position != total || !next.append(handle, templateId, field, source, offset, length)) {
                throw invalid("retained slot bounds or budget");
            }
            return decoded;
        } finally {
            source = packet;
            position = packetPosition;
            total = packetTotal;
        }
    }

    private void childArray(int depth, List<UiNodeSpec> out, String path, NodeScope scope) {
        // Unlike a value array, the count is logical: a single run may represent many children.
        int count = source.getInt(take(Integer.BYTES));
        if (count < 0 || count > MAX_VALUES - values || (count != 0 && position == total)) {
            throw invalid("child collection size");
        }
        boolean validate = UiRuntimeValidation.enabled();
        for (int i = 0; i < count;) {
            int op = tag(depth + 1);
            if (op == REUSE_CHILD_RUN) {
                i += reuseChildRun(depth + 1, count - i, out, scope);
            } else {
                child(op, depth + 1, out, validate ? path + "[" + i + "]" : path, scope);
                i++;
            }
        }
    }

    /** A run is exactly equivalent to adjacent REUSE_SUBTREE operations. Its signed count
     * selects +1 or -1 handle steps, independent of any previous sibling order. This matters
     * when a retained parent containing this instruction is itself replayed in a later revision.
     * Each expanded child goes through normal identity, depth, slot, and budget validation.
     */
    private int reuseChildRun(int depth, int remaining, List<UiNodeSpec> out, NodeScope scope) {
        int first = source.getInt(take(Integer.BYTES));
        int signedCount = source.getInt(take(Integer.BYTES));
        long length = Math.abs((long) signedCount);
        int step = signedCount < 0 ? -1 : 1;
        long last = first + (length - 1) * step;
        if (resetTemplates || scope.parent < 0 || length < 2 || length > MAX_NODE_HANDLES
                || length > remaining || length - 1 > MAX_VALUES - values
                || first <= 0 || last <= 0 || last > Integer.MAX_VALUE) {
            throw invalid("retained child run bounds");
        }
        int count = (int) length;
        for (int i = 0; i < count; i++) {
            // tag() counted the first logical child; the recursive reader counts descendants.
            if (i != 0 && ++values > MAX_VALUES) throw invalid("value limit");
            out.add(reuseSubtree(first + i * step, depth, scope));
        }
        return count;
    }

    private void child(int tag, int depth, List<UiNodeSpec> out, String path, NodeScope scope) {
        switch (tag) {
            case NULL, UNDEFINED, FALSE, TRUE -> { }
            case DEFINE_NODE, INSTANTIATE_NODE -> out.add(node(tag, depth, scope));
            case REUSE_SUBTREE -> out.add(reuseSubtree(depth, scope));
            case RECORD -> throw invalid("record in node position");
            case ARRAY -> childArray(depth, out, path, scope);
            default -> converter.appendChildren(value(tag, depth), out, path);
        }
    }

    private Object value(int tag, int depth) {
        return switch (tag) {
            // Existing Java props/style contracts normalize undefined to null. The wire retains
            // a distinct tag and absent keys are still absent. Typed slots can later retain it.
            case NULL, UNDEFINED -> null;
            case FALSE -> false;
            case TRUE -> true;
            case I8 -> (int) source.get(take(1));
            case I16 -> (int) source.getShort(take(2));
            case I32 -> source.getInt(take(4));
            case I64 -> source.getLong(take(8));
            case F32 -> source.getFloat(take(4));
            case F64 -> source.getDouble(take(8));
            case STRING -> string();
            case BIGINT -> bigInteger();
            case ARRAY -> {
                int count = count(1);
                var list = new ArrayList<Object>(Math.min(count, 1024));
                for (int i = 0; i < count; i++) list.add(value(tag(depth + 1), depth + 1));
                yield list;
            }
            case RECORD -> {
                int count = count(5);
                var map = new LinkedHashMap<String, Object>(Math.min(count, 256));
                for (int i = 0; i < count; i++) {
                    String key = string();
                    if (map.containsKey(key)) throw invalid("duplicate record key");
                    map.put(key, value(tag(depth + 1), depth + 1));
                }
                yield map;
            }
            default -> throw invalid("unknown value tag " + tag);
        };
    }

    private int tag(int depth) {
        if (depth > MAX_DEPTH || ++values > MAX_VALUES) throw invalid("value limit");
        return Byte.toUnsignedInt(source.get(take(1)));
    }

    private int count(int minBytesPerElement) {
        int count = source.getInt(take(4));
        if (count < 0 || count > (total - position) / minBytesPerElement || count > MAX_VALUES - values) {
            throw invalid("collection size");
        }
        return count;
    }

    private String string() {
        int length = source.getInt(take(4));
        if (length < 0 || length > (total - position) / Character.BYTES) throw invalid("string size");
        int offset = take(length * Character.BYTES);
        if (length == 0) return "";
        char[] chars = new char[length];
        for (int i = 0; i < length; i++) chars[i] = source.getChar(offset + i * Character.BYTES);
        return new String(chars);
    }

    private BigInteger bigInteger() {
        // Bound before allocating the string, not after decoding an arbitrarily large value.
        if (total - position < 4 || source.getInt(position) > MAX_BIGINT_DECIMAL_CHARS) throw invalid("BigInt size");
        String digits = string();
        int first = digits.startsWith("-") ? 1 : 0;
        if (first == digits.length() || (digits.charAt(first) == '0' && digits.length() != 1)) throw invalid("BigInt format");
        for (int i = first; i < digits.length(); i++) {
            char c = digits.charAt(i);
            if (c < '0' || c > '9') throw invalid("BigInt format");
        }
        BigInteger number = new BigInteger(digits);
        if (number.bitLength() > MAX_BIGINT_BITS) throw invalid("BigInt size");
        return number;
    }

    private int take(int n) {
        if (n < 0 || n > total - position) throw invalid("payload bounds");
        int offset = position;
        position += n;
        return offset;
    }

    private DecodeFailure invalid(String reason) {
        return new DecodeFailure("Invalid UI result packet: " + reason + " at " + position);
    }

    // Compiled once, in the same private isolate closure as the request decoder, before
    // user modules run. One reusable backing per isolate, never reachable by render(ctx).
    static final String ENCODER_SOURCE = String.format(java.util.Locale.ROOT, """
            const NativeArrayBuffer = ArrayBuffer, NativeUint8Array = Uint8Array, NativeUint32Array = Uint32Array;
            const clearIndex = bindCall(Uint32Array.prototype.fill);
            const NativeWeakSet = WeakSet, NativePromise = Promise, NativeMap = Map;
            const mapGet = bindCall(Map.prototype.get), mapSet = bindCall(Map.prototype.set);
            const imul = Math.imul;
            const nodeFields = ['%s'];
            const nodeFieldIds = new NativeMap();
            for (let i = 0; i < nodeFields.length; i++) mapSet(nodeFieldIds, nodeFields[i], i + 1);
            const objectKeys = Object.keys, getPrototype = Object.getPrototypeOf, objectProto = Object.prototype;
            const setU8 = bindCall(DataView.prototype.setUint8), setU16 = bindCall(DataView.prototype.setUint16);
            const setU32 = bindCall(DataView.prototype.setUint32), setI32 = bindCall(DataView.prototype.setInt32);
            const setI64 = bindCall(DataView.prototype.setBigInt64), setF64 = bindCall(DataView.prototype.setFloat64);
            const copyBytes = bindCall(Uint8Array.prototype.set), charCode = bindCall(String.prototype.charCodeAt);
            const weakHas = bindCall(WeakSet.prototype.has), weakAdd = bindCall(WeakSet.prototype.add);
            const weakDelete = bindCall(WeakSet.prototype.delete), bigString = bindCall(BigInt.prototype.toString);
            const isInteger = Number.isInteger, sameValue = Object.is;
            const resultHeader = %d, resultLimit = %d, resultValueLimit = %d, resultDepthLimit = %d;
            const resultBigLimit = 1n << %dn;
            const resultNull = %d, resultUndefined = %d, resultFalse = %d, resultTrue = %d;
            const resultI32 = %d, resultF64 = %d, resultString = %d, resultArray = %d, resultRecord = %d, resultBig = %d;
            const defineNode = %d, instantiateNode = %d, reuseSlot = %d, reuseSubtree = %d, reuseChildRun = %d;
            const templateBudget = %d, maxTemplates = %d, subtreeBudget = %d, maxSubtreeBytes = %d;
            const slotBudget = %d, maxSlotBytes = %d, slotHeader = %d;
            const maxNodeHandles = %d, nodeHandleBudget = %d, handleCost = %d, maxSlotIndex = %d;
            let resultBuffer = null, resultView = null, resultCapacity = 0, resultBusy = false;
            function newSlotStore() { return {buffer: null, view: null, capacity: 0, used: 0, index: null, entries: 0}; }
            function resetSlots(store) {
              if (store.entries !== 0) clearIndex(store.index, 0);
              store.entries = store.used = 0;
            }
            function slotBucket(index, view, handle, field) {
              const h = imul(handle, 0x9e3779b9) ^ imul(field, 0x85ebca6b);
              const mask = index.length - 1;
              let slot = (h ^ (h >>> 16)) & mask;
              for (let probes = 0; probes < index.length; probes++, slot = (slot + 1) & mask) {
                const entry = index[slot] - 1;
                if (entry < 0 || (getU32(view, entry, true) === handle && getU32(view, entry + 8, true) === field)) return slot;
              }
              throw new NativeError('UI slot index is full');
            }
            function findSlot(store, handle, field) {
              return store.entries === 0 ? -1 : store.index[slotBucket(store.index, store.view, handle, field)] - 1;
            }
            function ensureSlotIndex(store) {
              if (store.index !== null && store.index.length >= (store.entries + 1) * 2) return;
              const capacity = store.index === null ? 256 : store.index.length * 2;
              if (capacity > maxSlotIndex) throw new NativeError('UI slot index limit');
              const index = new NativeUint32Array(capacity);
              for (let offset = 0; offset < store.used; offset += slotHeader + getU32(store.view, offset + 12, true)) {
                const slot = slotBucket(index, store.view, getU32(store.view, offset, true), getU32(store.view, offset + 8, true));
                index[slot] = offset + 1;
              }
              store.index = index;
            }
            function newSubtreeStore() { return {buffer: null, view: null, capacity: 0, used: 0, spans: new NativeMap()}; }
            function resetSubtrees(store) { store.used = 0; store.spans = new NativeMap(); }
            function newNodeScope(parent) { return {parent, ordinal: 0, retained: null}; }
            function newResultTemplates() {
              return {buckets: new NativeMap(), count: 0, bytes: 0, revision: 0n,
                slots: newSlotStore(), staging: newSlotStore(), handles: new NativeMap(), highHandle: 0,
                subtrees: newSubtreeStore(), stagingSubtrees: newSubtreeStore()};
            }
            function resetResultTemplates(state) {
              state.buckets = new NativeMap(); state.count = 0; state.bytes = 0; state.revision = 0n;
              state.handles = new NativeMap(); state.highHandle = 0;
              resetSlots(state.slots); resetSlots(state.staging);
              resetSubtrees(state.subtrees); resetSubtrees(state.stagingSubtrees);
            }
            function ensureSlotCapacity(store, required) {
              if (required <= store.capacity) return;
              let capacity = store.capacity || 4096;
              while (capacity < required) capacity *= 2;
              const next = new NativeArrayBuffer(capacity);
              if (store.used !== 0) copyBytes(new NativeUint8Array(next), new NativeUint8Array(store.buffer, 0, store.used));
              store.buffer = next; store.view = new NativeDataView(next); store.capacity = capacity;
            }
            function encodeResult(result, tracked, generation, instance, revision, acknowledged, state) {
              // Preserve native promise handling in the Java session for untracked renders.
              if (!tracked && result instanceof NativePromise) return result;
              if (resultBusy) throw new NativeError('UI result encoder is busy');
              resultBusy = true;
              let p = resultHeader, values = 0, definitionOps = 0;
              try {
                if (state.revision !== acknowledged) resetResultTemplates(state);
                const base = state.revision;
                const old = state.slots, next = state.staging;
                resetSlots(next);
                const oldSubtrees = state.subtrees, nextSubtrees = state.stagingSubtrees;
                resetSubtrees(nextSubtrees);
                const nextHandles = new NativeMap();
                let highHandle = state.highHandle, handleCount = 0, handleBytes = 0;
                function nodeHandle(scope, rawKey) {
                  const ordinal = ++scope.ordinal;
                  if (scope.parent < 0) return 0;
                  const keyed = typeof rawKey === 'string' && rawKey.length !== 0;
                  const identity = keyed ? rawKey : ordinal;
                  const cost = handleCost + (keyed ? rawKey.length * 2 : 0);
                  if (handleCount >= maxNodeHandles || cost > nodeHandleBudget - handleBytes) return 0;
                  if (scope.retained !== null && mapGet(scope.retained, identity) !== undefined) return 0;
                  const prior = mapGet(state.handles, scope.parent);
                  let handle = prior === undefined ? undefined : mapGet(prior, identity);
                  if (handle === undefined) {
                    if (highHandle === 0x7fffffff) return 0;
                    handle = ++highHandle;
                  }
                  if (scope.retained === null) {
                    scope.retained = new NativeMap(); mapSet(nextHandles, scope.parent, scope.retained);
                  }
                  mapSet(scope.retained, identity, handle);
                  handleCount++; handleBytes += cost;
                  return handle;
                }
                const active = new NativeWeakSet();
                const fail = why => { throw new NativeError('Invalid UI render result: ' + why); };
                function ensure(needed) {
                  if (needed > resultLimit) fail('byte limit');
                  if (needed <= resultCapacity) return;
                  let nextCapacity = resultCapacity || 4096;
                  while (nextCapacity < needed) nextCapacity *= 2;
                  const next = new NativeArrayBuffer(nextCapacity);
                  if (resultBuffer !== null) {
                    // Growth copies only the prefix already written in this invocation.
                    copyBytes(new NativeUint8Array(next), new NativeUint8Array(resultBuffer, 0, p));
                  }
                  resultBuffer = next;
                  resultView = new NativeDataView(next);
                  resultCapacity = nextCapacity;
                }
                function reserve(n) {
                  if (n < 0 || n > resultLimit - p) fail('byte limit');
                  const offset = p;
                  ensure(p + n);
                  p += n;
                  return offset;
                }
                function u8(n) { const offset = reserve(1); setU8(resultView, offset, n); }
                function u32(n) { const offset = reserve(4); setU32(resultView, offset, n, true); }
                function i32(n) { const offset = reserve(4); setI32(resultView, offset, n, true); }
                function f64(n) { const offset = reserve(8); setF64(resultView, offset, n, true); }
                function str(s) {
                  const n = s.length;
                  if (n > floor((resultLimit - p - 4) / 2)) fail('string size');
                  u32(n);
                  const start = reserve(n * 2);
                  for (let i = 0; i < n; i++) setU16(resultView, start + i * 2, charCode(s, i), true);
                }
                function nodeShape(keys, handle) {
                  // Order is part of the shape, preserving authored property enumeration semantics.
                  // Numeric hash is only a lookup accelerator; every candidate is compared exactly.
                  let hash = 2166136261, cost = 16 + 8 * keys.length;
                  for (let i = 0; i < keys.length; i++) {
                    const key = keys[i]; cost += 2 * key.length;
                    hash = imul(hash ^ key.length, 16777619);
                    for (let j = 0; j < key.length; j++) hash = imul(hash ^ charCode(key, j), 16777619);
                  }
                  let bucket = mapGet(state.buckets, hash);
                  if (bucket !== undefined) {
                    outer: for (let i = 0; i < bucket.length; i++) {
                      const shape = bucket[i];
                      if (shape.keys.length !== keys.length) continue;
                      for (let j = 0; j < keys.length; j++) if (shape.keys[j] !== keys[j]) continue outer;
                      u8(instantiateNode); u32(shape.id); u32(handle); return shape.id;
                    }
                  }
                  let id = 0;
                  if (state.count < maxTemplates && cost <= templateBudget - state.bytes &&
                      (bucket === undefined || bucket.length < 32)) {
                    id = ++state.count; state.bytes += cost;
                    if (bucket === undefined) { bucket = []; mapSet(state.buckets, hash, bucket); }
                    bucket[bucket.length] = {keys, id};
                  }
                  definitionOps++;
                  u8(defineNode); u32(id); u32(handle); u32(keys.length);
                  for (let i = 0; i < keys.length; i++) {
                    const key = keys[i], code = mapGet(nodeFieldIds, key) || 0;
                    u8(code); if (code === 0) str(key);
                  }
                  return id;
                }
                function writeSlot(v, depth, handle, template, field) {
                  const start = p;
                  write(v, depth, false);
                  const length = p - start, tag = getU8(resultView, start);
                  // Null/undefined/boolean already occupy one byte. Complex values are still full.
                  if (handle === 0 || template === 0 || length <= 1 || length > maxSlotBytes ||
                      (tag !== resultI32 && tag !== resultF64 && tag !== resultString && tag !== resultBig) ||
                      slotHeader + length > slotBudget - next.used) return;
                  const entry = findSlot(old, handle, field), oldStart = entry + slotHeader;
                  let same = entry >= 0 && getU32(old.view, entry + 4, true) === template &&
                    getU32(old.view, entry + 12, true) === length;
                  const end = next.used + slotHeader + length;
                  ensureSlotCapacity(next, end);
                  ensureSlotIndex(next);
                  const bucket = slotBucket(next.index, next.view, handle, field);
                  if (next.index[bucket] !== 0) fail('duplicate retained slot');
                  setU32(next.view, next.used, handle, true);
                  setU32(next.view, next.used + 4, template, true);
                  setU32(next.view, next.used + 8, field, true);
                  setU32(next.view, next.used + 12, length, true);
                  const nextStart = next.used + slotHeader;
                  // Compare exact wire bits while copying to the staging bank, without allocating
                  // a temporary typed-array view or a boxed cache entry for each slot.
                  let i = 0;
                  for (; i + 4 <= length; i += 4) {
                    const bits = getU32(resultView, start + i, true);
                    if (same && bits !== getU32(old.view, oldStart + i, true)) same = false;
                    setU32(next.view, nextStart + i, bits, true);
                  }
                  for (; i < length; i++) {
                    const bits = getU8(resultView, start + i);
                    if (same && bits !== getU8(old.view, oldStart + i)) same = false;
                    setU8(next.view, nextStart + i, bits);
                  }
                  next.index[bucket] = next.used + 1; next.entries++;
                  next.used = end;
                  if (same) { p = start; u8(reuseSlot); }
                }
                function retainSubtree(handle, start, definitionsBefore) {
                  const length = p - start;
                  if (handle === 0 || definitionsBefore !== definitionOps || length <= 5 ||
                      length > maxSubtreeBytes || length > subtreeBudget - nextSubtrees.used) return;
                  const previous = mapGet(oldSubtrees.spans, handle);
                  let same = previous !== undefined && previous.length === length;
                  const offset = nextSubtrees.used;
                  ensureSlotCapacity(nextSubtrees, offset + length);
                  // Descendants are staged first, so any embedded REUSE_SUBTREE refers to a
                  // live entry in the same next bank. Equality is exact, never hash-only.
                  let i = 0;
                  for (; i + 4 <= length; i += 4) {
                    const bits = getU32(resultView, start + i, true);
                    if (same && bits !== getU32(oldSubtrees.view, previous.offset + i, true)) same = false;
                    setU32(nextSubtrees.view, offset + i, bits, true);
                  }
                  for (; i < length; i++) {
                    const bits = getU8(resultView, start + i);
                    if (same && bits !== getU8(oldSubtrees.view, previous.offset + i)) same = false;
                    setU8(nextSubtrees.view, offset + i, bits);
                  }
                  mapSet(nextSubtrees.spans, handle, {offset, length});
                  nextSubtrees.used += length;
                  if (same) { p = start; u8(reuseSubtree); u32(handle); }
                }
                function writeArray(v, depth, nodePosition, scope) {
                  const n = v.length;
                  if (n > resultValueLimit - values || n > resultLimit - p - 5) fail('array size');
                  u8(resultArray); u32(n);
                  let runStart = 0, first = 0, last = 0, count = 0, step = 0;
                  for (let i = 0; i < n; i++) {
                    const start = p;
                    write(hasOwn(v, i) ? v[i] : undefined, depth + 1, nodePosition, scope);
                    if (!nodePosition || p - start !== 5 || getU8(resultView, start) !== reuseSubtree) {
                      count = 0;
                      continue;
                    }
                    const handle = getU32(resultView, start + 1, true);
                    const delta = handle - last;
                    if (count === 0 || (count === 1 ? delta !== 1 && delta !== -1 : delta !== step)) {
                      runStart = start; first = last = handle; count = 1; step = 0;
                    } else {
                      if (count === 1) {
                        step = delta;
                        p = runStart;
                        u8(reuseChildRun); u32(first); i32(2 * step);
                      } else {
                        p = start;
                        setI32(resultView, runStart + 5, (count + 1) * step, true);
                      }
                      last = handle; count++;
                    }
                  }
                }
                function write(v, depth, nodePosition, scope) {
                  if (depth > resultDepthLimit || ++values > resultValueLimit) fail('value limit');
                  if (v === null) { u8(resultNull); return; }
                  switch (typeof v) {
                    case 'undefined': u8(resultUndefined); return;
                    case 'boolean': u8(v ? resultTrue : resultFalse); return;
                    case 'number':
                      if (isInteger(v) && v >= -2147483648 && v <= 2147483647 && !sameValue(v, -0)) {
                        u8(resultI32); i32(v);
                      } else { u8(resultF64); f64(v); }
                      return;
                    case 'string': u8(resultString); str(v); return;
                    case 'bigint':
                      if (v < -resultBigLimit || v >= resultBigLimit) fail('BigInt size');
                      u8(resultBig); str(bigString(v)); return;
                    case 'object': break;
                    default: fail('unsupported value type ' + typeof v);
                  }
                  if (weakHas(active, v)) fail('cyclic graph');
                  weakAdd(active, v);
                  try {
                    if (isArray(v)) {
                      writeArray(v, depth, nodePosition, scope);
                    } else {
                      const proto = getPrototype(v);
                      if (proto !== null && proto !== objectProto) fail('expected plain record');
                      const keys = objectKeys(v), n = keys.length;
                      if (n > resultValueLimit - values) fail('record size');
                      if (nodePosition) {
                        if (n > resultLimit - p - 9) fail('node slot count');
                        // Read an enumerable authored key once, before other slots. The same value
                        // is serialized below, including for accessors (never read it twice).
                        let rawKey;
                        for (let i = 0; i < n; i++) if (keys[i] === 'key') { rawKey = v.key; break; }
                        const start = p, definitionsBefore = definitionOps;
                        const handle = nodeHandle(scope, rawKey), template = nodeShape(keys, handle);
                        for (let i = 0; i < n; i++) {
                          const key = keys[i];
                          if (key === 'children') write(v[key], depth + 1, true, newNodeScope(handle === 0 ? -1 : handle));
                          else writeSlot(key === 'key' ? rawKey : v[key], depth + 1, handle, template, i);
                        }
                        retainSubtree(handle, start, definitionsBefore);
                      } else {
                        if (n > floor((resultLimit - p - 5) / 5)) fail('record size');
                        u8(resultRecord); u32(n);
                        for (let i = 0; i < n; i++) { const key = keys[i]; str(key); write(v[key], depth + 1, false); }
                      }
                    }
                  } finally { weakDelete(active, v); }
                }
                ensure(resultHeader);
                const rootScope = newNodeScope(0);
                if (tracked) { write(result.tree, 0, true, rootScope); write(result.dependencies, 0, false); }
                else write(result, 0, true, rootScope);
                // Publish only after the entire value graph was encoded successfully.
                setU32(resultView, 0, %d, true); setU16(resultView, 4, %d, true);
                setU16(resultView, 6, %d, true); setU32(resultView, 8, p, true);
                setU32(resultView, 12, tracked ? 2 : 1, true);
                setI64(resultView, 16, generation, true); setI64(resultView, 24, instance, true);
                setI64(resultView, 32, base, true); setI64(resultView, 40, revision, true);
                setU32(resultView, 48, resultHeader, true); setU32(resultView, 52, p - resultHeader, true);
                setI64(resultView, 56, 0n, true);
                state.slots = next; state.staging = old; resetSlots(old);
                state.subtrees = nextSubtrees; state.stagingSubtrees = oldSubtrees; resetSubtrees(oldSubtrees);
                state.handles = nextHandles; state.highHandle = highHandle;
                state.revision = revision;
                return resultBuffer;
              } catch (failure) {
                // No partially written descriptor may be referenced in a later result.
                // The next result declares base=0; Java replaces only this instance's dictionary.
                resetResultTemplates(state);
                throw failure;
              } finally { resultBusy = false; }
            }
            """, String.join("','", FIELD_NAMES), HEADER_BYTES, MAX_BYTES, MAX_VALUES, MAX_DEPTH, MAX_BIGINT_BITS,
            NULL, UNDEFINED, FALSE, TRUE, I32, F64, STRING, ARRAY, RECORD, BIGINT,
            DEFINE_NODE, INSTANTIATE_NODE, REUSE_SLOT, REUSE_SUBTREE, REUSE_CHILD_RUN, TEMPLATE_BUDGET, MAX_TEMPLATES,
            SUBTREE_BUDGET, MAX_SUBTREE_BYTES,
            SLOT_BUDGET, MAX_CACHED_SLOT_BYTES, SLOT_HEADER, MAX_NODE_HANDLES, NODE_HANDLE_BUDGET, HANDLE_COST, MAX_SLOT_INDEX,
            MAGIC, VERSION, RESULT_SCHEMA);
}
