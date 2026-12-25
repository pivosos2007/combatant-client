/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.hud.draggable.impl;

import combatant.client.config.ConfigSingleton;
import combatant.client.render.engine.hud.HudRenderSpace;
import combatant.client.render.engine.hud.HudPlacement;
import combatant.client.config.SettingDef;
import combatant.client.config.model.LoadResult;
import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.values.FlagSetValue;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.features.gui.hud.HudAnchorX;
import combatant.client.features.gui.hud.HudAnchorY;
import combatant.client.features.gui.hud.HudElementRegister;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.gui.hud.actions.HudActionRegistry;
import combatant.client.features.gui.hud.draggable.DraggableHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.gui.hud.script.HudScriptLayouts;
import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.features.theme.Theme;
import combatant.client.features.theme.Themes;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiItemComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.render.UiProjectionMode;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderContext;
import combatant.client.render.engine.renderer.ui.runtime.script.CachedUiScriptRuntime;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptColor;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModule;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModuleHandle;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.util.resources.asset.UiScriptAsset;
import combatant.client.util.screen.ClientScreen;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

@HudElementRegister(order = 200)
@UiScriptAsset("combatant:modules/hud/draggable/itemizer")
@HudPlacement(value = HudAnchor.LAST, space = HudRenderSpace.UNSCALED_LOGICAL)
@ConfigSingleton
public final class Itemizer extends DraggableHudElement {
    private static final float BASE_LAYOUT_SCALE = 2.05f;
    private static final float CARD_HEIGHT = 16.0f;
    private static final float ROW_STEP = 22.0f;
    private static final float ICON_AREA = 16.0f;
    private static final float ICON_SCALE = 0.5f;
    private static final float CARD_GAP = 3.0f;
    private static final float KEY_X = 19.0f;
    private static final float KEY_FONT_SIZE = 11.0f;
    private static final float KEY_RIGHT = 7.0f;
    private static final float FADE_EPSILON = 0.013f;
    private static final float ENTER_SECONDS = 0.30f;
    private static final float EXIT_SECONDS = 0.24f;
    private static final float MOVE_SECONDS = 0.32f;
    private static final float EVENT_LIFE = 1.8f;
    public static Itemizer INSTANCE;

    private final ModeValue surfaceMaterial = mode("itemizer_surface_material", "surface_material", HudMaterialChoice.DEFAULT, HudMaterialChoice.OPTIONS);
    private final Minecraft mc = Minecraft.getInstance();
    private final UiScriptModuleHandle moduleHandle = HudScriptLayouts.handle(Itemizer.class);
    private final CachedUiScriptRuntime runtime = new CachedUiScriptRuntime(HudScriptLayouts.runtimeReporter());
    private final Map<String, Burst> bursts = new LinkedHashMap<>();
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final List<Entry> drawn = new ArrayList<>();
    private final List<ItemTask> foregroundItems = new ArrayList<>();

    private final NumberValue<Double> scale = num("itemizer_scale", "scale", 1.0, 0.5, 2.5);
    private final NumberValue<Integer> columns = num("itemizer_columns", "columns", 5, 1, 6);
    private final NumberValue<Integer> maxEntries = num("itemizer_max_entries", "max_entries", 10, 1, 12);
    private final BooleanValue blur = bool("itemizer_blur", "blur", true);
    private final NumberValue<Integer> bgAlpha = num("itemizer_bg_alpha", "bg_alpha", 168, 0, 255);
    private final NumberValue<Integer> themeMix = num("itemizer_theme_mix", "theme_mix", 72, 0, 100);
    private final ActionToggles visibleActions = declareActions("itemizer_visible_actions", "visible_actions");

    private float drawnX;
    private float drawnY;
    private float drawnScale;
    private float layoutW;
    private float layoutH;
    private boolean foregroundReady;
    private float visibilityAnim;
    private final DimensionTween widthTween = new DimensionTween();
    private final DimensionTween heightTween = new DimensionTween();

    public Itemizer() {
        super("itemizer", "Itemizer", "hud.draggable.itemizer.description", false);
        defaultLayout(-16.0f, 48.0f, "CENTER", "CENTER");
        INSTANCE = this;
    }

    private ActionToggles declareActions(String name, String id) {
        ActionToggles value = new ActionToggles(name);
        declareSetting(value, SettingDef.group(id, value));
        return value;
    }

    public static void showAutoEat(ItemStack stack) {
        burst("offhand:consume", stack);
    }

    public static void showElytraSwap(ItemStack stack) {
        burst("elytrahelper:swap_elytra", stack);
    }

    public static void hideElytraSwap() {
        if (INSTANCE != null) INSTANCE.bursts.remove("elytrahelper:swap_elytra");
    }

    private static void burst(String id, ItemStack stack) {
        Itemizer instance = INSTANCE;
        if (instance == null || stack == null || stack.isEmpty()) return;
        instance.bursts.put(id, new Burst(stack.copy(), EVENT_LIFE));
    }

    private void syncActions() {
        Set<String> validIds = new LinkedHashSet<>(HudActionRegistry.actionIds());
        visibleActions.sync(validIds);
    }

    @Override
    public void onTick() {
        syncActions();
    }

    @Override
    public void collectRenderPrewarm(RenderPrewarmCollectEvent event) {
        super.collectRenderPrewarm(event);
        HudMaterialChoice.collectPrewarm(event, surfaceMaterial.get());
    }

    @Override
    public void applyDefaultPosition(int screenW, int screenH) {
        x = (screenW - 140.0f * BASE_LAYOUT_SCALE * scale.get().floatValue()) * 0.5f;
        y = screenH * 0.5f + 48.0f;
        setAnchors(HudAnchorX.FREE, HudAnchorY.FREE, x, y);
    }

    @Override public boolean usesEngineRenderer() { return true; }
    @Override public int getRenderOrder() { return 82; }

    @Override
    public void renderEngine(UiDrawContext renderer, TextRenderer textRenderer, GuiGraphicsExtractor graphics,
                             float tickDelta, int screenW, int screenH) {
        foregroundReady = false;
        foregroundItems.clear();
        drawn.clear();
        boolean preview = DraggableHudElementRegistry.isForceVisible();
        if (!isEnabled() && !preview) {
            width = height = 0.0f;
            entries.clear();
            return;
        }

        float dt = Math.min(0.1f, Math.max(0.0f, FastFps.frameTiming().frameDeltaSeconds()));
        boolean chat = ClientScreen.current() instanceof ChatScreen;
        List<HudActionRegistry.Snapshot> states = mc != null && mc.player != null
                ? HudActionRegistry.snapshots() : List.of();
        for (Burst burst : bursts.values()) burst.remaining = Math.max(0.0f, burst.remaining - dt);
        bursts.values().removeIf(burst -> burst.remaining <= 0.0f);

        for (Entry entry : entries.values()) entry.targetVisible = false;
        int count = 0;
        for (HudActionRegistry.Snapshot state : states) {
            if (count >= maxEntries.get()) break;
            if (!visibleActions.selected(state.id()) && !chat && !preview) continue;
            if (!state.moduleEnabled() && !chat && !preview) continue;
            if (!state.available() && !state.active() && !state.inProgress()
                    && !chat && !preview) continue;
            if (unbound(state.bind()) && !state.aware() && !state.inProgress() && !chat && !preview) continue;
            Entry entry = entries.computeIfAbsent(state.id(), Entry::new);
            entry.snapshot = state;
            entry.targetVisible = true;
            count++;
        }
        if ((preview || chat) && count == 0 && entries.isEmpty() && mc != null && mc.player != null) {
            HudActionRegistry.Snapshot sample = new HudActionRegistry.Snapshot("preview:elytra", "Elytra", "", "R", "",
                    new ItemStack(Items.ELYTRA), true, true, false, false, 0.0f);
            Entry entry = entries.computeIfAbsent(sample.id(), Entry::new);
            entry.snapshot = sample;
            entry.targetVisible = true;
        }

        TextRenderer font = BuiltinFontCatalog.INTER_REGULAR.renderer(textRenderer != null ? textRenderer : TextRenderer.get());
        if (font == null) font = TextRenderer.get();
        font.beginSize(KEY_FONT_SIZE);
        try {
            for (Entry entry : entries.values()) {
                if (entry.snapshot != null) {
                    String bind = bindLabel(entry.snapshot.bind());
                    entry.key = bind;
                    entry.w = Math.max(KEY_X + 8.0f, KEY_X + (float) font.getWidth(bind, false) + KEY_RIGHT);
                }
            }
        } finally {
            font.end();
        }

        List<Entry> active = new ArrayList<>();
        for (Entry entry : entries.values()) {
            if (entry.targetVisible) active.add(entry);
        }
        int perRow = Math.max(1, columns.get());
        int rows = (active.size() + perRow - 1) / perRow;
        float[] rowWidths = new float[rows];
        for (int i = 0; i < active.size(); i++) {
            int row = i / perRow;
            rowWidths[row] += active.get(i).w + (i % perRow == 0 ? 0 : CARD_GAP);
        }
        float maxWidth = 0.0f;
        for (float rowWidth : rowWidths) maxWidth = Math.max(maxWidth, rowWidth);
        float targetHeight = rows == 0 ? 0.0f : (rows - 1) * ROW_STEP + CARD_HEIGHT;
        float[] nextX = new float[rows];
        for (int row = 0; row < rows; row++) nextX[row] = (maxWidth - rowWidths[row]) * 0.5f;
        for (int i = 0; i < active.size(); i++) {
            Entry entry = active.get(i);
            int row = i / perRow;
            entry.moveTo(nextX[row], row * ROW_STEP);
            nextX[row] += entry.w + CARD_GAP;
        }

        visibilityAnim = HudRenderUtil.animateVisibility(visibilityAnim, !active.isEmpty());
        for (Entry entry : entries.values()) {
            entry.advance(dt);
            boolean hot = entry.targetVisible && entry.snapshot != null
                    && (entry.snapshot.aware() || entry.snapshot.inProgress());
            entry.heat = ScalarInterpolation.stepByRateIeee(entry.heat, hot ? 1.0f : 0.0f, dt, 10.0f);
            entry.updateRenderGeometry();
        }
        entries.values().removeIf(entry -> !entry.targetVisible && entry.progress <= FADE_EPSILON);
        for (Entry entry : entries.values()) {
            if (entry.snapshot != null && entry.renderAlpha > FADE_EPSILON) drawn.add(entry);
        }

        layoutW = maxWidth;
        layoutH = targetHeight;
        for (Entry entry : drawn) {
            layoutW = Math.max(layoutW, entry.x + entry.w);
            layoutH = Math.max(layoutH, entry.y + CARD_HEIGHT);
        }
        float contentW = widthTween.update(layoutW, dt);
        float contentH = heightTween.update(layoutH, dt);
        float baseScale = BASE_LAYOUT_SCALE * scale.get().floatValue();
        width = contentW * baseScale;
        height = contentH * baseScale;
        if (drawn.isEmpty() && visibilityAnim <= FADE_EPSILON) {
            width = height = 0.0f;
            return;
        }
        float widgetScale = Math.max(0.001f, HudRenderUtil.visibilityScale(visibilityAnim));
        drawnScale = baseScale * widgetScale;
        // The entire JS tree and Java ItemStacks use this same pivot and scale.
        drawnX = x + (width - layoutW * drawnScale) * 0.5f;
        drawnY = y + (height - layoutH * drawnScale) * 0.5f;
        if (drawn.isEmpty()) return;

        float mx = 0.0f;
        float my = 0.0f;
        if (chat && mc.mouseHandler != null) {
            float uiScale = HudScale.scale(mc.getWindow().getWidth(), mc.getWindow().getHeight());
            mx = HudScale.toVirtual((float) combatant.client.input.MousePosition.xpos(mc), uiScale);
            my = HudScale.toVirtual((float) combatant.client.input.MousePosition.ypos(mc), uiScale);
        }
        int hovered = chat ? hoveredCard(mx, my) : -1;
        UiScriptModule script = ensureModule();
        if (script == null) return;
        TextRenderer fallback = textRenderer != null ? textRenderer : TextRenderer.get();
        for (int i = 0; i < drawn.size(); i++) {
            Entry entry = drawn.get(i);
            LinkedHashMap<String, Object> props = buildProps(entry, chat && hovered == i, chat);
            UiRuntime baked = runtime.bake(moduleHandle, script, entry.id, signature(props),
                    entry.w, CARD_HEIGHT, fallback, 0, 0, entry.w, CARD_HEIGHT, () -> props,
                    () -> cardPatches(entry), () -> cardBounds(entry));
            if (baked != null) {
                baked.render(new UiRenderContext(renderer, fallback, graphics, tickDelta, UiProjectionMode.CURRENT)
                        .at(drawnX + entry.renderX * drawnScale, drawnY + entry.renderY * drawnScale,
                                drawnScale * entry.cardScale).multiplyAlpha(entry.renderAlpha));
            }
        }
        for (int i = 0; i < drawn.size(); i++) {
            Entry entry = drawn.get(i);
            if (chat && hovered == i) continue;
            ItemStack icon = entry.snapshot.stack();
            if ((icon == null || icon.isEmpty()) && bursts.containsKey(entry.id)) icon = bursts.get(entry.id).stack;
            if (icon == null || icon.isEmpty()) continue;
            ItemStack stack = icon.copy();
            stack.setCount(1);
            foregroundItems.add(new ItemTask(stack, drawnX + (entry.renderX + 3.0f * entry.cardScale) * drawnScale,
                    drawnY + (entry.renderY + 4.0f * entry.cardScale) * drawnScale,
                    ICON_SCALE * entry.cardScale * drawnScale,
                    entry.renderAlpha * (visibleActions.selected(entry.id) ? 1.0f : 0.35f)));
        }
        foregroundReady = true;
    }

    @Override
    public void renderEngineForeground(UiDrawContext renderer, TextRenderer font, GuiGraphicsExtractor graphics,
                                       float tickDelta, int screenW, int screenH) {
        if (foregroundReady) {
            int seed = 0;
            for (ItemTask task : foregroundItems) {
                double prior = renderer.colorOpacity();
                renderer.colorOpacity(prior * task.alpha());
                try {
                    CombatantRenderSystem.ui().drawContext().submit(UiItemComponent.at(task.stack(), task.x(), task.y(), task.scale(), seed++, UiItemComponent.ITEM_OVERLAY_NONE, null));
                } finally {
                    renderer.colorOpacity(prior);
                }
            }
        }
        foregroundItems.clear();
        foregroundReady = false;
    }

    @Override
    public boolean isMouseOverInteractive(float mx, float my) {
        return ClientScreen.current() instanceof ChatScreen && hoveredCard(mx, my) >= 0;
    }

    @Override
    public boolean onMouseClicked(float mx, float my, int button) {
        if (!(ClientScreen.current() instanceof ChatScreen) || button != combatant.client.input.InputKeys.MOUSE_LEFT) return false;
        int index = hoveredCard(mx, my);
        if (index < 0) return false;
        Entry entry = drawn.get(index);
        if (entry.id.startsWith("preview:")) return false;
        if (!hit(mx, my, drawnX + entry.x * drawnScale,
                drawnY + entry.y * drawnScale, ICON_AREA * drawnScale, CARD_HEIGHT * drawnScale)) return false;
        visibleActions.setSelected(entry.id, !visibleActions.selected(entry.id));
        combatant.client.config.ConfigSerializer.requestSave(this);
        return true;
    }

    private int hoveredCard(float mx, float my) {
        for (int i = 0; i < drawn.size(); i++) {
            Entry entry = drawn.get(i);
            if (hit(mx, my, drawnX + entry.x * drawnScale, drawnY + entry.y * drawnScale,
                    entry.w * drawnScale, CARD_HEIGHT * drawnScale)) return i;
        }
        return -1;
    }

    private static boolean hit(float mx, float my, float x, float y, float w, float h) {
        return mx >= x && my >= y && mx <= x + w && my <= y + h;
    }

    private UiScriptModule ensureModule() {
        if (mc == null || mc.getResourceManager() == null) return null;
        HudScriptLayouts.pollReloadCombo(mc);
        if (moduleHandle.consumeChanged()) runtime.reset();
        if (!moduleHandle.ensureLoaded(mc.getResourceManager())) {
            HudScriptLayouts.reportLoadError(moduleHandle);
            return null;
        }
        moduleHandle.consumeChanged();
        return moduleHandle.module();
    }

    private LinkedHashMap<String, Object> buildProps(Entry entry, boolean selected, boolean chat) {
        LinkedHashMap<String, Object> props = new LinkedHashMap<>();
        props.put("width", entry.w);
        props.put("height", CARD_HEIGHT);
        props.put("blur", blur.get());
        props.put("materialMode", HudMaterialChoice.shaderMode(surfaceMaterial.get()));
        props.put("chat", chat);
        props.put("hovered", selected ? 0 : -1);
        props.put("retained", true);
        Themes.Theme theme = Theme.theme();
        float mix = themeMix.get() / 100.0f;
        LinkedHashMap<String, Object> palette = new LinkedHashMap<>();
        palette.put("bgTop", hex(HudRenderUtil.setAlpha(HudRenderUtil.mixColor(theme.windowBg(), theme.accent(), 0.06f * mix), bgAlpha.get())));
        palette.put("bgBottom", hex(HudRenderUtil.setAlpha(theme.surface(), bgAlpha.get())));
        palette.put("stroke", hex(HudRenderUtil.setAlpha(theme.windowStroke(), 160)));
        palette.put("text", hex(theme.textPrimary()));
        palette.put("accent", hex(theme.accent()));
        props.put("palette", palette);
        ArrayList<Map<String, Object>> cards = new ArrayList<>();
        {
            HudActionRegistry.Snapshot state = entry.snapshot;
            LinkedHashMap<String, Object> card = new LinkedHashMap<>();
            card.put("key", entry.id);
            card.put("bind", entry.key);
            card.put("x", 0.0f);
            card.put("y", 0.0f);
            card.put("w", entry.w);
            card.put("h", CARD_HEIGHT);
            card.put("scale", 1.0f);
            card.put("alpha", 1.0f);
            card.put("available", state.available());
            card.put("aware", state.aware());
            card.put("heat", entry.heat);
            card.put("active", state.active());
            card.put("inProgress", state.inProgress());
            card.put("progress", state.progress());
            card.put("cooldown", state.cooldown());
            card.put("visible", visibleActions.selected(entry.id));
            cards.add(card);
        }
        props.put("items", cards.toArray());
        return props;
    }

    private long signature(Map<String, Object> props) {
        Map<String, Object> structure = new LinkedHashMap<>(props);
        Object[] items = (Object[]) props.get("items");
        Map<?, ?> card = (Map<?, ?>) items[0];
        structure.put("items", Map.of("key", card.get("key"), "bind", card.get("bind"),
                "available", card.get("available"), "visible", card.get("visible")));
        return CachedUiScriptRuntime.signature(structure);
    }

    private Map<String, Map<String, Object>> cardPatches(Entry entry) {
        float panelAlpha = visibleActions.selected(entry.id) ? 1.0f : 0.38f;
        int accent = Theme.theme().accent();
        float hot = Math.max(0, Math.min(1, entry.heat));
        boolean consuming = entry.snapshot.inProgress();
        return Map.of(
                "0:aware", Map.of("startColor", alphaColor(accent, 0.12f * hot * panelAlpha),
                        "endColor", alphaColor(accent, 0.018f * hot * panelAlpha)),
                "0:consume-overlay", Map.of("fill", alphaColor(accent, consuming ? 0.13f * panelAlpha : 0)),
                "0:cooldown-fill", Map.of("fill", alphaColor(0xFF101010,
                        !consuming && entry.snapshot.cooldown() > 0 ? 0.3f * panelAlpha : 0)));
    }

    private Map<String, UiBounds> cardBounds(Entry entry) {
        float remaining = Math.max(0, Math.min(1, 1 - entry.snapshot.progress()));
        float cooldown = Math.max(0, Math.min(1, entry.snapshot.cooldown()));
        return Map.of(
                "0:consume-overlay", new UiBounds(0.6f, CARD_HEIGHT * (1 - remaining) + 0.5f,
                        14.8f, Math.max(0, CARD_HEIGHT * remaining - 1)),
                "0:cooldown-fill", new UiBounds(0.7f, CARD_HEIGHT * (1 - cooldown),
                        14.6f, Math.max(0, CARD_HEIGHT * cooldown - 0.7f)));
    }

    private static String alphaColor(int argb, float multiplier) {
        return hex((argb & 0xFFFFFF) | (Math.round((argb >>> 24) * Math.max(0, Math.min(1, multiplier))) << 24));
    }

    private static boolean unbound(String bind) { return bind == null || bind.isBlank() || "NONE".equalsIgnoreCase(bind); }
    private static String bindLabel(String bind) { return unbound(bind) ? "—" : bind; }
    private static String hex(int rgba) { return UiScriptColor.hex(rgba); }

    private static final class ActionToggles extends FlagSetValue<BooleanGroupValue.Member> {
        private final Map<String, BooleanGroupValue.Member> byId = new LinkedHashMap<>();

        ActionToggles(String name) {
            super(name, List.of());
        }

        boolean selected(String id) {
            BooleanGroupValue.Member member = byId.get(id);
            return member != null && get(member);
        }

        void setSelected(String id, boolean selected) {
            BooleanGroupValue.Member member = byId.get(id);
            if (member != null) set(member, selected);
        }

        void sync(Set<String> ids) {
            List<BooleanGroupValue.Member> nextMembers = new ArrayList<>();
            Set<String> present = new java.util.LinkedHashSet<>();
            for (BooleanGroupValue.Member member : members()) {
                if (!ids.contains(member.settingId())) continue;
                present.add(member.settingId());
                nextMembers.add(member);
            }
            for (String id : ids) {
                if (present.add(id)) nextMembers.add(BooleanGroupValue.Member.of(id, true));
            }
            boolean[] configured = new boolean[nextMembers.size()];
            Map<String, BooleanGroupValue.Member> previous = new LinkedHashMap<>(byId);
            for (int i = 0; i < nextMembers.size(); i++) {
                BooleanGroupValue.Member member = nextMembers.get(i);
                BooleanGroupValue.Member old = previous.get(member.settingId());
                configured[i] = old != null ? configured(old) : member.defaultEnabled();
            }
            replaceMembers(nextMembers, configured);
            rebuildIndex();
        }

        private void rebuildIndex() {
            byId.clear();
            for (BooleanGroupValue.Member member : members()) byId.put(member.settingId(), member);
        }

        @Override public LoadResult fromJson(Object json) {
            if (!(json instanceof Map<?, ?> map)) return LoadResult.ignored();
            List<BooleanGroupValue.Member> members = new ArrayList<>();
            List<Boolean> values = new ArrayList<>();
            for (var item : map.entrySet()) {
                if (!(item.getKey() instanceof String key) || key.length() >= 160 || key.indexOf(':') <= 0) continue;
                if (!(item.getValue() instanceof Boolean enabled)) {
                    return LoadResult.invalid(combatant.client.config.model.Reason.of("value.invalid_member", getName(), key));
                }
                members.add(BooleanGroupValue.Member.of(key, enabled));
                values.add(enabled);
            }
            boolean[] configured = new boolean[values.size()];
            for (int i = 0; i < values.size(); i++) configured[i] = values.get(i);
            LoadResult result = replaceMembersOnLoad(members, configured);
            rebuildIndex();
            return result;
        }
    }

    private static final class Entry {
        final String id;
        HudActionRegistry.Snapshot snapshot;
        String key = "";
        float x, y, w;
        float heat;
        float progress;
        float cardScale;
        float renderX, renderY, renderW, renderH, renderAlpha;
        float moveFromX, moveFromY, moveTargetX, moveTargetY;
        float moveElapsed = MOVE_SECONDS;
        boolean positioned;
        boolean targetVisible;

        Entry(String id) { this.id = id; }

        void moveTo(float destX, float destY) {
            if (!positioned) {
                x = moveTargetX = destX;
                y = moveTargetY = destY;
                positioned = true;
                return;
            }
            if (Math.abs(moveTargetX - destX) < 0.01f && Math.abs(moveTargetY - destY) < 0.01f) return;
            moveFromX = x;
            moveFromY = y;
            moveTargetX = destX;
            moveTargetY = destY;
            moveElapsed = 0.0f;
        }

        void advance(float dt) {
            progress = ScalarInterpolation.clampUnitIeee(progress + dt / (targetVisible ? ENTER_SECONDS : -EXIT_SECONDS));
            moveElapsed = Math.min(MOVE_SECONDS, moveElapsed + dt);
            float move = Easing.IN_OUT_CUBIC.applyClampedIeee(moveElapsed / MOVE_SECONDS);
            x = ScalarInterpolation.lerpClampedNativePrecision(moveFromX, moveTargetX, move);
            y = ScalarInterpolation.lerpClampedNativePrecision(moveFromY, moveTargetY, move);
            if (moveElapsed >= MOVE_SECONDS) {
                x = moveTargetX;
                y = moveTargetY;
            }
        }

        void updateRenderGeometry() {
            // Overshooting entry scale, shrinking exit scale and vertical travel
            // share the same progress; Java item icons use these exact bounds.
            float eased = targetVisible
                    ? Easing.OUT_BACK.applyBackClampedIeee(progress, 1.25f)
                    : Easing.IN_OUT_CUBIC.applyClampedIeee(progress);
            cardScale = Math.max(0.0f, 0.78f + 0.22f * eased);
            renderW = w * cardScale;
            renderH = CARD_HEIGHT * cardScale;
            renderX = x + (w - renderW) * 0.5f;
            renderY = y + (CARD_HEIGHT - renderH) * 0.5f
                    + (1.0f - Easing.OUT_CUBIC.applyClampedIeee(progress)) * 7.0f;
            renderAlpha = Easing.IN_OUT_CUBIC.applyClampedIeee(progress);
        }
    }

    private static final class DimensionTween {
        private float from;
        private float target;
        private float current;
        private float elapsed = MOVE_SECONDS;
        private boolean initialized;

        float update(float nextTarget, float dt) {
            if (!initialized) {
                initialized = true;
                from = target = current = nextTarget;
                return current;
            }
            if (Math.abs(target - nextTarget) > 0.01f) {
                from = current;
                target = nextTarget;
                elapsed = 0.0f;
            }
            elapsed = Math.min(MOVE_SECONDS, elapsed + dt);
            current = ScalarInterpolation.lerpClampedNativePrecision(from, target,
                    Easing.IN_OUT_CUBIC.applyClampedIeee(elapsed / MOVE_SECONDS));
            return current;
        }
    }

    private static final class Burst {
        final ItemStack stack;
        float remaining;
        Burst(ItemStack stack, float remaining) { this.stack = stack; this.remaining = remaining; }
    }

    private record ItemTask(ItemStack stack, float x, float y, float scale, float alpha) {}
}
