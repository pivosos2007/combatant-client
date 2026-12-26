/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.main;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Persistent, presentation-independent UI state for Main Settings: pinned section order
 * and the live-preview visibility toggle. Mutations are reversible and deterministic.
 */
public final class SettingsUiState {
    private final List<String> pinnedSectionIds = new ArrayList<>();
    private boolean previewCollapsed;

    public List<String> pinnedSectionIds() {
        return List.copyOf(pinnedSectionIds);
    }

    public boolean isPinned(String sectionId) {
        String id = normalizeId(sectionId);
        return !id.isEmpty() && pinnedSectionIds.contains(id);
    }

    /** @return true when the section is pinned after the toggle. */
    public boolean togglePin(String sectionId) {
        String id = normalizeId(sectionId);
        if (id.isEmpty()) return false;
        if (pinnedSectionIds.remove(id)) return false;
        pinnedSectionIds.add(id);
        return true;
    }

    public void setPinned(String sectionId, boolean pinned) {
        String id = normalizeId(sectionId);
        if (id.isEmpty()) return;
        if (pinned) {
            if (!pinnedSectionIds.contains(id)) pinnedSectionIds.add(id);
        } else {
            pinnedSectionIds.remove(id);
        }
    }

    public boolean unpin(String sectionId) {
        return pinnedSectionIds.remove(normalizeId(sectionId));
    }

    /** Moves a pinned section inside the pinned group; delta -1 moves up, +1 moves down. */
    public boolean movePinned(String sectionId, int delta) {
        String id = normalizeId(sectionId);
        int index = pinnedSectionIds.indexOf(id);
        if (index < 0 || delta == 0) return false;
        int target = index + delta;
        if (target < 0 || target >= pinnedSectionIds.size()) return false;
        pinnedSectionIds.remove(index);
        pinnedSectionIds.add(target, id);
        return true;
    }

    /**
     * Orders registry section ids with pinned sections first (in their pinned order),
     * followed by unpinned sections in registry order. Unknown pinned ids are ignored.
     */
    public List<String> orderSections(List<String> registryOrderedIds) {
        if (registryOrderedIds == null || registryOrderedIds.isEmpty()) return List.of();
        List<String> normalizedRegistry = new ArrayList<>(registryOrderedIds.size());
        for (String raw : registryOrderedIds) {
            String id = normalizeId(raw);
            if (!id.isEmpty() && !normalizedRegistry.contains(id)) normalizedRegistry.add(id);
        }
        List<String> out = new ArrayList<>(normalizedRegistry.size());
        for (String pinned : pinnedSectionIds) {
            if (normalizedRegistry.contains(pinned) && !out.contains(pinned)) out.add(pinned);
        }
        for (String id : normalizedRegistry) {
            if (!out.contains(id)) out.add(id);
        }
        return List.copyOf(out);
    }

    public boolean previewCollapsed() {
        return previewCollapsed;
    }

    public void setPreviewCollapsed(boolean previewCollapsed) {
        this.previewCollapsed = previewCollapsed;
    }

    /** Replaces pins from a loaded document, dropping blanks and duplicates. */
    void replacePinned(List<String> loaded) {
        pinnedSectionIds.clear();
        if (loaded == null) return;
        for (String raw : loaded) {
            String id = normalizeId(raw);
            if (!id.isEmpty() && !pinnedSectionIds.contains(id)) pinnedSectionIds.add(id);
        }
    }

    List<String> rawPinned() {
        return pinnedSectionIds;
    }

    private static String normalizeId(String sectionId) {
        return sectionId == null ? "" : sectionId.trim().toLowerCase(Locale.ROOT);
    }
}
