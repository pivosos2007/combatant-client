/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.clickgui.sections;

import combatant.client.config.subsystem.MapUiConfig;
import combatant.client.features.gui.clickgui.settings.SettingI18n;
import combatant.client.features.map.info.MapInfoChunkColors;
import combatant.client.features.map.info.MapInfoSource;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleManager;
import combatant.client.features.theme.Theme;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiItemComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.Fonts;
import combatant.client.render.helpers.ScissorFunction;
import combatant.client.render.map.MapChunkAreaRenderer;
import combatant.client.render.map.MapRect;
import combatant.client.render.map.MapScreenPoint;
import combatant.client.render.map.MapViewport;
import combatant.client.runtime.RuntimeGate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.ToDoubleFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Map-owned presentation layer. ESP modules expose existing detections through MapInfoSource;
 * this layer alone decides spatial aggregation, panel sizing and hit testing.
 */
final class MapInfoOverlay {
    private static final float HEADER = 26.0f;
    private static final float ROW = 21.0f;
    private static final float BOTTOM = 5.0f;
    private static final float ICON_SIZE = 16.0f;
    private static final float PAD = 7.0f;

    private static String languageCode;
    private static long languageGeneration = Long.MIN_VALUE;
    private static long fontGeneration = Long.MIN_VALUE;
    private static long textRevision;
    private static final XaeroMapTextCache TEXT = new XaeroMapTextCache(
            () -> textRevision, MapInfoOverlay::translateUncached);
    private static final Comparator<Group> GROUP_ORDER = (a, b) -> {
        int cmp = Double.compare(a.sortDistance, b.sortDistance);
        if (cmp != 0) return cmp;
        cmp = Integer.compare(a.cell.x, b.cell.x);
        return cmp != 0 ? cmp : Integer.compare(a.cell.z, b.cell.z);
    };
    private static final Comparator<RowData> ROW_ORDER = (a, b) -> {
        int cmp = Integer.compare(b.count, a.count);
        if (cmp != 0) return cmp;
        cmp = a.label.compareTo(b.label);
        return cmp != 0 ? cmp : a.source.compareTo(b.source);
    };

    private final Map<Cell, Group> groups = new HashMap<>();
    private final Cell probeCell = new Cell(0, 0, 0);
    private final List<Group> activeGroups = new ArrayList<>();
    private final MapInfoChunkColors chunkColors = new MapInfoChunkColors();
    private final List<Card> cards = new ArrayList<>();
    private int cardCount;
    private final Map<Cell, Integer> scrollOffsets = new HashMap<>();
    private long frameId;
    private boolean inputEnabled;

    void reset() {
        groups.clear();
        activeGroups.clear();
        chunkColors.clear();
        cards.clear();
        cardCount = 0;
        scrollOffsets.clear();
        frameId = 0L;
    }

    void render(MapViewport viewport, float mouseX, float mouseY, boolean allowInput) {
        cardCount = 0;
        String language = Minecraft.getInstance().getLanguageManager().getSelected();
        long translations = SettingI18n.languageGeneration();
        long fonts = Fonts.generation();
        if (!Objects.equals(languageCode, language) || languageGeneration != translations || fontGeneration != fonts) {
            languageCode = language;
            languageGeneration = translations;
            fontGeneration = fonts;
            textRevision++;
        }
        MapUiConfig config = MapUiConfig.get();
        inputEnabled = allowInput && config.mapInfoEnabled();
        if (!config.mapInfoEnabled()) return;
        MapRect screen = viewport.screenBounds();
        if (screen.width() < 90.0 || screen.height() < 65.0) return;

        long frame = ++frameId;
        // One cell is at least one chunk. The next power of two groups nearby chunks when
        // their projected area cannot fit a panel. Zooming in naturally splits cells again.
        double chunkPixels = viewport.pixelsPerBlock() * 16.0;
        int minCellPixels = Math.max(config.mapInfoClusterPixels(),
                Math.max(config.mapInfoCardWidth() + 8,
                        (int) (HEADER + Math.min(config.mapInfoRows(), 14) * ROW + BOTTOM + 10)));
        final int cellChunks = cellChunksFor(chunkPixels, minCellPixels);
        final int cellBlocks = cellChunks * 16;
        MapRect visible = viewport.visibleWorldBounds();
        activeGroups.clear();
        chunkColors.clear();
        if (!RuntimeGate.canRunModules()) return;
        double centerX = viewport.centerX();
        double centerZ = viewport.centerZ();
        // Any enabled module implementing MapInfoSource joins automatically. No registration or
        // map-specific module wiring is needed for future integrations.
        for (Module module : ModuleManager.getModules()) {
            if (!(module instanceof MapInfoSource source) || !module.isEnabled()) continue;
            String sourceId = module.name();
            String sourceLabel = module.getDisplayName();
            source.collectMapInfo((x, z, key, label, icon, argb, count) -> {
                if (count <= 0 || key == null || label == null) return;
                int cellX = Math.floorDiv(x, cellBlocks);
                int cellZ = Math.floorDiv(z, cellBlocks);
                // Include every detection from a cell intersecting the viewport, but never
                // draw labels for off-screen cells (including the one-cell padding).
                double left = (double) cellX * cellBlocks;
                double top = (double) cellZ * cellBlocks;
                if (left > visible.maxX() || top > visible.maxY()
                        || left + cellBlocks < visible.x() || top + cellBlocks < visible.y()) return;
                // Highlight the exact occupied chunk, not the whole zoomed-out cell.
                // This is independent of how many cards can be drawn on screen.
                int chunkX = Math.floorDiv(x, 16);
                int chunkZ = Math.floorDiv(z, 16);
                if ((chunkX + 1.0) * 16 >= visible.x() && chunkX * 16.0 <= visible.maxX()
                        && (chunkZ + 1.0) * 16 >= visible.y() && chunkZ * 16.0 <= visible.maxY()) {
                    chunkColors.add(x, z, sourceId, argb, count);
                }
                probeCell.set(cellX, cellZ, cellChunks);
                Group group = groups.get(probeCell);
                if (group == null) {
                    Cell cell = new Cell(cellX, cellZ, cellChunks);
                    group = new Group(cell);
                    groups.put(cell, group);
                }
                if (group.lastFrame != frame) {
                    double dx = (cellX + 0.5) * cellBlocks - centerX;
                    double dz = (cellZ + 0.5) * cellBlocks - centerZ;
                    group.beginFrame(frame, dx * dx + dz * dz);
                    activeGroups.add(group);
                }
                group.rowFor(sourceId, sourceLabel, key, label, icon, argb, count, frame);
            });
        }
        if (activeGroups.isEmpty()) return;

        float panelWidth = (float) Math.min(config.mapInfoCardWidth(), Math.max(88.0, screen.width() - 12.0));
        int panelMaxRows = panelMaxRows((float) screen.height(), config.mapInfoRows());
        // Stable near-center priority when the viewport has more data than visible card capacity.
        activeGroups.sort(GROUP_ORDER);
        int limit = Math.max(0, Math.min(config.mapInfoMaxCards(), activeGroups.size()));
        for (int i = 0; i < limit; i++) {
            Group group = activeGroups.get(i);
            group.sortRows();
            int visibleRows = Math.min(panelMaxRows, group.activeRows.size());
            float height = HEADER + visibleRows * ROW + BOTTOM;
            MapScreenPoint anchor = viewport.project(
                    (group.cell.x + 0.5) * cellBlocks,
                    (group.cell.z + 0.5) * cellBlocks);
            float x = clamp((float) anchor.x() - panelWidth * 0.5f,
                    (float) screen.x() + 4.0f,
                    (float) screen.maxX() - panelWidth - 4.0f);
            float y = clamp((float) anchor.y() - height * 0.5f,
                    (float) screen.y() + 4.0f,
                    (float) screen.maxY() - height - 4.0f);
            if (x < screen.x() || y < screen.y()) continue;
            cardAt(cardCount++).set(group.cell, group, x, y, panelWidth, height, visibleRows);
        }

        boolean clipped = ScissorFunction.pushRaw((float) screen.x(), (float) screen.y(),
                (float) screen.width(), (float) screen.height());
        if (!clipped) return;
        try {
            // Occupancy tints are permanent and exact per chunk, even if its zoomed-out
            // aggregation panel was omitted by the maximum-panel limit. Multiple ESPs
            // in the same chunk contribute one equal-weight source color each.
            // The existing right-click selection is drawn by XaeroMapSurface AFTER
            // this whole layer, so it retains the highest visual/input priority.
            if (config.mapInfoChunkHighlights() && config.mapInfoHighlightIntensity() > 0) {
                float intensity = config.mapInfoHighlightIntensity() / 100.0f;
                int fillAlpha = Math.round(0x30 * intensity);
                int edgeAlpha = Math.round(0xC0 * intensity);
                // Chunk borders below ~3 screen pixels become a solid mass; retain
                // the occupied-cell fill only at that zoom level.
                int strokeAlpha = chunkPixels >= 3.0f ? edgeAlpha : 0;
                chunkColors.forEach((chunkX, chunkZ, color) ->
                        MapChunkAreaRenderer.draw(viewport, chunkX, chunkZ,
                                chunkX, chunkZ, color, fillAlpha, strokeAlpha, 1.0f));
            }
            // Nearer groups render last, making them legible at cell boundaries.
            for (int i = cardCount - 1; i >= 0; i--) drawCard(cards.get(i), mouseX, mouseY, config);
        } finally {
            ScissorFunction.pop();
        }
        // Keep only offsets for currently visible cells, avoiding stale offset growth after panning.
        if (!scrollOffsets.isEmpty()) {
            Iterator<Map.Entry<Cell, Integer>> iterator = scrollOffsets.entrySet().iterator();
            while (iterator.hasNext()) {
                if (iterator.next().getKey().lastActiveFrame != frame) iterator.remove();
            }
        }
        if (groups.size() > 128 && (frame & 127L) == 0L) {
            groups.values().removeIf(group -> frame - group.lastFrame > 600L);
        }
    }

    boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        if (!inputEnabled || amount == 0) return false;
        // Scroll the topmost panel under the cursor. Never steal wheel input from the map when
        // there is no overflowing list at that point.
        for (int i = 0; i < cardCount; i++) {
            Card card = cards.get(i);
            if (!card.contains(mouseX, mouseY) || card.rowCount <= card.visibleRows) continue;
            int current = scrollOffsets.getOrDefault(card.cell, 0);
            int next = scrolledOffset(current, card.rowCount, card.visibleRows, amount);
            scrollOffsets.put(card.cell, next);
            return true;
        }
        return false;
    }

    private void drawCard(Card card, float mouseX, float mouseY, MapUiConfig config) {
        UiDrawContext renderer = CombatantRenderSystem.ui().drawContext();
        boolean hovered = inputEnabled && card.contains(mouseX, mouseY);
        // DropESP's Matte presentation: dark translucent compact label, 3.6 px radius.
        int alpha = Math.round((hovered ? 170.0f : 148.0f) * config.mapInfoBackground() / 100.0f);
        renderer.submit(UiBoxComponent.roundedRect(card.x, card.y, card.width, card.height, 3.6f, 0.0f,
                (alpha << 24) | 0x00080A0E));
        renderer.submit(UiBoxComponent.roundedRectStroke(card.x, card.y, card.width, card.height, 3.6f, 0.7f,
                hovered ? 0x32FFFFFF : 0x16FFFFFF));
        renderer.submit(UiRectComponent.fill(card.x + PAD, card.y + HEADER - 1.0f,
                card.width - PAD * 2.0f, 1.0f, 0x38FFFFFF));
        String title = card.title();
        String total = card.totalText();
        float countWidth = card.totalWidth();
        String clippedTitle = card.clippedTitle(title, card.width - PAD * 3.0f - countWidth);
        drawText(clippedTitle, card.x + PAD, card.y + 6.0f, 12.0f, Theme.theme().textPrimary());
        drawText(total, card.x + card.width - PAD - countWidth, card.y + 6.0f, 12.0f, 0xFFD8DEE7);

        int offset = Math.min(scrollOffsets.getOrDefault(card.cell, 0),
                Math.max(0, card.rowCount - card.visibleRows));
        boolean listClip = ScissorFunction.pushRaw(card.x + 2.0f, card.y + HEADER,
                card.width - 4.0f, card.visibleRows * ROW);
        if (!listClip) return;
        try {
            int hoveredRow = -1;
            if (hovered && card.visibleRows > 0) {
                int candidate = (int) Math.floor((mouseY - (card.y + HEADER)) / ROW);
                if (candidate >= 0 && candidate < card.visibleRows) hoveredRow = candidate;
            }
            List<RowData> rows = card.group.activeRows;
            for (int i = 0; i < card.visibleRows; i++) {
                RowData row = rows.get(i + offset);
                float rowY = card.y + HEADER + i * ROW;
                if (i == hoveredRow) {
                    renderer.submit(UiBoxComponent.roundedRect(card.x + 4.0f, rowY + 1.0f,
                            card.width - 10.0f, ROW - 2.0f, 2.4f, 0.0f, 0x16FFFFFF));
                }
                renderer.submit(UiBoxComponent.roundedRect(card.x + PAD, rowY + 7.0f, 2.0f, 8.0f,
                        1.0f, 0.0f, 0xFF000000 | (row.color & 0xFFFFFF)));
                float textX = card.x + PAD + 7.0f;
                if (config.mapInfoIcons() && row.icon != null) {
                    CombatantRenderSystem.ui().drawContext().submit(UiItemComponent.at(
                            row.iconStack(), textX, rowY + 2.0f,
                            0.9375f, 0, UiItemComponent.ITEM_OVERLAY_NONE, null));
                    textX += ICON_SIZE + 2.0f;
                }
                String countText = row.countText();
                float rowCountWidth = row.countWidth();
                float textMax = card.x + card.width - PAD - rowCountWidth - 5.0f;
                String label = row.labelFor(Math.max(0.0f, textMax - textX), config.mapInfoSources());
                drawText(label, textX, rowY + 3.0f, 11.5f, 0xFFE9EEF5);
                drawText(countText, card.x + card.width - PAD - rowCountWidth,
                        rowY + 3.0f, 11.5f, 0xFFCDD4DD);
            }
            if (card.rowCount > card.visibleRows) {
                float track = card.visibleRows * ROW - 4.0f;
                float thumb = Math.max(8.0f, track * card.visibleRows / card.rowCount);
                float trackY = card.y + HEADER + 2.0f;
                renderer.submit(UiBoxComponent.roundedRect(card.x + card.width - 3.7f, trackY,
                        2.4f, track, 1.2f, 0.0f, 0x12FFFFFF));
                float y = trackY + (track - thumb) * offset / (card.rowCount - card.visibleRows);
                renderer.submit(UiBoxComponent.roundedRect(card.x + card.width - 3.5f, y, 2.0f, thumb,
                        1.0f, 0.0f, 0xAAFFFFFF));
            }
        } finally {
            ScissorFunction.pop();
        }
    }

    private Card cardAt(int index) {
        if (index >= cards.size()) cards.add(new Card());
        return cards.get(index);
    }

    static int cellChunksFor(double chunkPixels, int minCellPixels) {
        int chunksPerCell = 1;
        while (chunksPerCell < 2048 && chunksPerCell * chunkPixels < minCellPixels) {
            chunksPerCell <<= 1;
        }
        return chunksPerCell;
    }

    static int panelMaxRows(float screenHeight, int configuredRows) {
        return Math.max(1, Math.min(configuredRows,
                (int) Math.floor((screenHeight - 16.0f - HEADER - BOTTOM) / ROW)));
    }

    static int scrolledOffset(int current, int rowCount, int visibleRows, double amount) {
        int max = Math.max(0, rowCount - visibleRows);
        int clamped = Math.max(0, Math.min(max, current));
        if (amount == 0 || max == 0) return clamped;
        int step = (int) Math.signum(amount) * Math.max(1, (int) Math.round(Math.abs(amount)));
        return Math.max(0, Math.min(max, clamped - step));
    }

    static String cardTitle(int cellX, int cellZ, int cellSize, String chunkLabel, String chunksLabel) {
        return cellSize == 1
                ? chunkLabel + " " + cellX + ", " + cellZ
                : cellSize + "×" + cellSize + " " + chunksLabel;
    }

    static String ellipsize(String text, float width, ToDoubleFunction<String> measure) {
        String value = text == null ? "" : text;
        ToDoubleFunction<String> probe = measure != null ? measure : s -> s.length();
        if (value.isEmpty()) return "";
        if (probe.applyAsDouble(value) <= width) return value;
        String dots = "…";
        if (probe.applyAsDouble(dots) > width) return "";
        int lo = 0;
        int hi = value.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            int end = safeTruncateEnd(value, mid);
            if (probe.applyAsDouble(value.substring(0, end) + dots) <= width) lo = mid;
            else hi = mid - 1;
        }
        return value.substring(0, safeTruncateEnd(value, lo)) + dots;
    }

    private static int safeTruncateEnd(String value, int end) {
        if (end > 0 && end < value.length()
                && Character.isHighSurrogate(value.charAt(end - 1))
                && Character.isLowSurrogate(value.charAt(end))) {
            return end - 1;
        }
        return end;
    }

    private static String ellipsize(String text, float width, float fontSize) {
        return ellipsize(text, width, value -> LayoutRender2D.textWidth(
                BuiltinFontCatalog.ONEST_MEDIUM.renderer(), value, fontSize));
    }

    private static void drawText(String text, float x, float y, float size, int color) {
        LayoutRender2D.drawText(BuiltinFontCatalog.ONEST_MEDIUM.renderer(), text, x, y, size, color, false);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String tr(String key, String fallback) {
        return TEXT.tr(key, fallback);
    }

    private static String translateUncached(String key, String fallback) {
        String translated = I18n.get(key, "");
        return translated == null || translated.isBlank() || translated.equals(key)
                || translated.startsWith("Format error:") ? fallback : translated;
    }

    private static final class Cell {
        int x;
        int z;
        int size;
        long lastActiveFrame;

        Cell(int x, int z, int size) {
            set(x, z, size);
        }

        void set(int x, int z, int size) {
            // Only the disposable lookup probe is mutated; stored cells are immutable keys.
            this.x = x;
            this.z = z;
            this.size = size;
        }

        @Override
        public int hashCode() {
            int result = Integer.hashCode(x);
            result = 31 * result + Integer.hashCode(z);
            return 31 * result + Integer.hashCode(size);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Cell cell && cell.x == x && cell.z == z && cell.size == size;
        }
    }

    private static final class Group {
        final Cell cell;
        final Map<String, Map<String, RowData>> rowsBySource = new HashMap<>();
        final List<RowData> activeRows = new ArrayList<>();
        long lastFrame;
        double sortDistance;
        int total;
        boolean rowsSorted;

        Group(Cell cell) {
            this.cell = cell;
        }

        void beginFrame(long frame, double distance) {
            lastFrame = frame;
            sortDistance = distance;
            activeRows.clear();
            total = 0;
            rowsSorted = false;
            cell.lastActiveFrame = frame;
        }

        void rowFor(String sourceId, String sourceLabel, String key, String label,
                    Item icon, int color, int count, long frame) {
            Map<String, RowData> rows = rowsBySource.get(sourceId);
            if (rows == null) {
                rows = new HashMap<>();
                rowsBySource.put(sourceId, rows);
            }
            RowData row = rows.get(key);
            if (row == null) {
                row = new RowData(sourceLabel, label, icon, color, count);
                row.lastFrame = frame;
                rows.put(key, row);
                activeRows.add(row);
                rowsSorted = false;
            } else if (row.lastFrame != frame) {
                row.lastFrame = frame;
                row.source = sourceLabel;
                row.label = label;
                row.icon = icon;
                row.color = color;
                row.count = count;
                activeRows.add(row);
                rowsSorted = false;
            } else {
                row.count += count;
                rowsSorted = false;
            }
            total += count;
        }

        void sortRows() {
            if (!rowsSorted) {
                activeRows.sort(ROW_ORDER);
                rowsSorted = true;
            }
        }
    }

    private static final class RowData {
        String source;
        String label;
        Item icon;
        int color;
        int count;
        long lastFrame;
        long countRevision = -1;
        long ellipsisRevision = -1;
        int cachedCount = Integer.MIN_VALUE;
        String cachedCountText;
        float cachedCountWidth;
        boolean cachedFullLabelSources;
        String cachedFullLabelSource;
        String cachedFullLabelLabel;
        String cachedFullLabel;
        String cachedEllipsisFull;
        float cachedEllipsisWidth = Float.NaN;
        String cachedEllipsis;
        Item cachedIconStackSource;
        ItemStack cachedIconStack;

        RowData(String source, String label, Item icon, int color, int count) {
            this.source = source;
            this.label = label;
            this.icon = icon;
            this.color = color;
            this.count = count;
        }

        String countText() {
            if (countRevision != textRevision || cachedCount != count || cachedCountText == null) {
                countRevision = textRevision;
                cachedCount = count;
                cachedCountText = "×" + count;
                cachedCountWidth = LayoutRender2D.textWidth(
                        BuiltinFontCatalog.ONEST_MEDIUM.renderer(), cachedCountText, 11.5f);
            }
            return cachedCountText;
        }

        float countWidth() {
            countText();
            return cachedCountWidth;
        }

        String fullLabel(boolean includeSource) {
            if (cachedFullLabel == null || cachedFullLabelSources != includeSource
                    || !Objects.equals(cachedFullLabelSource, source)
                    || !Objects.equals(cachedFullLabelLabel, label)) {
                cachedFullLabelSources = includeSource;
                cachedFullLabelSource = source;
                cachedFullLabelLabel = label;
                cachedFullLabel = includeSource ? source + " · " + label : label;
            }
            return cachedFullLabel;
        }

        String labelFor(float maxWidth, boolean includeSource) {
            String full = fullLabel(includeSource);
            if (ellipsisRevision == textRevision && cachedEllipsis != null && cachedEllipsisFull == full
                    && Float.compare(cachedEllipsisWidth, maxWidth) == 0) {
                return cachedEllipsis;
            }
            ellipsisRevision = textRevision;
            cachedEllipsisFull = full;
            cachedEllipsisWidth = maxWidth;
            cachedEllipsis = ellipsize(full, maxWidth, 11.5f);
            return cachedEllipsis;
        }

        ItemStack iconStack() {
            if (cachedIconStack == null || cachedIconStackSource != icon) {
                cachedIconStackSource = icon;
                cachedIconStack = new ItemStack(icon);
            }
            return cachedIconStack;
        }
    }

    private static final class Card {
        Cell cell;
        Group group;
        int total;
        float x;
        float y;
        float width;
        float height;
        int visibleRows;
        int rowCount;
        Cell titleCell;
        long titleGeneration = Long.MIN_VALUE;
        String title;
        int cachedTotal = Integer.MIN_VALUE;
        String totalText;
        float totalWidth;
        String clippedTitleSource;
        float clippedTitleWidth = Float.NaN;
        String clippedTitle;

        void set(Cell cell, Group group, float x, float y, float width, float height, int visibleRows) {
            this.cell = cell;
            this.group = group;
            this.total = group.total;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.visibleRows = visibleRows;
            this.rowCount = group.activeRows.size();
        }

        boolean contains(float mx, float my) {
            return mx >= x && mx <= x + width && my >= y && my <= y + height;
        }

        String title() {
            if (title == null || titleCell != cell || titleGeneration != textRevision) {
                titleCell = cell;
                titleGeneration = textRevision;
                clippedTitle = null;
                totalText = null;
                title = cardTitle(cell.x, cell.z, cell.size,
                        tr("gui.combatant.map.info.chunk", "Chunk"),
                        tr("gui.combatant.map.info.chunks", "chunks"));
            }
            return title;
        }

        String totalText() {
            if (cachedTotal != total || totalText == null) {
                cachedTotal = total;
                totalText = Integer.toString(total);
                totalWidth = LayoutRender2D.textWidth(
                        BuiltinFontCatalog.ONEST_MEDIUM.renderer(), totalText, 12.0f);
            }
            return totalText;
        }

        float totalWidth() {
            totalText();
            return totalWidth;
        }

        String clippedTitle(String fullTitle, float maxWidth) {
            if (clippedTitle != null && clippedTitleSource == fullTitle
                    && Float.compare(clippedTitleWidth, maxWidth) == 0) {
                return clippedTitle;
            }
            clippedTitleSource = fullTitle;
            clippedTitleWidth = maxWidth;
            clippedTitle = ellipsize(fullTitle, maxWidth, 12.0f);
            return clippedTitle;
        }
    }
}
