/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.nondraggable.impl;

import combatant.client.config.SettingDef;
import combatant.client.config.common.CommonSettingSchemas;
import combatant.client.config.values.*;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.features.gui.hud.AbstractHudElement;
import combatant.client.features.gui.hud.HudClimateSurface;
import combatant.client.features.gui.hud.HudElementRegister;
import combatant.client.features.gui.hud.HudGlassSettings;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.gui.hud.draggable.impl.HudMaterialChoice;
import combatant.client.features.gui.preview.api.HudPreviewCanvas;
import combatant.client.features.gui.preview.api.PreviewCatalog;
import combatant.client.mixins.accessors.PlayerInventoryAccessor;
import combatant.client.render.engine.animation.AnimationUtility;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.math.ColorMath;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiItemComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.ui.material.UiGlassOpticsSpec;
import combatant.client.render.engine.ui.material.UiGlassVisual;
import combatant.client.render.engine.ui.material.UiIceMaterialSpec;
import combatant.client.runtime.RuntimeGate;
import combatant.client.util.player.inventory.InventorySlotLocks;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;

import static combatant.client.features.theme.Theme.theme;

@HudElementRegister(order = 30)
public final class CustomHotbar extends AbstractHudElement {

    private static final UiGlassOpticsSpec HOTBAR_GLASS = UiGlassOpticsSpec.LIQUID
            .withRefraction(0.0045f).withBevel(0.12f, 0.023f)
            .withInteractionStrength(0f).withChromaticAberration(0f)
            .withCleanReveal(0.0f).withShapeDeformation(false)
            .withSurfaceRoughness(0.12f).withReactiveCoating(0.20f);
    private static final float RADIUS = 6.0f;
    private static final float DIVIDER_WIDTH_PX = 1.05f;
    private static final float DIVIDER_HEIGHT = 11.0f;
    private static final float SELECT_STROKE_PX = 1.45f;
    private static final float SELECT_STROKE_SOFTNESS = 0.85f;
    private static final float SELECT_FILL_ALPHA = 0.16f;
    private static final int ITEM_Y_OFFSET = 2;
    private static final int ITEM_Y_OFFSET_SELECTED = 0;
    private static final float SLOT_STEP = 20.0f;
    private static final float SELECT_SLOT_STEP = SLOT_STEP;
    private static final float SELECT_ANIMATION_MS = 145.0f;
    private static final float SELECT_ANIMATION_MIN_PROGRESS = 0.015f;
    private static int animatedSelectedSlot = -1;
    private static float selectionStartSlot = 0.0f;
    private static float selectionTargetSlot = 0.0f;
    private static long selectionAnimStartMs = 0L;
    public static final CustomHotbar INSTANCE = new CustomHotbar();
    private final EnumValue<OffHandMode> offHandMode =
            new EnumValue<>("offhand_mode", OffHandMode.MERGED, OffHandMode.values());
    private final RGBColorValue selectColor =
            new RGBColorValue("select_color", "#2F6277");
    private final RGBColorValue dividerColor =
            new RGBColorValue("divider_color", "#C13434");
    private final BooleanValue customSelectColor =
            new BooleanValue("custom_select_color", false);
    private final BooleanValue customDividerColor =
            new BooleanValue("custom_divider_color", false);
    private final NumberValue<Integer> accentAlpha =
            new NumberValue<>("accent_alpha", 255, 0, 255);
    private final ModeValue surfaceMaterial = new ModeValue("surface_material", "Default", HudMaterialChoice.OPTIONS);
    private final HudGlassSettings glassSettings = new HudGlassSettings("hotbar", HOTBAR_GLASS);
    private final BooleanValue environmentalEffects = new BooleanValue("environmental_effects", true);
    private CustomHotbar() {
        super("vanilla_hotbar", "Hotbar", "hud.static.vanilla_hotbar.description", true);
    }

    public static CustomHotbar get() {
        return INSTANCE;
    }

    @Override
    public PreviewCatalog.Definition<Integer, HudPreviewCanvas> previewDefinition() {
        return PreviewCatalog.definition(
                new PreviewCatalog.Id(PreviewCatalog.Surface.HUD, getId()), HudPreviewCanvas.class,
                frame -> PreviewCatalog.Availability.READY,
                frame -> 4,
                (canvas, slot) -> drawBackground(canvas.renderer(),
                        canvas.guiWidth() * 0.5f, canvas.guiHeight(), canvas.guiScale(),
                        new HotbarSelection(slot, slot, slot, 1f), true), PreviewCatalog.PreviewSpace.FRAMEBUFFER);
    }

    public static void renderBackground(UiDrawContext r2d, Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null) return;
        CustomHotbar bm = CustomHotbar.get();
        if (!bm.isHudHotbarEnabled()) return;

        float s = (float) mc.getWindow().getGuiScale();
        float i = mc.getWindow().getGuiScaledWidth() / 2f;
        float h = mc.getWindow().getGuiScaledHeight();
        int selected = getSelectedSlot(player);
        HotbarSelection selection = updateSelectionAnimation(selected);
        boolean hasOffhand = !player.getOffhandItem().isEmpty();
        drawBackground(r2d, i, h, s, selection, hasOffhand);
    }

    private static void drawBackground(UiDrawContext r2d, float i, float h, float s,
                                       HotbarSelection selection, boolean hasOffhand) {
        CustomHotbar bm = CustomHotbar.get();
        float baseY = h - 22f;

        int accentAlpha = bm.getHotbarAccentAlpha();
        int dividerColor = ColorMath.premultiplyAlpha(bm.getHotbarDividerRgb(), accentAlpha);
        SelectionGradient selectionGradient = bm.getHotbarSelectionGradient(accentAlpha);

        if (!hasOffhand) {
            drawGlass((i - 90f) * s, baseY * s, 180f * s, 20f * s, RADIUS * s);
        } else if (getOffHandMode() == OffHandMode.MERGED) {
            drawGlass((i - 111f) * s, baseY * s, 201f * s, 20f * s, RADIUS * s);
            float divX = (i - 91f) * s;
            float divY = (baseY + (20f - DIVIDER_HEIGHT) * 0.5f) * s;
            CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(divX, divY, DIVIDER_WIDTH_PX, DIVIDER_HEIGHT * s, dividerColor));
        } else {
            drawGlass((i - 90f) * s, baseY * s, 180f * s, 20f * s, RADIUS * s);
            drawGlass((i - 112.5f) * s, baseY * s, 20f * s, 20f * s, RADIUS * s);
        }

        float selX = (i - 88f + selection.visualSlot() * SELECT_SLOT_STEP) * s;
        float selY = (baseY + 1.5f) * s;
        drawSelectionStroke(
                r2d,
                selX,
                selY,
                17f * s,
                17f * s,
                s,
                selectionGradient.startArgb(),
                selectionGradient.endArgb(),
                selectionGradient.angleDeg()
        );
    }

    private static void drawSelectionStroke(UiDrawContext r2d,
                                            float x,
                                            float y,
                                            float w,
                                            float h,
                                            float scale,
                                            int startArgb,
                                            int endArgb,
                                            float gradientAngleDeg) {
        if (r2d == null) return;
        float radius = Math.max(3.0f * scale, Math.min(w, h) * 0.22f);
        float thickness = Math.max(1.15f, SELECT_STROKE_PX * Math.min(scale, 1.35f));
        float softness = SELECT_STROKE_SOFTNESS * Math.min(scale, 1.25f);
        int fillStart = HudRenderUtil.scaleAlpha(startArgb, SELECT_FILL_ALPHA);
        int fillEnd = HudRenderUtil.scaleAlpha(endArgb, SELECT_FILL_ALPHA * 0.82f);
        r2d.submit(UiBoxComponent.roundedRectGradient(x, y, w, h, radius, softness, fillStart, fillEnd, gradientAngleDeg));

        float t = (Util.getMillis() % 2200L) / 2200.0f;
        r2d.submit(UiBoxComponent.roundedRectStrokeAngularGradient(
                x,
                y,
                w,
                h,
                radius,
                softness,
                thickness,
                startArgb,
                endArgb,
                t
        ));
        int halo = HudRenderUtil.scaleAlpha(HudRenderUtil.mixColor(startArgb, endArgb, 0.5f), 0.22f);
        r2d.submit(UiBoxComponent.roundedRectStroke(x, y, w, h, radius, softness + 0.4f, thickness + 0.55f, halo));
    }

    public static void renderItems(GuiGraphicsExtractor ctx, DeltaTracker tickCounter, Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null) return;
        CustomHotbar bm = CustomHotbar.get();
        if (bm == null || !bm.isHudHotbarEnabled()) return;

        int i = mc.getWindow().getGuiScaledWidth() / 2;
        int baseY = mc.getWindow().getGuiScaledHeight() - 22;

        int selected = getSelectedSlot(player);
        HotbarSelection selection = updateSelectionAnimation(selected);

        int seed = 1;

        // Offhand item with compact side positioning.
        ItemStack offhand = player.getOffhandItem();
        if (!offhand.isEmpty()) {
            int x = (getOffHandMode() == OffHandMode.MERGED) ? (i - 109) : (i - 111);
            renderHotbarItem(ctx, tickCounter, player, offhand, x, baseY + ITEM_Y_OFFSET, seed++);
            if (InventorySlotLocks.isLocked(InventorySlotLocks.OFFHAND)) {
                InventorySlotLocks.renderLockOverlay(ctx, x, baseY + ITEM_Y_OFFSET);
            }
        }

        // 9 slots
        for (int slot = 0; slot < 9; slot++) {
            double x = i - 90.0 + slot * SLOT_STEP + 2.0;
            double y = baseY + animatedItemYOffset(slot, selection);

            ItemStack stack = player.getInventory().getItem(slot);
            renderHotbarItem(ctx, tickCounter, player, stack, x, y, seed++);
            if (InventorySlotLocks.isLocked(slot)) {
                InventorySlotLocks.renderLockOverlay(ctx, (int) Math.round(x), (int) Math.round(y));
            }
        }
    }

    private static HotbarSelection updateSelectionAnimation(int selectedSlot) {
        long now = Util.getMillis();
        selectedSlot = clampSlot(selectedSlot);

        if (animatedSelectedSlot < 0) {
            animatedSelectedSlot = selectedSlot;
            selectionStartSlot = selectedSlot;
            selectionTargetSlot = selectedSlot;
            selectionAnimStartMs = now;
            return new HotbarSelection(selectedSlot, selectedSlot, selectedSlot, 1.0f);
        }

        float visualSlot = currentVisualSelectedSlot(now);
        if (selectedSlot != animatedSelectedSlot) {
            selectionStartSlot = visualSlot;
            selectionTargetSlot = selectedSlot;
            selectionAnimStartMs = now;
            animatedSelectedSlot = selectedSlot;
        }

        float progress = selectionProgress(now);
        float eased = AnimationUtility.easeOutCubic(progress);
        visualSlot = AnimationUtility.lerp(selectionStartSlot, selectionTargetSlot, eased);

        return new HotbarSelection(visualSlot, selectionStartSlot, selectionTargetSlot, eased);
    }

    private static float animatedItemYOffset(int slot, HotbarSelection selection) {
        float lift = selection.liftFor(slot);
        return AnimationUtility.lerp(ITEM_Y_OFFSET, ITEM_Y_OFFSET_SELECTED, lift);
    }

    private static float currentVisualSelectedSlot(long now) {
        float progress = selectionProgress(now);
        float eased = AnimationUtility.easeOutCubic(progress);
        return AnimationUtility.lerp(selectionStartSlot, selectionTargetSlot, eased);
    }

    private static float selectionProgress(long now) {
        float elapsed = Math.max(0.0f, (float) (now - selectionAnimStartMs));
        if (SELECT_ANIMATION_MS <= 0.0f) return 1.0f;
        return AnimationUtility.clamp01(elapsed / SELECT_ANIMATION_MS);
    }

    private static int clampSlot(int slot) {
        if (slot < 0) return 0;
        if (slot > 8) return 8;
        return slot;
    }

    private static void renderHotbarItem(GuiGraphicsExtractor ctx,
                                         DeltaTracker tickCounter,
                                         LocalPlayer player,
                                         ItemStack stack,
                                         double x, double y,
                                         int seed) {
        if (stack.isEmpty()) return;

        // vanilla bobbing animation (InGameHud#renderHotbarItem)
        float f = (float) stack.getPopTime() - tickCounter.getGameTimeDeltaPartialTick(false);
        if (f > 0.0F) {
            float g = 1.0F + f / 5.0F;
            CombatantRenderSystem.ui().drawContext().submit(UiItemComponent.pivot(
                    stack,
                    x,
                    y,
                    1.0f / g,
                    (g + 1.0f) / 2.0f,
                    8.0f,
                    12.0f,
                    seed,
                    UiItemComponent.ITEM_OVERLAY_NONE,
                    null
            ));
            CombatantRenderSystem.ui().drawContext().submit(UiItemComponent.overlay(stack, x, y, 1.0f, UiItemComponent.ITEM_OVERLAY_ALL, null));
        } else {
            CombatantRenderSystem.ui().drawContext().submit(UiItemComponent.at(stack, x, y, 1.0f, seed, UiItemComponent.ITEM_OVERLAY_ALL, null));
        }
    }

    private static int getSelectedSlot(LocalPlayer player) {
        return ((PlayerInventoryAccessor) player.getInventory()).combatant$getSelectedSlot();
    }

    private static OffHandMode getOffHandMode() {
        CustomHotbar bm = CustomHotbar.get();
        if (bm == null) return OffHandMode.MERGED;
        return bm.getHotbarOffHandMode();
    }

    private static void drawGlass(float x, float y, float w, float h, float radius) {
        float glassScale = RADIUS <= 0.0f ? 1.0f : radius / RADIUS;
        CustomHotbar config = get();
        String selected = config.surfaceMaterial.get();
        UiGlassVisual visual = "Ice".equals(selected)
                ? UiGlassVisual.ice(UiIceMaterialSpec.LIGHT)
                : HudClimateSurface.glassVisual(config.environmentalEffects.get());
        HudRenderUtil.drawReactiveGlass(x, y, w, h, radius, glassScale, false,
                1f, 1f, null, config.glassSettings.apply(HOTBAR_GLASS), false, 0f, 0f, visual);
        HudMaterialChoice.drawGlassOverlay(CombatantRenderSystem.ui().drawContext(), selected,
                x, y, w, h, radius, radius, radius, radius,
                HudRenderUtil.glassBackground(), theme().accentSoft());
    }

    private static int withSelectorAlpha(int argb, int alpha) {
        int sourceAlpha = (argb >>> 24) & 0xFF;
        int outAlpha = Math.round(sourceAlpha * (clampAlpha(alpha) / 255.0f));
        return ColorMath.premultiplyAlpha(argb & 0x00FFFFFF, outAlpha);
    }

    private static int clampAlpha(int alpha) {
        if (alpha < 0) return 0;
        if (alpha > 255) return 255;
        return alpha;
    }

    private static int premultiply(int argb) {
        return ColorMath.premultiplyAlpha(argb & 0x00FFFFFF, (argb >>> 24) & 0xFF);
    }

    @Override
    protected void defineSettings(List<SettingDef> defs) {
        defs.add(SettingDef.mode(offHandMode));
        glassSettings.addSettings(defs);
        defs.add(SettingDef.mode(surfaceMaterial).common(CommonSettingSchemas.HUD_SURFACE_MATERIAL));
        defs.add(SettingDef.bool(environmentalEffects).common("setting.common.environmental_effects"));
        defs.add(SettingDef.bool(customSelectColor));
        defs.add(SettingDef.colorNoAlpha(selectColor).visibleWhen(customSelectColor::get));
        defs.add(SettingDef.bool(customDividerColor));
        defs.add(SettingDef.colorNoAlpha(dividerColor).visibleWhen(customDividerColor::get));
        defs.add(SettingDef.number(accentAlpha));
    }

    @Override
    public void collectRenderPrewarm(RenderPrewarmCollectEvent event) {
        super.collectRenderPrewarm(event);
        HudMaterialChoice.collectPrewarm(event, surfaceMaterial.get());
        if (environmentalEffects.get()) HudClimateSurface.declarePrewarm(event);
    }

    public boolean isHudHotbarEnabled() {
        return !RuntimeGate.isPanic() && isEnabled();
    }

    public OffHandMode getHotbarOffHandMode() {
        return offHandMode.get();
    }

    /** Compatibility accessors: the hotbar body is always a glass surface. */
    public int getHotbarBgArgb() {
        return HudRenderUtil.glassBackground();
    }

    public int getHotbarBgRgb() {
        return HudRenderUtil.glassBackgroundRgb();
    }

    public int getHotbarBgAlpha() {
        return (HudRenderUtil.glassBackground() >>> 24) & 0xFF;
    }

    public int getHotbarSelectRgb() {
        if (!customSelectColor.get()) {
            return theme().accent() & 0x00FFFFFF;
        }
        return selectColor.getArgb() & 0x00FFFFFF;
    }

    public int getHotbarSelectEndRgb() {
        if (!customSelectColor.get()) {
            return HudRenderUtil.mixColor(theme().accentSoft(), theme().textPrimary(), 0.18f) & 0x00FFFFFF;
        }
        return HudRenderUtil.mixColor(selectColor.getArgb(), 0xFFFFFFFF, 0.24f) & 0x00FFFFFF;
    }

    public int getHotbarDividerRgb() {
        if (!customDividerColor.get()) {
            return HudRenderUtil.mixColor(theme().windowStroke(), theme().textMuted(), 0.32f) & 0x00FFFFFF;
        }
        return dividerColor.getArgb() & 0x00FFFFFF;
    }

    public int getHotbarAccentAlpha() {
        int v = accentAlpha.get();
        if (v < 0) return 0;
        if (v > 255) return 255;
        return v;
    }

    public float getHotbarAccentAlphaFactor() {
        return getHotbarAccentAlpha() / 255f;
    }

    public boolean isHotbarBlurEnabled() {
        return false;
    }

    public boolean isHotbarGlassEnabled() {
        return isHudHotbarEnabled();
    }

    public int getHotbarBlurAlpha() {
        return 255;
    }

    private SelectionGradient getHotbarSelectionGradient(int alpha) {
        int a = clampAlpha(alpha);
        if (customSelectColor.get()) {
            int start = ColorMath.premultiplyAlpha(getHotbarSelectRgb(), a);
            int end = ColorMath.premultiplyAlpha(getHotbarSelectEndRgb(), a);
            return new SelectionGradient(start, end, 90.0f);
        }

        HudRenderUtil.ThemeGradient gradient = HudRenderUtil.themeSelectionGradient(a);
        return new SelectionGradient(
                premultiply(gradient.start()),
                premultiply(gradient.end()),
                gradient.angleDeg()
        );
    }

    public enum OffHandMode implements EnumValue.IdProvider {
        MERGED("merged"),
        SEPARATELY("separately");

        private final String id;

        OffHandMode(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    private record HotbarSelection(float visualSlot, int startSlot, int targetSlot, float progress) {
        private HotbarSelection(float visualSlot, float startSlot, float targetSlot, float progress) {
            this(
                    visualSlot,
                    clampSlot(Math.round(startSlot)),
                    clampSlot(Math.round(targetSlot)),
                    AnimationUtility.clamp01(progress)
            );
        }

        private float liftFor(int slot) {
            if (startSlot == targetSlot) {
                return slot == targetSlot ? 1.0f : 0.0f;
            }
            if (slot == startSlot) {
                return 1.0f - progress;
            }
            if (slot == targetSlot) {
                return Math.max(progress, SELECT_ANIMATION_MIN_PROGRESS);
            }
            return 0.0f;
        }
    }

    private record SelectionGradient(int startArgb, int endArgb, float angleDeg) {
    }

}
