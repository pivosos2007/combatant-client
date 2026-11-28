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
import combatant.client.features.module.modules.visuals.ItemHighlight;
import combatant.client.render.engine.animation.AnimationUtility;
import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.core.RenderFrameContext;
import net.minecraft.world.InteractionHand;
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
    private static final float SLOT_STEP = 20.0f;
    private static final HotbarItemMotion MOTION = new HotbarItemMotion();
    private static LocalPlayer motionPlayer;
    private static long motionFrame = Long.MIN_VALUE;
    private static long motionNanos;
    private static float visualSlot;
    public static final CustomHotbar INSTANCE = new CustomHotbar();
    private final BooleanValue itemAnimation = new BooleanValue("item_animation", true);
    private final NumberValue<Integer> itemTilt = new NumberValue<>("item_tilt", 100, 0, 150);
    private final BooleanValue useResponse = new BooleanValue("use_response", true);
    private final BooleanValue roundedCooldown = new BooleanValue("rounded_cooldown", true);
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
                        slot, true), PreviewCatalog.PreviewSpace.FRAMEBUFFER);
    }

    public static void renderBackground(UiDrawContext r2d, Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null) return;
        CustomHotbar bm = CustomHotbar.get();
        if (!bm.isHudHotbarEnabled()) return;

        float s = (float) mc.getWindow().getGuiScale();
        float i = mc.getWindow().getGuiScaledWidth() / 2f;
        float h = mc.getWindow().getGuiScaledHeight();
        float selection = updateMotion(player);
        boolean hasOffhand = !player.getOffhandItem().isEmpty();
        drawBackground(r2d, i, h, s, selection, hasOffhand);
    }

    private static void drawBackground(UiDrawContext r2d, float i, float h, float s,
                                       float selection, boolean hasOffhand) {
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

        float selX = (i - 88f + selection * SLOT_STEP) * s;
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

        float i = mc.getWindow().getGuiScaledWidth() / 2f;
        int baseY = mc.getWindow().getGuiScaledHeight() - 22;

        updateMotion(player);
        UiDrawContext draw = CombatantRenderSystem.ui().drawContext();
        ItemStack offhand = player.getOffhandItem();
        SlotPresentation[] slots = new SlotPresentation[10];
        for (int slot = 0; slot < 9; slot++) {
            double x = i - 90.0 + slot * SLOT_STEP + 2.0;
            float lift = bm.itemAnimation.get() ? MOTION.lift(slot) : 0f;
            float tilt = bm.itemAnimation.get() ? MOTION.tilt(slot, bm.itemTilt.get() / 100f) : 0f;
            slots[slot] = new SlotPresentation(player.getInventory().getItem(slot), x,
                    baseY + ITEM_Y_OFFSET, baseY + ITEM_Y_OFFSET - lift, tilt, slot + 1);
        }
        if (!offhand.isEmpty()) {
            float x = getOffHandMode() == OffHandMode.MERGED ? i - 109 : i - 111;
            slots[9] = new SlotPresentation(offhand, x, baseY + ITEM_Y_OFFSET,
                    baseY + ITEM_Y_OFFSET, 0f, 10);
        }

        draw.beginLayer();
        try {
            // Keep backgrounds in slot space and item decorations in lifted, non-rotating icon space.
            for (SlotPresentation slot : slots) {
                if (slot == null) continue;
                ItemHighlight.draw(draw, slot.stack(), ItemHighlight.Surface.HOTBAR,
                        slot.x(), slot.baseY(), 16f, 1f);
            }
            for (SlotPresentation slot : slots) {
                if (slot == null || slot.stack().isEmpty()) continue;
                submitIcon(draw, tickCounter, slot);
            }
            if (bm.roundedCooldown.get()) {
                float partial = tickCounter.getGameTimeDeltaPartialTick(true);
                for (SlotPresentation slot : slots) {
                    if (slot == null || slot.stack().isEmpty()) continue;
                    float progress = AnimationUtility.clamp01(player.getCooldowns().getCooldownPercent(slot.stack(), partial));
                    if (progress <= 0f) continue;
                    float height = progress * 16f;
                    draw.submit(UiBoxComponent.roundedRect(slot.x(), slot.y() + 16f - height, 16f, height,
                            Math.min(2f, height * 0.5f), 0x80FFFFFF));
                }
            }
            int flags = bm.roundedCooldown.get()
                    ? UiItemComponent.ITEM_OVERLAY_ALL & ~UiItemComponent.ITEM_OVERLAY_COOLDOWN
                    : UiItemComponent.ITEM_OVERLAY_ALL;
            for (SlotPresentation slot : slots) {
                if (slot == null || slot.stack().isEmpty()) continue;
                draw.submit(UiItemComponent.overlay(slot.stack(), slot.x(), slot.y(), 1f, flags, null));
            }
        } finally {
            draw.endLayer();
        }
        for (int slot = 0; slot < slots.length; slot++) {
            SlotPresentation item = slots[slot];
            int lockSlot = slot == 9 ? InventorySlotLocks.OFFHAND : slot;
            if (item != null && InventorySlotLocks.isLocked(lockSlot)) {
                InventorySlotLocks.renderLockOverlay(ctx, (int) Math.round(item.x()), (int) Math.round(item.y()));
            }
        }
    }

    private static float updateMotion(LocalPlayer player) {
        RenderFrameContext frame = CombatantRenderSystem.currentContext();
        long now = System.nanoTime();
        long id = frame == null ? now : frame.frameId();
        if (motionPlayer == player && motionFrame == id) return visualSlot;
        if (motionPlayer != player || now - motionNanos > 250_000_000L) MOTION.reset();
        float dt = motionNanos == 0L ? 0f : (now - motionNanos) / 1_000_000_000f;
        motionPlayer = player;
        motionFrame = id;
        motionNanos = now;
        int selected = Math.max(0, Math.min(8, getSelectedSlot(player)));
        CustomHotbar settings = get();
        if (!settings.itemAnimation.get()) {
            MOTION.reset();
            return visualSlot = selected;
        }
        var swing = player.getCurrentSwing();
        boolean mainSwing = player.isSwinging() && swing != null && swing.hand() == InteractionHand.MAIN_HAND;
        MOTION.advance(selected, player.getInventory().getItem(selected).getItem(),
                player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND,
                mainSwing, player.getSwingAnimation(1f), dt, settings.useResponse.get());
        return visualSlot = MOTION.visualSlot();
    }

    private static void submitIcon(UiDrawContext draw, DeltaTracker tickCounter, SlotPresentation slot) {
        float pop = slot.stack().getPopTime() - tickCounter.getGameTimeDeltaPartialTick(false);
        UiItemComponent component;
        if (pop > 0f) {
            float scale = 1f + pop / 5f;
            component = UiItemComponent.pivot(slot.stack(), slot.x(), slot.y(), 1f / scale,
                    (scale + 1f) * 0.5f, 8f, 12f, slot.seed(), UiItemComponent.ITEM_OVERLAY_NONE, null);
        } else {
            component = UiItemComponent.at(slot.stack(), slot.x(), slot.y(), 1f,
                    slot.seed(), UiItemComponent.ITEM_OVERLAY_NONE, null);
        }
        if (Math.abs(slot.tilt()) >= 0.01f) {
            component = component.transform(RenderWarp.angles((float) slot.x(), (float) slot.y(),
                    16f, 16f, 0f, 0f, slot.tilt()));
        }
        draw.submit(component);
    }

    private record SlotPresentation(ItemStack stack, double x, double baseY, double y, float tilt, int seed) {}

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
        defs.add(SettingDef.bool(itemAnimation));
        defs.add(SettingDef.number(itemTilt).visibleWhen(itemAnimation::get));
        defs.add(SettingDef.bool(useResponse).visibleWhen(itemAnimation::get));
        defs.add(SettingDef.bool(roundedCooldown));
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

    private record SelectionGradient(int startArgb, int endArgb, float angleDeg) {
    }

}
