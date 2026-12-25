/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;
import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Ordered list of block/item ids where every entry may carry its own colour.
 * <p>
 * Entries without an explicit colour inherit the module's global colour ({@code fallback}), so the
 * global colour setting keeps working as the default and later changes to it still apply to them.
 * <p>
 * It is a regular {@link ItemIdSetValue}: consumers that only care about the ids keep reading
 * {@link #get()}. JSON shape is a list whose elements are either a plain id string (inherits the
 * default colour; this is also the legacy format of the plain id lists) or
 * {@code {"id": "minecraft:tnt", "color": "#FF8800"}}. An object keyed by id is accepted on load too.
 */
public final class ColorListValue extends ItemIdSetValue {

    private final ColorValue fallback;
    private Map<String, ColorValue> overrides = Map.of();
    private List<Entry> entrySnapshot;
    private List<ColorEntry> semanticEntries;
    private boolean semanticEntriesRead;
    private EditorSnapshot editorSnapshot;

    public ColorListValue(String name, Set<String> defaults, ColorValue fallback) {
        super(name, defaults);
        overrides = new LinkedHashMap();
        if (fallback == null) throw new IllegalArgumentException("fallback colour is required");
        this.fallback = fallback;
    }

    /** The module-level colour used by entries without an explicit colour. */
    public ColorValue fallback() {
        return fallback;
    }

    public boolean supportsAlpha() {
        return fallback.supportsAlpha();
    }

    public boolean hasOverride(String id) {
        String key = normalizeStatic(id);
        return key != null && overrides.containsKey(key);
    }

    /** Effective ARGB colour for the id: its own colour, or the default colour when it has none. */
    public int argbFor(String id) {
        ColorValue own = id == null ? null : overrides.get(id);
        if (own == null) {
            String key = normalizeStatic(id);
            if (key != null) own = overrides.get(key);
        }
        return (own != null ? own : fallback).getArgb();
    }

    /** Hex string of the colour the id is drawn with: its own colour, or the default colour when it has none. */
    public String hexFor(String id) {
        String key = normalizeStatic(id);
        ColorValue own = key == null ? null : overrides.get(key);
        return (own != null ? own : fallback).get();
    }

    public MutationResult setOverride(String id, String hex) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        String key = normalizeStatic(id);
        if (key == null || hex == null || !value.contains(key)) {
            return MutationResult.invalid(Reason.of("value.invalid", getName(), String.valueOf(id)));
        }
        ColorValue own = overrides.get(key);
        if (own == null) {
            overrides.put(key, newColor(hex));
            invalidateCaches();
            String incident = changed();
            return incident != null
                    ? MutationResult.failedAfterMutation(Reason.of("value.observer_failed", getName(), incident), incident)
                    : MutationResult.applied();
        }
        String before = own.get();
        own.set(hex);
        if (!Objects.equals(before, own.get())) {
            invalidateCaches();
            String incident = changed();
            return incident != null
                    ? MutationResult.failedAfterMutation(Reason.of("value.observer_failed", getName(), incident), incident)
                    : MutationResult.applied();
        }
        return MutationResult.unchanged();
    }

    public MutationResult clearOverride(String id) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        String key = normalizeStatic(id);
        if (key != null && overrides.remove(key) != null) {
            invalidateCaches();
            String incident = changed();
            return incident != null
                    ? MutationResult.failedAfterMutation(Reason.of("value.observer_failed", getName(), incident), incident)
                    : MutationResult.applied();
        }
        return MutationResult.unchanged();
    }

    /** Drops every explicit colour so all entries follow the default again. */
    public MutationResult clearOverrides() {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        if (!overrides.isEmpty()) {
            overrides.clear();
            invalidateCaches();
            String incident = changed();
            return incident != null
                    ? MutationResult.failedAfterMutation(Reason.of("value.observer_failed", getName(), incident), incident)
                    : MutationResult.applied();
        }
        return MutationResult.unchanged();
    }

    private ColorValue newColor(String hex) {
        return fallback.supportsAlpha()
                ? new RGBAColorValue(getName() + "_entry", hex)
                : new RGBColorValue(getName() + "_entry", hex);
    }

    @Override
    public MutationResult set(Set<String> v) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        LinkedHashSet<String> normalized = normalizeCopy(v);
        boolean overridesChanged = overrides.keySet().retainAll(normalized);
        if (!Objects.equals(get(), normalized)) {
            MutationResult result = super.set(normalized);
            invalidateCaches();
            return result;
        }
        if (overridesChanged) {
            invalidateCaches();
            String incident = changed();
            return incident != null
                    ? MutationResult.failedAfterMutation(Reason.of("value.observer_failed", getName(), incident), incident)
                    : MutationResult.applied();
        }
        return MutationResult.unchanged();
    }

    /** A null override inherits the independent fallback model. */
    public record Entry(String id, String override) { }

    /** Ordered, detached model snapshot; fallback changes have their own model revision. */
    public List<Entry> entries() {
        if (entrySnapshot != null) return entrySnapshot;
        List<Entry> result = new ArrayList<>(value.size());
        for (String id : value) {
            ColorValue own = overrides.get(id);
            result.add(new Entry(id, own == null ? null : own.get()));
        }
        return entrySnapshot = List.copyOf(result);
    }

    /** Null override inherits the independent fallback; explicit white is not inheritance. */
    public record ColorEntry(String id, ColorValue.Semantic override) { }

    public record EditorSnapshot(long revision, long fallbackRevision, ColorValue.Semantic fallback,
                                 boolean supportsAlpha, List<ColorEntry> entries) {
        public EditorSnapshot {
            Objects.requireNonNull(fallback);
            entries = List.copyOf(entries);
        }
    }

    /** Returns the existing revision-publishing fallback model, or null for unsupported implementations. */
    public ConfigValue<?> editorFallbackModel() {
        return fallback instanceof ConfigValue<?> model && ColorValue.supportsAtomicEdits(model) ? model : null;
    }

    /** Owner-thread snapshot. The fallback's independent revision changes even for an unchanged list.
     * Invalid legacy colors or sensitive/unknown models are unavailable to typed editors. */
    public EditorSnapshot editorSnapshot() {
        ConfigValue<?> base = editorFallbackModel();
        if (base == null || isSensitive() || base.isSensitive()) {
            editorSnapshot = null;
            return null;
        }
        long revision = revision(), fallbackRevision = base.revision();
        var cached = editorSnapshot;
        if (cached != null && cached.revision() == revision && cached.fallbackRevision() == fallbackRevision) return cached;
        boolean alpha = supportsAlpha();
        ColorValue.Semantic color = ColorValue.Semantic.parse(fallback.get(), alpha);
        if (color == null) return editorSnapshot = null;
        if (!semanticEntriesRead) {
            var next = new ArrayList<ColorEntry>(value.size());
            for (String id : value) {
                ColorValue own = overrides.get(id);
                ColorValue.Semantic override = own == null ? null : ColorValue.Semantic.parse(own.get(), alpha);
                if (own != null && override == null) {
                    semanticEntriesRead = true;
                    return editorSnapshot = null;
                }
                next.add(new ColorEntry(id, override));
            }
            semanticEntries = List.copyOf(next);
            semanticEntriesRead = true;
        }
        if (semanticEntries == null) return editorSnapshot = null;
        return editorSnapshot = new EditorSnapshot(revision, fallbackRevision, color, alpha, semanticEntries);
    }

    /** Normalizes the complete proposal before mutation. Null means invalid, including canonical ID collisions. */
    public List<ColorEntry> prepareColorEntries(List<ColorEntry> proposal) {
        if (proposal == null || editorFallbackModel() == null) return null;
        boolean alpha = supportsAlpha();
        var ids = new LinkedHashSet<String>();
        var next = new ArrayList<ColorEntry>(proposal.size());
        for (Object raw : proposal) {
            if (!(raw instanceof ColorEntry entry)) return null;
            String id = canonicalId(entry.id());
            if (id == null || !ids.add(id)) return null;
            ColorValue.Semantic color = entry.override();
            if (color != null && !alpha && (color.argb() >>> 24) != 255) return null;
            next.add(new ColorEntry(id, color));
        }
        return List.copyOf(next);
    }

    /** Replaces only the list, retaining the independently owned fallback. A semantically unchanged
     * explicit override keeps its stored literal, including legacy RGBA channel order. */
    public MutationResult replaceColorEntries(List<ColorEntry> proposal) {
        MutationResult gate = editGate();
        if (gate != null) return gate;
        List<ColorEntry> entries = prepareColorEntries(proposal);
        if (entries == null) return MutationResult.invalid(Reason.of("value.invalid", getName(), "Invalid color-list proposal"));
        boolean alpha = supportsAlpha();
        var ids = new LinkedHashSet<String>();
        var colors = new LinkedHashMap<String, ColorValue>();
        for (ColorEntry entry : entries) {
            ids.add(entry.id());
            ColorValue.Semantic color = entry.override();
            if (color == null) continue;
            ColorValue previous = overrides.get(entry.id());
            if (previous != null && color.equals(ColorValue.Semantic.parse(previous.get(), alpha))) {
                colors.put(entry.id(), previous);
            } else {
                colors.put(entry.id(), newColor(color.literal(alpha)));
            }
        }
        return publish(Collections.unmodifiableSet(ids), colors);
    }

    @Override
    protected void writeValue(Set next) {
        value = next;
        overrides.keySet().retainAll(next);
        invalidateCaches();
    }

    private void invalidateCaches() {
        entrySnapshot = null;
        semanticEntries = null;
        semanticEntriesRead = false;
        editorSnapshot = null;
    }

    private MutationResult publish(Set<String> ids, Map<String, ColorValue> next) {
        boolean sameIds = sameOrder(value, ids);
        if (sameIds && sameOverrides(next)) return MutationResult.unchanged();
        overrides = new LinkedHashMap(next);
        if (!sameIds) value = Collections.unmodifiableSet(new LinkedHashSet<>(ids));
        invalidateCaches();
        String incident = notifyChanged();
        if (incident != null) {
            return MutationResult.failedAfterMutation(Reason.of("value.observer_failed", getName(), incident), incident);
        }
        return MutationResult.applied();
    }

    private boolean sameOverrides(Map<String, ColorValue> next) {
        if (overrides.size() != next.size()) return false;
        for (var entry : next.entrySet()) {
            ColorValue previous = overrides.get(entry.getKey());
            if (previous == null || !previous.get().equals(entry.getValue().get())) return false;
        }
        return true;
    }

    @Override
    public Object toJson() {
        List<Object> out = new ArrayList<>(value.size());
        for (String id : value) {
            ColorValue own = overrides.get(id);
            if (own == null) {
                out.add(id);
            } else {
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("id", id);
                entry.put("color", own.get());
                out.add(entry);
            }
        }
        return out;
    }

    @Override
    public LoadResult fromJson(Object json) {
        checkOwnerThread();
        if (disposed()) return LoadResult.failed(Reason.of("value.disposed", getName()), null);
        if (!combatant.client.config.model.SettingFailure.canRun(this)) {
            Reason reason = combatant.client.config.model.SettingFailure.healthReason(this);
            return LoadResult.failed(reason != null ? reason : Reason.of("value.unhealthy", getName()), null);
        }
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        Map<String, String> colors = new LinkedHashMap<>();
        if (json instanceof List<?> list) {
            for (Object element : list) {
                if (element instanceof String raw) {
                    String id = normalizeStatic(raw);
                    if (id == null) {
                        return LoadResult.invalid(Reason.of("value.invalid", getName(), "entry " + String.valueOf(element)));
                    }
                    ids.add(id);
                } else if (element instanceof Map<?, ?> row) {
                    if (!(row.get("id") instanceof String raw)) {
                        return LoadResult.invalid(Reason.of("value.invalid", getName(), "entry " + String.valueOf(element)));
                    }
                    String id = normalizeStatic(raw);
                    if (id == null) {
                        return LoadResult.invalid(Reason.of("value.invalid", getName(), "entry " + raw));
                    }
                    ids.add(id);
                    Object colorValue = row.get("color");
                    if (colorValue != null) {
                        if (!(colorValue instanceof String color)) {
                            return LoadResult.invalid(Reason.of("value.invalid", getName(), "color " + String.valueOf(colorValue)));
                        }
                        if (!color.isBlank()) colors.put(id, color);
                    }
                } else {
                    return LoadResult.invalid(Reason.of("value.invalid", getName(), "entry " + String.valueOf(element)));
                }
            }
        } else if (json instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String raw)) {
                    return LoadResult.invalid(Reason.of("value.invalid", getName(), "entry " + String.valueOf(entry.getKey())));
                }
                String id = normalizeStatic(raw);
                if (id == null) return LoadResult.invalid(Reason.of("value.invalid", getName(), "entry " + raw));
                if (!(entry.getValue() instanceof String color)) {
                    return LoadResult.invalid(Reason.of("value.invalid", getName(), "color " + String.valueOf(entry.getValue())));
                }
                ids.add(id);
                if (!color.isBlank()) colors.put(id, color);
            }
        } else {
            return LoadResult.ignored();
        }
        Map<String, String> previousColors = new LinkedHashMap<>();
        for (Map.Entry<String, ColorValue> e : overrides.entrySet()) {
            previousColors.put(e.getKey(), e.getValue().get());
        }
        Map<String, ColorValue> parsedOverrides = new LinkedHashMap<>();
        Map<String, String> nextColors = new LinkedHashMap<>();
        try {
            for (Map.Entry<String, String> e : colors.entrySet()) {
                ColorValue color = newColor(e.getValue());
                parsedOverrides.put(e.getKey(), color);
                nextColors.put(e.getKey(), color.get());
            }
        } catch (RuntimeException ex) {
            return LoadResult.invalid(Reason.of("value.invalid", getName(), String.valueOf(ex.getMessage())));
        }
        boolean changed = !sameOrder(value, ids) || !previousColors.equals(nextColors);
        if (!changed) return LoadResult.unchanged();
        value = Collections.unmodifiableSet(ids);
        overrides = new LinkedHashMap<>(parsedOverrides);
        invalidateCaches();
        String incident = notifyChanged();
        if (incident != null) {
            return LoadResult.failedAfterMutation(Reason.of("value.observer_failed", getName(), incident), incident);
        }
        return LoadResult.applied();
    }
}
