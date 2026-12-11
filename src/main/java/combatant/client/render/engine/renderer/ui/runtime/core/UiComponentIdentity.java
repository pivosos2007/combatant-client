/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.runtime.OwnerScope;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.function.Function;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/** Owner-thread component instance retained independently of its native root.
 * State and resource registration are available only after reconciliation commits.
 */
public final class UiComponentIdentity {
    private static final String PREFIX = "@component:";
    private static final AtomicLong NEXT_ID = new AtomicLong(1L);

    private static final int MAX_STATE_CELLS = 256;
    private enum Phase { PROVISIONAL, MOUNTED, RETIRED }

    private final long instanceId;
    private final String componentType;
    private final String localKey;
    private final Thread thread = Thread.currentThread();
    private volatile Phase phase = Phase.PROVISIONAL;
    private OwnerScope owner;
    private IdentityHashMap<StateKey<?>, Cell> cells;
    private long revision;
    private UiEnvironment environmentOverrides = UiEnvironment.EMPTY;
    private UiEnvironment environment = UiEnvironment.EMPTY;
    private int environmentReads;
    private long environmentRevision;

    /** Reads the environment of this logical component, before any inner component overrides. */
    public <T> T environment(UiEnvironment.Key<T> key) {
        requireMounted();
        T value = environment.get(key);
        environmentReads |= key.bit();
        return value;
    }

    public long environmentRevision() { requireMounted(); return environmentRevision; }

    boolean setEnvironmentOverrides(UiEnvironment overrides) {
        requireMounted();
        if (environmentOverrides.equals(overrides)) return false;
        environmentOverrides = overrides;
        return true;
    }

    UiEnvironment effectiveEnvironment() { return environment; }

    int refreshEnvironment(UiEnvironment inherited) {
        UiEnvironment next = inherited.overlay(environmentOverrides);
        int changed = environment.changedKeys(next);
        environment = next;
        if (changed == 0) return 0;
        environmentRevision++;
        return UiEnvironment.effects(changed & environmentReads);
    }


    private UiComponentIdentity(long instanceId, String componentType, String localKey) {
        this.instanceId = instanceId;
        this.componentType = componentType;
        this.localKey = localKey;
    }

    public long instanceId() { return instanceId; }
    public String componentType() { return componentType; }
    public String localKey() { return localKey; }
    public boolean isMounted() { return phase == Phase.MOUNTED; }

    /** Owner-thread input admission also honors an explicitly closed or quarantined scope. */
    public boolean acceptsInput() {
        return isMounted() && (owner == null || owner.isActive());
    }

    /** Borrowed scope: only reconciliation owns its disposal. */
    public OwnerScope owner() {
        requireMounted();
        if (owner == null) {
            owner = new OwnerScope(UiComponentIdentity.class, OwnerScope.Lifetime.DOCUMENT, this::isMounted);
        }
        return owner;
    }

    public long revision() { requireMounted(); return revision; }

    /** State keys are stable declaration identities, shared by compatible component instances. */
    @SuppressWarnings("unchecked")
    public <C extends Cell> C state(StateKey<C> key) {
        requireMounted();
        Objects.requireNonNull(key);
        if (cells == null) cells = new IdentityHashMap<>();
        Cell existing = cells.get(key);
        if (existing != null) return (C) existing;
        if (cells.size() >= MAX_STATE_CELLS) throw new IllegalStateException("UI component state capacity exhausted");
        C created = key.factory.apply(this);
        cells.put(key, created);
        return created;
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("UI component owner thread required");
    }

    private void requireMounted() {
        checkThread();
        if (!isMounted() || (owner != null && owner.isClosed())) {
            throw new IllegalStateException("UI component is not mounted: " + instanceId);
        }
    }

    /** Reconciliation-only: publish a newly committed instance. */
    void mount() {
        checkThread();
        if (phase != Phase.PROVISIONAL) throw new IllegalStateException("Invalid UI component mount");
        phase = Phase.MOUNTED;
    }

    /** Reconciliation-only: invalidate before any user cleanup callback is invoked. */
    void markRetired() {
        checkThread();
        phase = Phase.RETIRED;
    }

    /** Reconciliation-only: release retired state and scope once, on the owner thread. */
    void disposeRetired() {
        checkThread();
        if (phase != Phase.RETIRED) throw new IllegalStateException("UI component is not retired");
        if (cells != null) {
            for (Cell cell : cells.values()) cell.discard();
            cells.clear();
            cells = null;
        }
        environmentOverrides = environment = UiEnvironment.EMPTY;
        environmentReads = 0;
        OwnerScope retired = owner;
        owner = null;
        if (retired != null) retired.close();
    }

    public static final class StateKey<C extends Cell> {
        private final Function<UiComponentIdentity, C> factory;
        private StateKey(Function<UiComponentIdentity, C> factory) { this.factory = factory; }
    }

    public static StateKey<LongCell> longState(long initial) {
        return new StateKey<>(instance -> new LongCell(instance, initial));
    }

    public static StateKey<DoubleCell> doubleState(double initial) {
        return new StateKey<>(instance -> new DoubleCell(instance, initial));
    }

    public static StateKey<BooleanCell> booleanState(boolean initial) {
        return new StateKey<>(instance -> new BooleanCell(instance, initial));
    }

    /** The default must be immutable; values are owner-local and never exported to V8. */
    public static <T> StateKey<ReferenceCell<T>> referenceState(Class<T> type, T initial) {
        Objects.requireNonNull(type).cast(initial);
        return new StateKey<>(instance -> new ReferenceCell<>(instance, type, initial));
    }

    public abstract static class Cell {
        private final UiComponentIdentity instance;
        private Cell(UiComponentIdentity instance) { this.instance = instance; }
        final void requireMounted() { instance.requireMounted(); }
        final void changed() { instance.revision++; }
        void discard() { }
    }

    public static final class LongCell extends Cell {
        private long value;
        private LongCell(UiComponentIdentity instance, long value) { super(instance); this.value = value; }
        public long get() { requireMounted(); return value; }
        public boolean set(long next) {
            requireMounted();
            if (value == next) return false;
            value = next;
            changed();
            return true;
        }
    }

    public static final class DoubleCell extends Cell {
        private double value;
        private DoubleCell(UiComponentIdentity instance, double value) { super(instance); this.value = value; }
        public double get() { requireMounted(); return value; }
        public boolean set(double next) {
            requireMounted();
            if (Double.doubleToRawLongBits(value) == Double.doubleToRawLongBits(next)) return false;
            value = next;
            changed();
            return true;
        }
    }

    public static final class BooleanCell extends Cell {
        private boolean value;
        private BooleanCell(UiComponentIdentity instance, boolean value) { super(instance); this.value = value; }
        public boolean get() { requireMounted(); return value; }
        public boolean set(boolean next) {
            requireMounted();
            if (value == next) return false;
            value = next;
            changed();
            return true;
        }
    }

    public static final class ReferenceCell<T> extends Cell {
        private final Class<T> type;
        private T value;
        private ReferenceCell(UiComponentIdentity instance, Class<T> type, T value) {
            super(instance);
            this.type = type;
            this.value = value;
        }
        public T get() { requireMounted(); return value; }
        /** Reference identity comparison; mutate immutable values by replacement. */
        public boolean set(T next) {
            requireMounted();
            type.cast(next);
            if (value == next) return false;
            value = next;
            changed();
            return true;
        }
        @Override void discard() { value = null; }
    }

    /** Returns the compatible, shared prefix of two chains, without allocating a set. */
    public static int sharedPrefix(List<UiComponentIdentity> previous, List<UiComponentIdentity> next) {
        int count = 0;
        int limit = Math.min(previous.size(), next.size());
        while (count < limit && previous.get(count) == next.get(count)) count++;
        return count;
    }

    public static boolean isSemanticKey(String key) { return key.startsWith(PREFIX); }

    /** Returns the first semantic segment, or the unchanged native key. Validates the entire chain. */
    public static String siblingKey(String key) {
        if (!isSemanticKey(key)) return key;
        int firstEnd = segmentEnd(key, 0);
        int end = firstEnd;
        while (end < key.length()) end = segmentEnd(key, end);
        return firstEnd == key.length() ? key : key.substring(0, firstEnd);
    }

    static List<UiComponentIdentity> reconcile(String key, List<UiComponentIdentity> previous) {
        if (!isSemanticKey(key)) return List.of();
        ArrayList<UiComponentIdentity> next = new ArrayList<>();
        boolean compatible = true;
        int offset = 0;
        while (offset < key.length()) {
            int typeStart = offset + PREFIX.length();
            if (!key.startsWith(PREFIX, offset)) throw invalid();
            int typeEnd = fieldEnd(key, typeStart, true);
            int end = fieldEnd(key, typeEnd, false);
            String type = field(key, typeStart, typeEnd);
            String local = field(key, typeEnd, end);
            int index = next.size();
            UiComponentIdentity old = index < previous.size() ? previous.get(index) : null;
            compatible = compatible && old != null && old.isMounted() && old.componentType.equals(type) && old.localKey.equals(local);
            next.add(compatible ? old : new UiComponentIdentity(NEXT_ID.getAndIncrement(), type, local));
            offset = end;
        }
        return List.copyOf(next);
    }

    private static int segmentEnd(String key, int offset) {
        if (!key.startsWith(PREFIX, offset)) throw invalid();
        return fieldEnd(key, fieldEnd(key, offset + PREFIX.length(), true), false);
    }

    /** Both lengths count UTF-16 code units, matching the authoring encoder. */
    private static int fieldEnd(String key, int start, boolean type) {
        int cursor = start, length = 0;
        while (cursor < key.length()) {
            int digit = key.charAt(cursor) - '0';
            if (digit < 0 || digit > 9) break;
            if (length > (Integer.MAX_VALUE - digit) / 10) throw invalid();
            length = length * 10 + digit;
            cursor++;
        }
        if (cursor == start || cursor >= key.length() || key.charAt(cursor) != ':'
                || (cursor - start > 1 && key.charAt(start) == '0')
                || (type && length == 0) || length >= key.length() - cursor - 1) throw invalid();
        int delimiter = cursor + 1 + length;
        if (key.charAt(delimiter) != ':') throw invalid();
        if (type) {
            int i = cursor + 1;
            while (i < delimiter && authoringWhitespace(key.charAt(i))) i++;
            if (i == delimiter) throw invalid();
        }
        return delimiter + 1;
    }

    private static boolean authoringWhitespace(char c) {
        return c == 0x0009 || c == 0x000A || c == 0x000B || c == 0x000C || c == 0x000D
                || c == 0x0020 || c == 0x00A0 || c == 0x1680 || (c >= 0x2000 && c <= 0x200A)
                || c == 0x2028 || c == 0x2029 || c == 0x202F || c == 0x205F || c == 0x3000 || c == 0xFEFF;
    }

    private static String field(String key, int start, int end) {
        return key.substring(key.indexOf(':', start) + 1, end - 1);
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Malformed reserved UI component key");
    }
}
