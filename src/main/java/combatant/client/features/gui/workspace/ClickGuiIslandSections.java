/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.workspace;

import java.util.ArrayList;
import java.util.List;

/** Pure geometry and hit testing for the island-owned ClickGUI section bar. */
public final class ClickGuiIslandSections {
    public static final float HEIGHT = 34f;
    public static final float Y = 10f;
    public static final float TAB_MIN_WIDTH = 96f;
    public static final float TAB_PAD_X = 18f;
    public static final float ACTIVE_PAD = 4f;

    private ClickGuiIslandSections() { }

    public record Section(String id, String label) {
        public Section {
            id = id == null ? "" : id;
            label = label == null ? "" : label;
        }
    }

    public record Tab(String id, String label, float x, float width, boolean active, boolean hovered) { }

    public record Geometry(float x, float y, float width, float height,
                           List<Tab> tabs, int activeIndex,
                           float activeTargetX, float activeTargetWidth) {
        public Geometry {
            tabs = List.copyOf(tabs);
        }

        public Tab activeTab() {
            return activeIndex >= 0 && activeIndex < tabs.size() ? tabs.get(activeIndex) : null;
        }

        public int hit(float mouseX, float mouseY) {
            if (mouseY < y || mouseY > y + height) return -1;
            for (int i = 0; i < tabs.size(); i++) {
                Tab tab = tabs.get(i);
                if (mouseX >= x + tab.x() && mouseX <= x + tab.x() + tab.width()) return i;
            }
            return -1;
        }
    }

    public static float tabWidth(float measuredLabelWidth) {
        float safe = Float.isFinite(measuredLabelWidth) ? Math.max(0f, measuredLabelWidth) : 0f;
        return Math.max(TAB_MIN_WIDTH, safe + TAB_PAD_X * 2f);
    }

    public static Geometry layout(List<Section> sections, String activeId, float[] labelWidths,
                                  float screenWidth, float mouseX, float mouseY) {
        List<Section> safeSections = sections == null ? List.of() : sections;
        if (safeSections.isEmpty()) {
            return new Geometry((screenWidth - 1f) * 0.5f, Y, 1f, HEIGHT, List.of(), -1, 0f, 0f);
        }
        if (labelWidths == null || labelWidths.length != safeSections.size()) {
            throw new IllegalArgumentException("One measured label width per section required");
        }
        float[] widths = new float[safeSections.size()];
        float total = 0f;
        for (int i = 0; i < widths.length; i++) {
            widths[i] = tabWidth(labelWidths[i]);
            total += widths[i];
        }
        float x = (screenWidth - total) * 0.5f;
        boolean insideBar = mouseX >= x && mouseX <= x + total && mouseY >= Y && mouseY <= Y + HEIGHT;
        List<Tab> tabs = new ArrayList<>(safeSections.size());
        int activeIndex = -1;
        float cursor = 0f;
        for (int i = 0; i < safeSections.size(); i++) {
            Section section = safeSections.get(i);
            boolean active = section.id().equals(activeId);
            if (active) activeIndex = i;
            boolean hovered = insideBar && mouseX >= x + cursor && mouseX <= x + cursor + widths[i];
            tabs.add(new Tab(section.id(), section.label(), cursor, widths[i], active, hovered));
            cursor += widths[i];
        }
        if (activeIndex < 0) {
            activeIndex = 0;
            Tab first = tabs.get(0);
            tabs.set(0, new Tab(first.id(), first.label(), first.x(), first.width(), true, first.hovered()));
        }
        Tab active = tabs.get(activeIndex);
        return new Geometry(x, Y, total, HEIGHT, tabs, activeIndex, active.x(), active.width());
    }

    public static float approach(float value, float target, float dt, float rate) {
        float step = Math.max(0f, Math.min(1f, dt * rate));
        return value + (target - value) * step;
    }

    public static float snap(float value, float target, float epsilon) {
        return Math.abs(value - target) <= epsilon ? target : value;
    }
}
