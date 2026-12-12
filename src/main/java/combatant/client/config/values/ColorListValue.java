/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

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

    public void setOverride(String id, String hex) {
        String key = normalizeStatic(id);
        if (key == null || hex == null || !value.contains(key)) return;
        ColorValue nextColor = newColor(hex);
        ColorValue own = overrides.get(key);
        if (own != null && own.get().equals(nextColor.get())) return;
        var next = new LinkedHashMap<>(overrides);
        next.put(key, nextColor);
        publish(value, next);
    }

    public void clearOverride(String id) {
        String key = normalizeStatic(id);
        if (key == null || !overrides.containsKey(key)) return;
        var next = new LinkedHashMap<>(overrides);
        next.remove(key);
        publish(value, next);
    }

    /** Drops every explicit colour so all entries follow the default again. */
    public void clearOverrides() {
        if (!overrides.isEmpty()) publish(value, Map.of());
    }

    private ColorValue newColor(String hex) {
        return fallback.supportsAlpha()
                ? new RGBAColorValue(getName() + "_entry", hex)
                : new RGBColorValue(getName() + "_entry", hex);
    }

    @Override
    public void set(Set<String> v) {
        if (v == value) return;
        Set<String> ids = normalizedIds(v);
        if (sameOrder(value, ids)) return;
        var next = new LinkedHashMap<>(overrides);
        next.keySet().retainAll(ids);
        publish(ids, next);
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

    /**
     * Replaces membership, order and explicit colours in one model publication.
     * Rejects duplicate normalized IDs and invalid colour literals before changing any field.
     * RGB overrides accept six hex digits; alpha-capable overrides also accept eight.
     */
    public void replaceEntries(List<Entry> entries) {
        Objects.requireNonNull(entries);
        Set<String> ids = new LinkedHashSet<>();
        Map<String, ColorValue> colors = new LinkedHashMap<>();
        boolean alpha = supportsAlpha();
        for (Entry entry : entries) {
            Objects.requireNonNull(entry);
            String id = canonicalId(entry.id());
            if (id == null || !ids.add(id)) {
                throw new IllegalArgumentException("Invalid or duplicate color-list ID");
            }
            String color = entry.override();
            if (color != null) {
                if (ColorValue.Semantic.parse(color, alpha) == null) throw new IllegalArgumentException("Invalid color-list override");
                colors.put(id, newColor(color));
            }
        }
        publish(Collections.unmodifiableSet(ids), colors);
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
    public void replaceColorEntries(List<ColorEntry> proposal) {
        List<ColorEntry> entries = prepareColorEntries(proposal);
        if (entries == null) throw new IllegalArgumentException("Invalid color-list proposal");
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
        publish(Collections.unmodifiableSet(ids), colors);
    }

    private void publish(Set<String> ids, Map<String, ColorValue> next) {
        boolean sameIds = sameOrder(value, ids);
        if (sameIds && sameOverrides(next)) return;
        Map<String, ColorValue> snapshot = next.isEmpty() ? Map.of() : Collections.unmodifiableMap(next);
        overrides = snapshot;
        if (!sameIds) value = ids;
        entrySnapshot = null;
        semanticEntries = null;
        semanticEntriesRead = false;
        editorSnapshot = null;
        changed();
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
    public void fromJson(Object json) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        Map<String, String> colors = new LinkedHashMap<>();
        if (json instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof String s) {
                    String id = normalizeStatic(s);
                    if (id != null) ids.add(id);
                } else if (o instanceof Map<?, ?> m && m.get("id") instanceof String s) {
                    String id = normalizeStatic(s);
                    if (id == null) continue;
                    ids.add(id);
                    if (m.get("color") instanceof String c && !c.isBlank()) colors.put(id, c);
                }
            }
        } else if (json instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (!(e.getKey() instanceof String s)) continue;
                String id = normalizeStatic(s);
                if (id == null) continue;
                ids.add(id);
                if (e.getValue() instanceof String c && !c.isBlank()) colors.put(id, c);
            }
        } else {
            return;
        }
        Map<String, ColorValue> next = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : colors.entrySet()) {
            next.put(e.getKey(), newColor(e.getValue()));
        }
        publish(Collections.unmodifiableSet(ids), next);
    }
}
