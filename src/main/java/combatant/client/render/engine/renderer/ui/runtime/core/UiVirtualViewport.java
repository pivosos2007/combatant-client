/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiSizingPolicy;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.text.TextRenderer;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;

import java.util.Arrays;
import java.util.BitSet;
import java.util.Objects;
import java.util.List;

/**
 * Owner-thread extent index for a single virtual collection axis. Item extents exclude
 * the inter-item gap. Keys are stable, parent-local identities, not row indices.
 * Scroll offsets remain owned by the associated {@link UiState}.
 */
public final class UiVirtualViewport {
    public static final int MAX_ITEMS = 1 << 20;
    public static final int MAX_WINDOW_ITEMS = 8192;
    public static final double MAX_CONTENT_EXTENT = 1 << 24;
    public static final float MIN_ITEM_EXTENT = 1.0f / 1024.0f;

    public enum Alignment { START, CENTER, END, NEAREST }
    public enum Navigation { FIRST, PREVIOUS, NEXT, LAST }
    public enum SelectionResult { APPLIED, UNCHANGED, STALE, UNKNOWN_KEY, DISABLED }

    /** Detached, exact owner-side receipt for optional ephemeral single selection.
     * It carries no node, viewport, index or persisted model authority. */
    public static final class Selection {
        private final long generation, revision;
        private final String key;

        private Selection(long generation, long revision, String key) {
            this.generation = generation;
            this.revision = revision;
            this.key = key;
        }

        public long generation() { return generation; }
        public long revision() { return revision; }
        public String key() { return key; }
    }

    /** A direct child in a row-local path. An empty key is allowed only when unambiguous. */
    public record FocusSegment(String key, UiNodeType type) {
        public FocusSegment {
            Objects.requireNonNull(key, "focus key");
            Objects.requireNonNull(type, "focus type");
        }
    }

    /**
     * Detached row-relative focus identity, independent of the current materialization.
     * Each segment resolves exactly one sibling key and native type; never use child ordinals,
     * arbitrary descendant search, action IDs or a live UiNode as a deferred target.
     */
    public record FocusTarget(List<FocusSegment> path) {
        static final int MAX_DEPTH = 32;
        public static final FocusTarget ROW_ROOT = new FocusTarget(List.of());

        public FocusTarget {
            Objects.requireNonNull(path, "focus path");
            if (path.size() > MAX_DEPTH) throw new IllegalArgumentException("Virtual focus path too deep");
            path = List.copyOf(path);
        }

        UiNode resolve(UiNode row) {
            UiNode current = row;
            for (var segment : path) {
                if (current == null) return null;
                UiNode match = null;
                for (var child : current.children()) {
                    if (!segment.key().equals(child.key())) continue;
                    if (match != null || child.parent() != current || child.type() != segment.type()) return null;
                    match = child;
                }
                current = match;
            }
            return current;
        }
    }

    private static final Index EMPTY = new Index(new String[0], new float[0], 0.0f, null);
    private UiState owner;
    private final boolean horizontal;
    private Index index = EMPTY;
    private long generation, generationSerial;
    private Candidate pending;
    private long geometryRevision;
    private boolean windowLayout;
    private Window requestedWindow;
    private String selectedKey;
    private long selectionRevision;
    private Selection selectionSnapshot;
    private FocusTarget keyboardTarget;
    private boolean naturalMeasurement;
    private boolean measurementContextKnown;
    private float measurementCross;
    private long measurementFontGeneration, measurementEnvironmentRevision;
    private TextRenderer measurementRenderer;

    UiVirtualViewport(UiState owner, boolean horizontal) {
        this.owner = owner;
        this.horizontal = horizontal;
    }

    public boolean horizontal() { return horizontal; }
    public long generation() { return generation; }
    public long geometryRevision() { return geometryRevision; }
    public boolean windowLayout() { return windowLayout; }

    /** Runtime-owned opt-in, scoped to this exact viewport lifetime. Null disables navigation. */
    FocusTarget keyboardTarget() { return keyboardTarget; }
    void setKeyboardTarget(FocusTarget target) {
        requireOwner();
        keyboardTarget = target;
    }
    public int size() { return index.keys.length; }
    public String keyAt(int item) { return index.keys[Objects.checkIndex(item, size())]; }
    public int indexOf(String key) { return index.positions.getInt(key); }

    /** Availability in the committed source, independent of geometry or mounted row roots. */
    public boolean itemEnabled(String key) {
        if (owner == null || key == null) return false;
        int item = indexOf(key);
        return item >= 0 && index.enabled(item);
    }
    public float extentAt(int item) { return index.extents[Objects.checkIndex(item, size())]; }
    public boolean measuredAt(int item) { return index.isMeasured(Objects.checkIndex(item, size())); }
    public double startOf(int item) {
        if (item < 0 || item > size()) throw new IndexOutOfBoundsException(item);
        return index.startOf(item);
    }
    public double contentExtent() { return index.total(); }

    /** Owner-turn read. No snapshot allocation until a consumer opts into this state. */
    public Selection selection() {
        requireOwner();
        if (generation == 0) throw new IllegalStateException("Virtual collection snapshot not published");
        if (selectionSnapshot == null) selectionSnapshot = new Selection(generation, selectionRevision, selectedKey);
        return selectionSnapshot;
    }

    /**
     * Explicit local UI selection, not a model commit. Null clears the selection.
     * A pending source replacement, foreign receipt or superseded receipt cannot mutate it.
     * Use the full committed item-root key, not a window ordinal or decoded option ID.
     */
    public SelectionResult select(Selection expected, String key) {
        if (!currentSelection(expected)) return SelectionResult.STALE;
        if (key != null && indexOf(key) < 0) return SelectionResult.UNKNOWN_KEY;
        if (Objects.equals(selectedKey, key)) return SelectionResult.UNCHANGED;
        if (key != null && !itemEnabled(key)) return SelectionResult.DISABLED;
        selectedKey = key;
        selectionRevision++;
        selectionSnapshot = null;
        return SelectionResult.APPLIED;
    }

    /**
     * Resolve a navigation candidate against the entire committed order, without scrolling,
     * selecting or focusing. Skip disabled source items, including unmaterialized rows.
     * Null means stale receipt, unknown cursor or no eligible candidate. The owner
     * supplies the cursor independently of selection and still checks live input admission.
     * Previous/next do not wrap; at an edge an enabled cursor is retained.
     */
    public String navigationKey(Selection expected, String cursor, Navigation direction) {
        Objects.requireNonNull(direction, "navigation");
        if (!currentSelection(expected) || size() == 0) return null;
        int from = cursor == null ? -1 : indexOf(cursor);
        if (cursor != null && from < 0) return null;
        int target = switch (direction) {
            case FIRST -> index.nextEnabled(0);
            case LAST -> index.previousEnabled(size() - 1);
            case PREVIOUS -> index.previousEnabled(from < 0 ? size() - 1 : from - 1);
            case NEXT -> index.nextEnabled(from + 1);
        };
        if (target < 0 && from >= 0 && index.enabled(from)
                && (direction == Navigation.PREVIOUS || direction == Navigation.NEXT)) target = from;
        return target < 0 ? null : keyAt(target);
    }

    private boolean currentSelection(Selection expected) {
        return owner != null && generation != 0 && pending == null
                && expected != null && expected == selectionSnapshot;
    }

    /** Only a committed index can change membership. No fallback to a neighboring item. */
    private void selectionIndexPublished() {
        if (selectedKey != null && indexOf(selectedKey) < 0) {
            selectedKey = null;
            selectionRevision++;
        }
        // Invalidate even when the key survives: ordering/source generation may have changed.
        selectionSnapshot = null;
    }

    /** Fixed slots are the default. Natural mode uses intrinsic main-axis sizes of materialized roots. */
    public boolean naturalMeasurement() { return naturalMeasurement; }

    /** Natural roots fill their cross slot at any viewport size; nested content may size freely. */
    public boolean acceptsNaturalItemStyle(UiStyle style) {
        if (!naturalMeasurement) return true;
        if (style.aspectRatio() != 0.0f) return false;
        var relative = style.relativeSizing();
        if (horizontal) {
            return style.height() == null && style.minHeight() == null && style.maxHeight() == null
                    && style.heightPolicy() != UiSizingPolicy.FIT
                    && (Float.isNaN(relative.height()) || relative.height() == 1.0f)
                    && Float.isNaN(relative.minHeight()) && Float.isNaN(relative.maxHeight());
        }
        return style.width() == null && style.minWidth() == null && style.maxWidth() == null
                && style.widthPolicy() != UiSizingPolicy.FIT
                && (Float.isNaN(relative.width()) || relative.width() == 1.0f)
                && Float.isNaN(relative.minWidth()) && Float.isNaN(relative.maxWidth());
    }

    public void setNaturalMeasurement(boolean enabled) {
        UiState state = requireOwner();
        if (naturalMeasurement == enabled) return;
        naturalMeasurement = enabled;
        measurementContextKnown = false;
        measurementRenderer = null;
        if (size() != 0) index.invalidateMeasurements();
        state.virtualGeometryChanged();
    }

    /**
     * Layout-owner-only context, sampled at the actual finite cross-axis allocation.
     * Off-window sizes remain estimates; validity is invalidated in O(1), without
     * rebuilding the extent tree or changing the collection generation.
     */
    public boolean beginMeasurementContext(float cross, long fontGeneration, long environmentRevision,
                                           TextRenderer renderer) {
        requireOwner();
        validateViewport(cross);
        if (!naturalMeasurement) throw new IllegalStateException("Natural measurement is disabled");
        if (measurementContextKnown && measurementCross == cross && measurementFontGeneration == fontGeneration
                && measurementEnvironmentRevision == environmentRevision && measurementRenderer == renderer) return false;
        measurementContextKnown = true;
        measurementCross = cross;
        measurementFontGeneration = fontGeneration;
        measurementEnvironmentRevision = environmentRevision;
        measurementRenderer = renderer;
        if (size() != 0) index.invalidateMeasurements();
        return true;
    }

    /**
     * Publishes an ordered snapshot and corrects both current and target scroll offsets.
     * The caller owns the input arrays; neither is retained. A surviving leading item
     * keeps its local offset (including its following gap, if any). If removed, the
     * first surviving old successor, then predecessor, becomes the anchor at its start.
     * Set retainMeasurements only when the measurement context is still compatible.
     * A rejected snapshot leaves the index, revisions and scroll offsets unchanged.
     * Bootstrap or replace an inactive collection only; for a materialized window use
     * stageReplacement and UiRuntime.setVirtualTree so old roots never see new keys.
     *
     * @return generation required by subsequent measurements
     */
    public long replace(String[] keys, float[] estimates, float gap, boolean retainMeasurements, float viewport) {
        return replace(keys, estimates, gap, retainMeasurements, viewport, null);
    }

    /** Disabled bits address this exact input order; null means all enabled. The mask is detached. */
    public long replace(String[] keys, float[] estimates, float gap, boolean retainMeasurements, float viewport,
                        BitSet disabled) {
        UiState state = requireOwner();
        if (windowLayout) throw new IllegalStateException("Use stageReplacement for an active virtual window");
        validateViewport(viewport);
        Index old = index;
        Index next = new Index(keys, estimates, gap, retainMeasurements ? old : null, disabled);
        boolean firstSnapshot = generation == 0;
        double current = firstSnapshot ? current(state) : old.clamp(current(state), viewport);
        double target = firstSnapshot ? target(state) : old.clamp(target(state), viewport);
        double nextCurrent = anchoredReplacement(old, next, current);
        double nextTarget = anchoredReplacement(old, next, target);
        boolean changed = firstSnapshot || Float.compare(old.gap, next.gap) != 0 || !Arrays.equals(old.keys, next.keys)
                || !Arrays.equals(old.extents, next.extents);
        index = next;
        generation = ++generationSerial;
        selectionIndexPublished();
        pending = null;
        requestedWindow = null;
        if (changed) geometryChanged(state);
        boolean preserve = !firstSnapshot && old.keys.length != 0
                && next.positions.getInt(old.keys[old.anchor(current)]) >= 0
                && next.positions.getInt(old.keys[old.anchor(target)]) >= 0;
        setAnchoredOffsets(state, next.clamp(nextCurrent, viewport), next.clamp(nextTarget, viewport), preserve);
        return generation;
    }

    /**
     * Stages an independent source snapshot without touching the committed index, rows,
     * scroll offsets or geometry. Replaces at most one pending candidate, only after
     * validating the new index. The returned generation identifies the source projection;
     * it is never reused even if a candidate is canceled. Owner thread only.
     */
    public long stageReplacement(String[] keys, float[] estimates, float gap, boolean retainMeasurements) {
        return stageReplacement(keys, estimates, gap, retainMeasurements, null);
    }

    /** Stages availability with the same immutable order as keys and extents. */
    public long stageReplacement(String[] keys, float[] estimates, float gap, boolean retainMeasurements,
                                 BitSet disabled) {
        requireOwner();
        if (!windowLayout || generation == 0) throw new IllegalStateException("Virtual window is not active");
        Index next = new Index(keys, estimates, gap, retainMeasurements ? index : null, disabled);
        Candidate replacement = new Candidate(index, next, ++generationSerial, geometryRevision);
        pending = replacement;
        requestedWindow = null;
        return replacement.generation;
    }

    /** The published source generation is unchanged while a replacement is pending. */
    public long pendingGeneration() { return pending == null ? 0L : pending.generation; }

    /** Retires only the specified candidate, never a later replacement or the committed index. */
    public boolean cancelReplacement(long expectedGeneration) {
        requireOwner();
        if (pending == null || pending.generation != expectedGeneration) return false;
        pending = null;
        requestedWindow = null;
        return true;
    }

    /** Worker rejection may retire only the most recently issued ticket of this candidate. */
    public boolean cancelReplacement(Window ticket) {
        requireOwner();
        return pending != null && pending.window == ticket && ticket != null && cancelReplacement(ticket.generation());
    }

    private static final class Candidate {
        final Index index;
        final long generation, baseGeometry;
        final int baseMeasurementEpoch;
        // Nonnegative = surviving key; complemented index = nearest fallback;
        // MIN_VALUE = no surviving key. Built once, not scanned on every scroll.
        final int[] anchors;
        Window window;

        Candidate(Index old, Index index, long generation, long baseGeometry) {
            this.index = index;
            this.generation = generation;
            this.baseGeometry = baseGeometry;
            this.baseMeasurementEpoch = old.measurementEpoch;
            anchors = new int[old.keys.length];
            int successor = Integer.MIN_VALUE;
            for (int i = anchors.length - 1; i >= 0; i--) {
                int item = index.positions.getInt(old.keys[i]);
                if (item >= 0) {
                    anchors[i] = item;
                    successor = ~item;
                } else anchors[i] = successor;
            }
            int predecessor = Integer.MIN_VALUE;
            for (int i = 0; i < anchors.length; i++) {
                int item = anchors[i];
                if (item >= 0) predecessor = ~item;
                else if (item == Integer.MIN_VALUE) anchors[i] = predecessor;
            }
        }
    }

    /**
     * Prepared synchronously after provisional reconciliation, before render-program
     * publication. Never crosses the owner/worker boundary or mutates the committed index.
     */
    static final class ReplacementCommit {
        private final UiVirtualViewport viewport;
        private final Candidate candidate;
        private final double current, target;
        private final boolean invalidateMeasurements, preserveScroll;

        private ReplacementCommit(UiVirtualViewport viewport, Candidate candidate, double current, double target,
                                  boolean invalidateMeasurements, boolean preserveScroll) {
            this.viewport = viewport;
            this.candidate = candidate;
            this.current = current;
            this.target = target;
            this.invalidateMeasurements = invalidateMeasurements;
            this.preserveScroll = preserveScroll;
        }

        /** Called once after all fallible transaction preparation, before lifecycle publication. */
        void publish() {
            UiState state = viewport.owner;
            if (invalidateMeasurements) candidate.index.invalidateMeasurements();
            viewport.index = candidate.index;
            viewport.generation = candidate.generation;
            viewport.selectionIndexPublished();
            viewport.requestedWindow = candidate.window;
            viewport.pending = null;
            viewport.geometryChanged(state);
            viewport.setAnchoredOffsets(state, current, target, preserveScroll);
        }
    }

    /** Validates the actual provisional row roots, not merely the authored worker response. */
    ReplacementCommit prepareWindowCommit(Window ticket, List<UiNode> children, float viewport, float overscan) {
        UiState state = requireOwner();
        if (!windowLayout || ticket == null || requestWindow(viewport, overscan) != ticket
                || children.size() != ticket.size()) throw new IllegalArgumentException("Stale virtual window");
        for (int i = 0; i < children.size(); i++) {
            UiNode child = children.get(i);
            UiStyle style = child.style();
            if (!ticket.keyAt(i).equals(child.key()) || style.absolute() || style.marginLeft() != 0.0f
                    || style.marginRight() != 0.0f || style.marginTop() != 0.0f || style.marginBottom() != 0.0f
                    || !acceptsNaturalItemStyle(style)) throw new IllegalArgumentException("Invalid virtual item root");
        }
        Candidate next = pending;
        if (next == null) return null;
        double correctedCurrent = replacementOffset(next, current(state), viewport);
        double correctedTarget = replacementOffset(next, target(state), viewport);
        boolean staleMeasurements = next.baseGeometry != geometryRevision || next.baseMeasurementEpoch != index.measurementEpoch;
        boolean preserveScroll = index.keys.length != 0
                && next.anchors[index.anchor(index.clamp(current(state), viewport))] >= 0
                && next.anchors[index.anchor(index.clamp(target(state), viewport))] >= 0;
        return new ReplacementCommit(this, next, correctedCurrent, correctedTarget, staleMeasurements, preserveScroll);
    }

    private double replacementOffset(Candidate candidate, double offset, float viewport) {
        Index next = candidate.index;
        offset = index.clamp(offset, viewport);
        if (index.keys.length == 0 || next.keys.length == 0) return next.clamp(offset, viewport);
        int anchor = index.anchor(offset);
        int mapped = candidate.anchors[anchor];
        double corrected = mapped == Integer.MIN_VALUE ? offset : mapped >= 0
                ? next.anchorOffset(mapped, offset - index.startOf(anchor)) : next.startOf(~mapped);
        return next.clamp(corrected, viewport);
    }

    /**
     * Updates a measured extent in O(log n), preserving the current and target anchors.
     * Returns false for a stale snapshot generation or missing key without changing state.
     * Measurements for the same generation may be applied in any order.
     */
    public boolean measure(long expectedGeneration, String key, float extent, float viewport) {
        UiState state = requireOwner();
        if (expectedGeneration != generation) return false;
        int item = indexOf(key);
        if (item < 0) return false;
        validateViewport(viewport);
        validateExtent(extent);
        if (Float.compare(index.extents[item], extent) == 0) {
            index.markMeasured(item);
            return true;
        }
        double current = index.clamp(current(state), viewport), target = index.clamp(target(state), viewport);
        int currentAnchor = index.anchor(current), targetAnchor = index.anchor(target);
        double currentLocal = current - index.startOf(currentAnchor);
        double targetLocal = target - index.startOf(targetAnchor);
        index.update(item, extent);
        geometryChanged(state);
        setAnchoredOffsets(state, index.clamp(index.anchorOffset(currentAnchor, currentLocal), viewport),
                index.clamp(index.anchorOffset(targetAnchor, targetLocal), viewport), true);
        return true;
    }

    /**
     * Owner-thread batch of strictly increasing item indices from the current generation.
     * Validates every extent and the exact projected tree total before any write. The
     * arrays are caller-owned scratch and never retained. Current and target anchors
     * are captured against the old tree and restored once against the final tree.
     * No partial commit when a later item is invalid or the content limit is exceeded.
     */
    public boolean measureBatch(long expectedGeneration, int[] items, float[] extents, int count, float viewport) {
        UiState state = requireOwner();
        if (expectedGeneration != generation) return false;
        validateViewport(viewport);
        Objects.requireNonNull(items);
        Objects.requireNonNull(extents);
        if (count < 0 || count > MAX_WINDOW_ITEMS || count > items.length || count > extents.length) {
            throw new IllegalArgumentException("Invalid virtual measurement batch size");
        }
        boolean changed = false;
        int previous = -1;
        for (int i = 0; i < count; i++) {
            int item = items[i];
            if (item <= previous || item >= size()) throw new IllegalArgumentException("Unordered or unknown virtual item");
            previous = item;
            validateExtent(extents[i]);
            changed |= Float.compare(index.extents[item], extents[i]) != 0;
        }
        if (!changed) {
            for (int i = 0; i < count; i++) index.markMeasured(items[i]);
            return true;
        }
        validateTotal(index.projectedTotal(1, 0, index.base, items, extents, 0, count));
        double current = index.clamp(current(state), viewport), target = index.clamp(target(state), viewport);
        int currentAnchor = index.anchor(current), targetAnchor = index.anchor(target);
        double currentLocal = current - index.startOf(currentAnchor);
        double targetLocal = target - index.startOf(targetAnchor);
        for (int i = 0; i < count; i++) index.updateValidated(items[i], extents[i]);
        geometryChanged(state);
        setAnchoredOffsets(state, index.clamp(index.anchorOffset(currentAnchor, currentLocal), viewport),
                index.clamp(index.anchorOffset(targetAnchor, targetLocal), viewport), true);
        return true;
    }

    /** Returns a packed half-open item range for the current scroll offset and logical-unit overscan. */
    public long visibleRange(float viewport, float overscan) {
        return rangeAt(current(requireOwner()), viewport, overscan);
    }

    /**
     * Items intersecting [offset-overscan, offset+viewport+overscan), clipped to content.
     * Offset is clamped to the scroll range. A window lying entirely in a gap is empty.
     * Zero viewport and zero overscan yield an empty range. No range object is allocated.
     */
    public long rangeAt(double offset, float viewport, float overscan) {
        requireOwner();
        return rangeAt(index, offset, viewport, overscan);
    }

    private static long rangeAt(Index index, double offset, float viewport, float overscan) {
        validateViewport(viewport);
        if (!Float.isFinite(overscan) || overscan < 0.0f) throw new IllegalArgumentException("Invalid virtual overscan");
        int count = index.keys.length;
        double total = index.total(), scroll = index.clamp(offset, viewport);
        double low = Math.max(0.0, scroll - overscan), high = Math.min(total, scroll + viewport + overscan);
        int first = index.blockAt(low);
        if (first < count && low >= index.startOf(first) + index.extents[first]) first++;
        if (high <= low || first == count) return packRange(first, first);
        int end = index.blockAt(high);
        if (end < count && index.startOf(end) < high) end++;
        return packRange(first, Math.max(first, end));
    }

    public static int first(long range) { return (int) (range >>> 32); }
    public static int end(long range) { return (int) range; }
    private static long packRange(int first, int end) { return ((long) first << 32) | (end & 0xffffffffL); }

    /**
     * Resolves a stable key without materializing its row. Immediate movement updates
     * current and target offsets; otherwise only the target changes. NEAREST leaves a
     * fully visible item (or one covering the entire viewport) in place.
     */
    public boolean scrollToKey(String key, Alignment alignment, float viewport, boolean immediate) {
        UiState state = requireOwner();
        validateViewport(viewport);
        Objects.requireNonNull(alignment);
        int item = indexOf(key);
        if (item < 0) return false;
        double offset = index.clamp(immediate ? current(state) : target(state), viewport);
        double start = index.startOf(item), end = start + index.extents[item];
        double desired = switch (alignment) {
            case START -> start;
            case CENTER -> (start + end - viewport) * 0.5;
            case END -> end - viewport;
            case NEAREST -> {
                if (start < offset && end > offset + viewport) yield offset;
                if (start < offset) yield index.extents[item] > viewport ? end - viewport : start;
                if (end > offset + viewport) yield index.extents[item] > viewport ? start : end - viewport;
                yield offset;
            }
        };
        double next = index.clamp(desired, viewport);
        if (immediate) setOffsets(state, next, next);
        else setTarget(state, (float) next);
        return true;
    }

    /**
     * Immutable request for the actual materialized item roots, safe to hand to a worker.
     * The owner checks request identity, not merely generation or range: a later request
     * for the same indices must not accept an older response. No live node/index is retained.
     */
    public static final class Window {
        private final long generation;
        private final int first;
        private final String[] keys;

        private Window(long generation, int first, String[] keys) {
            this.generation = generation;
            this.first = first;
            this.keys = keys;
        }

        public long generation() { return generation; }
        public int first() { return first; }
        public int end() { return first + keys.length; }
        public int size() { return keys.length; }
        public String keyAt(int item) { return keys[Objects.checkIndex(item, keys.length)]; }

        /** The response contains one direct item root per requested key, in order. */
        public boolean matches(List<UiNodeSpec> children) {
            if (children == null || children.size() != keys.length) return false;
            for (int i = 0; i < keys.length; i++) {
                UiNodeSpec child = children.get(i);
                if (child == null || !keys[i].equals(child.key())) return false;
            }
            return true;
        }
    }

    /**
     * Enables indexed layout and samples the desired window on the owner thread.
     * Repeated samples with identical generation/range reuse the immutable request.
     * Overscan is reduced before reaching the hard item cap; visible rows are never
     * silently omitted. An oversized visible region is an explicit admission failure.
     */
    public Window requestWindow(float viewport, float overscan) {
        UiState state = requireOwner();
        if (generation == 0) throw new IllegalStateException("Virtual collection snapshot not published");
        validateViewport(viewport);
        Candidate candidate = pending;
        Index sampled = candidate == null ? index : candidate.index;
        double scroll = candidate == null ? current(state) : (float) replacementOffset(candidate, current(state), viewport);
        long visible = rangeAt(sampled, scroll, viewport, 0.0f);
        long expanded = rangeAt(sampled, scroll, viewport, overscan);
        int visibleFirst = first(visible), visibleEnd = end(visible);
        int from = first(expanded), to = end(expanded);
        int visibleCount = visibleEnd - visibleFirst;
        if (visibleCount > MAX_WINDOW_ITEMS) throw new IllegalStateException("Virtual visible window exceeds item limit");
        if (to - from > MAX_WINDOW_ITEMS) {
            int budget = MAX_WINDOW_ITEMS - visibleCount;
            int before = Math.min(visibleFirst - from, budget / 2);
            int after = Math.min(to - visibleEnd, budget - before);
            before = Math.min(visibleFirst - from, budget - after);
            from = visibleFirst - before;
            to = visibleEnd + after;
        }
        Window current = candidate == null ? requestedWindow : candidate.window;
        if (current != null && current.first() == from && current.end() == to) return current;
        Window next = new Window(candidate == null ? generation : candidate.generation, from,
                Arrays.copyOfRange(sampled.keys, from, to));
        if (candidate == null) requestedWindow = next;
        else candidate.window = next;
        if (!windowLayout) {
            windowLayout = true;
            state.virtualGeometryChanged();
        }
        return next;
    }

    /**
     * Re-samples before accepting a response, so scroll/resize/measurement changes
     * since the last dispatch cannot publish an obsolete window. The caller must also
     * verify live collection ownership and commit via the ordinary tree transaction.
     */
    public boolean acceptsWindow(Window response, List<UiNodeSpec> children, float viewport, float overscan) {
        if (owner == null || response == null || response.generation != (pending == null ? generation : pending.generation)) return false;
        return requestWindow(viewport, overscan) == response && response.matches(children);
    }

    void release() {
        keyboardTarget = null;
        selectedKey = null;
        selectionSnapshot = null;
        pending = null;
        requestedWindow = null;
        windowLayout = false;
        naturalMeasurement = false;
        measurementContextKnown = false;
        measurementRenderer = null;
        owner = null;
        index = EMPTY;
    }

    private UiState requireOwner() {
        if (owner == null) throw new IllegalStateException("Virtual viewport released");
        return owner;
    }

    private void geometryChanged(UiState state) {
        geometryRevision++;
        state.virtualGeometryChanged();
    }

    private float current(UiState state) { return horizontal ? state.scrollX() : state.scrollY(); }
    private float target(UiState state) { return horizontal ? state.targetScrollX() : state.targetScrollY(); }
    private void setTarget(UiState state, float target) {
        if (horizontal) state.setTargetScroll(target, state.targetScrollY());
        else state.setTargetScroll(state.targetScrollX(), target);
    }
    private void setAnchoredOffsets(UiState state, double current, double target, boolean preserveScroll) {
        if (preserveScroll) state.rebaseVirtualScroll(horizontal, (float) current, (float) target);
        else setOffsets(state, current, target);
    }
    private void setOffsets(UiState state, double current, double target) {
        if (horizontal) state.setCurrentScroll((float) current, state.scrollY());
        else state.setCurrentScroll(state.scrollX(), (float) current);
        setTarget(state, (float) target);
    }

    private static double anchoredReplacement(Index old, Index next, double offset) {
        if (old.keys.length == 0 || next.keys.length == 0) return offset;
        int anchor = old.anchor(offset);
        int found = next.positions.getInt(old.keys[anchor]);
        if (found >= 0) return next.anchorOffset(found, offset - old.startOf(anchor));
        for (int i = anchor + 1; i < old.keys.length; i++) {
            found = next.positions.getInt(old.keys[i]);
            if (found >= 0) return next.startOf(found);
        }
        for (int i = anchor - 1; i >= 0; i--) {
            found = next.positions.getInt(old.keys[i]);
            if (found >= 0) return next.startOf(found);
        }
        return offset;
    }

    private static void validateViewport(float viewport) {
        if (!Float.isFinite(viewport) || viewport < 0.0f) throw new IllegalArgumentException("Invalid virtual viewport");
    }
    private static void validateExtent(float extent) {
        if (!Float.isFinite(extent) || extent < MIN_ITEM_EXTENT || extent > MAX_CONTENT_EXTENT) {
            throw new IllegalArgumentException("Invalid virtual item extent");
        }
    }
    private static void validateTotal(double total) {
        if (!(total >= 0.0 && total <= MAX_CONTENT_EXTENT)) throw new IllegalArgumentException("Virtual content extent limit exceeded");
    }

    private static final class Index {
        private final String[] keys;
        private final Object2IntOpenHashMap<String> positions;
        private final float[] extents;
        private final BitSet disabled;
        private final int[] measurementStamps;
        private int measurementEpoch = 1;
        private final double[] tree;
        private final int base;
        private final float gap;

        private Index(String[] keys, float[] estimates, float gap, Index old) {
            this(keys, estimates, gap, old, null);
        }

        private Index(String[] keys, float[] estimates, float gap, Index old, BitSet disabled) {
            Objects.requireNonNull(keys);
            Objects.requireNonNull(estimates);
            if (keys.length != estimates.length || keys.length > MAX_ITEMS || !Float.isFinite(gap)
                    || gap < 0.0f || gap > MAX_CONTENT_EXTENT) throw new IllegalArgumentException("Invalid virtual snapshot");
            this.gap = gap == 0.0f ? 0.0f : gap;
            if (disabled != null && disabled.length() > keys.length) {
                throw new IllegalArgumentException("Disabled virtual item outside index");
            }
            this.disabled = disabled == null || disabled.isEmpty() ? null : (BitSet) disabled.clone();
            this.keys = keys.clone();
            this.extents = estimates.clone();
            this.measurementStamps = new int[keys.length];
            this.positions = new Object2IntOpenHashMap<>(keys.length);
            positions.defaultReturnValue(-1);
            int capacity = 1;
            while (capacity < keys.length) capacity <<= 1;
            this.base = capacity;
            this.tree = new double[base << 1];
            for (int i = 0; i < this.keys.length; i++) {
                String key = this.keys[i];
                if (key == null || key.isBlank() || positions.putIfAbsent(key, i) != -1) {
                    throw new IllegalArgumentException("Invalid or duplicate virtual item key");
                }
                validateExtent(extents[i]);
                int previous = old == null ? -1 : old.positions.getInt(key);
                if (previous >= 0 && old.isMeasured(previous)) {
                    extents[i] = old.extents[previous];
                    markMeasured(i);
                }
                tree[base + i] = blockExtent(i, extents[i]);
            }
            for (int i = base - 1; i > 0; i--) tree[i] = tree[i << 1] + tree[(i << 1) | 1];
            validateTotal(total());
        }

        private boolean enabled(int item) { return disabled == null || !disabled.get(item); }

        private int nextEnabled(int from) {
            int item = disabled == null ? from : disabled.nextClearBit(from);
            return item < keys.length ? item : -1;
        }

        private int previousEnabled(int from) {
            if (from < 0) return -1;
            return disabled == null ? from : disabled.previousClearBit(from);
        }

        private double blockExtent(int item, float extent) {
            return (double) extent + (item + 1 < keys.length ? gap : 0.0f);
        }
        private double total() { return tree[1]; }
        private double clamp(double offset, float viewport) {
            return Double.isNaN(offset) ? 0.0 : Math.max(0.0, Math.min(Math.max(0.0, total() - viewport), offset));
        }
        private double startOf(int item) {
            if (item == keys.length) return total();
            double sum = 0.0;
            int slot = 1;
            for (int bit = base >>> 1; bit != 0; bit >>>= 1) {
                slot <<= 1;
                if ((item & bit) != 0) {
                    sum += tree[slot];
                    slot++;
                }
            }
            return sum;
        }
        private int blockAt(double offset) {
            if (offset >= total()) return keys.length;
            int slot = 1;
            double start = 0.0;
            while (slot < base) {
                slot <<= 1;
                double boundary = start + tree[slot];
                if (offset >= boundary) {
                    start = boundary;
                    slot++;
                }
            }
            return slot - base;
        }
        private int anchor(double offset) { return Math.min(keys.length - 1, blockAt(offset)); }
        private double anchorOffset(int item, double local) {
            return startOf(item) + Math.max(0.0, Math.min(tree[base + item], local));
        }

        private boolean isMeasured(int item) { return measurementStamps[item] == measurementEpoch; }
        private void markMeasured(int item) { measurementStamps[item] = measurementEpoch; }
        private void invalidateMeasurements() {
            if (++measurementEpoch == 0) {
                Arrays.fill(measurementStamps, 0);
                measurementEpoch = 1;
            }
        }

        /** Recompute only touched branches, in the same addition order as the live tree. */
        private double projectedTotal(int slot, int low, int high, int[] items, float[] values, int from, int to) {
            if (from == to) return tree[slot];
            if (high - low == 1) return blockExtent(low, values[from]);
            int middle = (low + high) >>> 1;
            int left = from, right = to;
            while (left < right) {
                int pivot = (left + right) >>> 1;
                if (items[pivot] < middle) left = pivot + 1;
                else right = pivot;
            }
            return projectedTotal(slot << 1, low, middle, items, values, from, left)
                    + projectedTotal((slot << 1) | 1, middle, high, items, values, left, to);
        }

        private void update(int item, float extent) {
            int slot = base + item;
            double leaf = blockExtent(item, extent), projected = leaf;
            for (int i = slot; i > 1; i >>>= 1) projected += tree[i ^ 1];
            validateTotal(projected);
            updateValidated(item, extent);
        }

        private void updateValidated(int item, float extent) {
            if (Float.compare(extents[item], extent) != 0) {
                int slot = base + item;
                tree[slot] = blockExtent(item, extent);
                while ((slot >>>= 1) > 0) tree[slot] = tree[slot << 1] + tree[(slot << 1) | 1];
                extents[item] = extent;
            }
            markMeasured(item);
        }
    }
}
